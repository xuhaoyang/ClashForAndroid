package main

import (
	"cmp"
	"context"
	"encoding/json"
	"github.com/metacubex/mihomo/adapter"
	"github.com/metacubex/mihomo/adapter/outboundgroup"
	"github.com/metacubex/mihomo/common/observable"
	"github.com/metacubex/mihomo/common/utils"
	"github.com/metacubex/mihomo/component/mmdb"
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/component/updater"
	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/constant/features"
	cp "github.com/metacubex/mihomo/constant/provider"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/listener"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
	"github.com/metacubex/mihomo/tunnel/statistic"
	"golang.org/x/exp/slices"
	"net"
	"os"
	"runtime"
	"runtime/debug"
	"strconv"
	"time"
)

var (
	isInit            = false
	externalProviders = map[string]cp.Provider{}
	logSubscriber     observable.Subscription[log.Event]
)

func handleInitClash(paramsString string) bool {
	runLock.Lock()
	defer runLock.Unlock()
	var params = InitParams{}
	err := json.Unmarshal([]byte(paramsString), &params)
	if err != nil {
		logError("handleInitClash unmarshal failed: %v, params: %s", err, paramsString)
		return false
	}
	logError("handleInitClash success: version=%s, homeDir=%s", params.Version, params.HomeDir)
	version = params.Version
	constant.SetHomeDir(params.HomeDir)
	isInit = true
	log.Infoln("[APP] handleInitClash: completed, isInit=%v, homeDir=%s", isInit, params.HomeDir)
	return isInit
}

func handleStartListener() bool {
	runLock.Lock()
	defer runLock.Unlock()
	log.Infoln("[APP] handleStartListener: enter, isRunning=%v", isRunning.Load())
	isRunning.Store(true)
	log.Infoln("[APP] handleStartListener: calling updateListeners")
	updateListeners()
	resolver.ResetConnection()
	log.Infoln("[APP] handleStartListener: listener started, mode=%s", tunnel.Mode().String())
	return true
}

func handleStopListener() bool {
	runLock.Lock()
	defer runLock.Unlock()
	isRunning.Store(false)
	listener.StopListener()
	resolver.ResetConnection()
	return true
}

func handleGetIsInit() bool {
	return isInit
}

func handleForceGC() {
	log.Infoln("[APP] request force GC")
	runtime.GC()
	if features.Android {
		debug.FreeOSMemory()
	}
}

func handleShutdown() bool {
	defer recoverPanic("handleShutdown")
	if !isInit {
		isRunning.Store(false)
		return true
	}
	stopListeners()
	executor.Shutdown()
	handleForceGC()
	isInit = false
	isRunning.Store(false)
	return true
}

func handleValidateConfig(path string) string {
	buf, err := readFile(path)
	if err != nil {
		return err.Error()
	}
	runLock.Lock()
	defer runLock.Unlock()
	rawConfig, err := config.UnmarshalRawConfig(buf)
	if err != nil {
		return err.Error()
	}
	if _, err := config.ParseRawConfig(rawConfig); err != nil {
		return err.Error()
	}
	return ""
}

func handleGetProxies() ProxiesData {
	runLock.Lock()
	defer runLock.Unlock()

	log.Infoln("[APP] handleGetProxies: called")

	nameList := config.GetProxyNameList()

	log.Infoln("[APP] handleGetProxies: config.GetProxyNameList has %d proxies", len(nameList))
	for i, name := range nameList {
		if i < 20 {
			log.Infoln("[APP] handleGetProxies: proxy name %d: %s", i, name)
		}
	}

	proxies := tunnel.AllProxies()

	log.Infoln("[APP] handleGetProxies: tunnel.AllProxies has %d proxies", len(proxies))
	i := 0
	for name, p := range proxies {
		if i < 20 {
			log.Infoln("[APP] handleGetProxies: proxy %d: name=%s, type=%s", i, name, p.Type())
		}
		i++
	}

	hasGlobal := false

	allNames := make([]string, 0, len(nameList)+1)

	for _, name := range nameList {
		if name == "GLOBAL" {
			hasGlobal = true
		}

		p, ok := proxies[name]
		if !ok || p == nil {
			log.Warnln("[APP] handleGetProxies: proxy %s not found in tunnel.AllProxies", name)
			continue
		}

		proxyType := p.Type()
		switch proxyType {
		case constant.Selector, constant.URLTest, constant.Fallback, constant.Relay, constant.LoadBalance:
			allNames = append(allNames, name)
			log.Infoln("[APP] handleGetProxies: added group %s (type=%s)", name, proxyType)
		default:
			log.Infoln("[APP] handleGetProxies: skip non-group proxy %s (type=%s)", name, proxyType)
		}
	}

	if !hasGlobal {
		if p, ok := proxies["GLOBAL"]; ok && p != nil {
			allNames = append([]string{"GLOBAL"}, allNames...)
			log.Infoln("[APP] handleGetProxies: prepended GLOBAL")
		}
	}

	if len(allNames) == 0 {
		log.Warnln("[APP] handleGetProxies: allNames is empty, adding all proxies as fallback")
		for name, p := range proxies {
			allNames = append(allNames, name)
			log.Infoln("[APP] handleGetProxies: fallback add %s (type=%s)", name, p.Type())
		}
	}

	mode := tunnel.Mode()

	log.Infoln("[APP] handleGetProxies: mode=%s, allNames count=%d, proxies count=%d", mode.String(), len(allNames), len(proxies))

	return ProxiesData{
		Mode:    mode.String(),
		All:     allNames,
		Proxies: proxies,
	}
}

// ModeProxies describes the proxy group and selection actually used by the
// current tunnel mode. Direct mode has no group and no proxy selection.
type ModeProxies struct {
	Mode       string   `json:"mode"`
	Group      string   `json:"group"`
	Proxy      string   `json:"proxy"`
	Selectable bool     `json:"selectable"`
	Options    []string `json:"options"`
}

func isSelectableGroup(name string, proxies map[string]constant.Proxy) bool {
	p, ok := proxies[name]
	if !ok || p == nil {
		return false
	}
	ap, ok := p.(*adapter.Proxy)
	if !ok {
		return false
	}
	_, ok = ap.ProxyAdapter.(outboundgroup.SelectAble)
	return ok
}

func handleGetModeProxies() ModeProxies {
	runLock.Lock()
	defer runLock.Unlock()
	defer recoverPanic("handleGetModeProxies")

	result := ModeProxies{
		Mode:    tunnel.Mode().String(),
		Options: []string{},
	}
	mode := tunnel.Mode()
	if mode == tunnel.Direct {
		return result
	}

	proxies := tunnel.AllProxies()
	group := ""
	if mode == tunnel.Global {
		if isSelectableGroup("GLOBAL", proxies) {
			group = "GLOBAL"
		}
	} else {
		// Rule mode: report the group that the active rules actually route to,
		// starting with the MATCH rule. DIRECT rules remain direct as configured.
		rules := tunnel.Rules()
		for _, r := range rules {
			if r.RuleType() == constant.MATCH && isSelectableGroup(r.Adapter(), proxies) {
				group = r.Adapter()
				break
			}
		}
		if group == "" {
			for _, r := range rules {
				target := r.Adapter()
				switch target {
				case "DIRECT", "REJECT", "REJECT-DROP", "PASS":
					continue
				}
				if isSelectableGroup(target, proxies) {
					group = target
					break
				}
			}
		}
	}
	if mode == tunnel.Global && group == "" && isSelectableGroup("GLOBAL", proxies) {
		group = "GLOBAL"
	}
	if group == "" {
		return result
	}

	result.Group = group
	result.Selectable = true
	if ap, ok := proxies[group].(*adapter.Proxy); ok {
		if n, ok := ap.ProxyAdapter.(interface{ Now() string }); ok {
			result.Proxy = n.Now()
		}
		if g, ok := ap.ProxyAdapter.(interface{ Groups() []string }); ok {
			result.Options = g.Groups()
		}
	}
	return result
}

func handleChangeProxy(data string, fn func(string string)) {
	runLock.Lock()
	safeGo("changeProxy", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		defer runLock.Unlock()
		var params = &ChangeProxyParams{}
		err := json.Unmarshal([]byte(data), params)
		if err != nil {
			logError("handleChangeProxy: unmarshal failed: %v, data: %s", err, data)
			fn(err.Error())
			return
		}
		groupName := *params.GroupName
		proxyName := *params.ProxyName
		log.Infoln("[APP] handleChangeProxy: group=%s, proxy=%s", groupName, proxyName)

		proxies := tunnel.AllProxies()
		group, ok := proxies[groupName]
		if !ok {
			log.Errorln("[APP] handleChangeProxy: group not found: %s", groupName)
			fn("Not found group")
			return
		}
		adapterProxy := group.(*adapter.Proxy)
		selector, ok := adapterProxy.ProxyAdapter.(outboundgroup.SelectAble)
		if !ok {
			log.Errorln("[APP] handleChangeProxy: group is not selectable: %s", groupName)
			fn("Group is not selectable")
			return
		}
		if proxyName == "" {
			log.Infoln("[APP] handleChangeProxy: ForceSet empty proxy")
			selector.ForceSet(proxyName)
		} else {
			log.Infoln("[APP] handleChangeProxy: Set proxy %s in group %s", proxyName, groupName)
			err = selector.Set(proxyName)
			if err != nil {
				log.Errorln("[APP] handleChangeProxy: Set failed: %v", err)
			} else {
				log.Infoln("[APP] handleChangeProxy: Set succeeded")
			}
		}
		if err != nil {
			fn(err.Error())
			return
		}

		fn("")
		return
	})
}

func handleGetTraffic(onlyStatisticsProxy bool) string {
	if statistic.DefaultManager == nil {
		logError("DefaultManager is nil")
		return ""
	}
	defer func() {
		if r := recover(); r != nil {
			logError("handleGetTraffic panic: %v", r)
		}
	}()
	up, down := statistic.DefaultManager.NowTraffic(onlyStatisticsProxy)
	traffic := map[string]int64{
		"up":   up,
		"down": down,
	}
	data, err := json.Marshal(traffic)
	if err != nil {
		logError("Error: %s", err)
		return ""
	}
	return string(data)
}

func handleGetTotalTraffic(onlyStatisticsProxy bool) string {
	if statistic.DefaultManager == nil {
		logError("DefaultManager is nil")
		return ""
	}
	defer func() {
		if r := recover(); r != nil {
			logError("handleGetTotalTraffic panic: %v", r)
		}
	}()
	up, down := statistic.DefaultManager.TotalTraffic(onlyStatisticsProxy)
	traffic := map[string]int64{
		"up":   up,
		"down": down,
	}
	data, err := json.Marshal(traffic)
	if err != nil {
		logError("Error: %s", err)
		return ""
	}
	return string(data)
}

func handleResetTraffic() {
	if statistic.DefaultManager == nil {
		return
	}
	defer func() {
		if r := recover(); r != nil {
			logError("handleResetTraffic panic: %v", r)
		}
	}()
	statistic.DefaultManager.ResetStatistic()
}

func handleAsyncTestDelay(paramsString string, fn func(string)) {
	mBatch.Go(paramsString, func() (bool, error) {
		defer recoverPanic("asyncTestDelay")
		var params = &TestDelayParams{}
		err := json.Unmarshal([]byte(paramsString), params)
		if err != nil {
			logError("handleAsyncTestDelay: unmarshal params failed: %v, params: %s", err, paramsString)
			fn("")
			return false, nil
		}

		log.Infoln("[DelayTest] Starting test for proxy: %s, url: %s, timeout: %dms", params.ProxyName, params.TestUrl, params.Timeout)

		expectedStatus, err := utils.NewUnsignedRanges[uint16]("")
		if err != nil {
			logError("handleAsyncTestDelay: NewUnsignedRanges failed: %v", err)
			fn("")
			return false, nil
		}

		ctx, cancel := context.WithTimeout(context.Background(), time.Millisecond*time.Duration(params.Timeout))
		defer cancel()

		proxies := tunnel.AllProxies()
		proxy := proxies[params.ProxyName]

		delayData := &Delay{
			Name: params.ProxyName,
		}

		if proxy == nil {
			log.Warnln("[DelayTest] Proxy not found: %s, available proxies: %d", params.ProxyName, len(proxies))
			i := 0
			for name := range proxies {
				if i < 10 {
					log.Infoln("[DelayTest] Available proxy: %s", name)
				}
				i++
			}
			delayData.Value = -1
			data, _ := json.Marshal(delayData)
			fn(string(data))
			return false, nil
		}

		log.Infoln("[DelayTest] Proxy found: %s, type: %s", params.ProxyName, proxy.Type())

		testUrl := constant.DefaultTestURL

		if params.TestUrl != "" {
			testUrl = params.TestUrl
		}
		delayData.Url = testUrl

		log.Infoln("[DelayTest] Calling URLTest for %s with url %s", params.ProxyName, testUrl)

		var delay uint16
		if p, ok := proxy.(*adapter.Proxy); ok {
			delay, err = p.URLTestWithUnifiedDelay(ctx, testUrl, expectedStatus, params.UnifiedDelay)
		} else {
			delay, err = proxy.URLTest(ctx, testUrl, expectedStatus)
		}
		if err != nil || delay == 0 {
			log.Warnln("[DelayTest] Test failed for %s: delay=%d, err=%v", params.ProxyName, delay, err)
			delayData.Value = -1
			data, _ := json.Marshal(delayData)
			fn(string(data))
			return false, nil
		}

		log.Infoln("[DelayTest] Test succeeded for %s: %dms", params.ProxyName, delay)

		delayData.Value = int32(delay)
		data, _ := json.Marshal(delayData)
		fn(string(data))
		return false, nil
	})
}

func handleGetConnections() string {
	if statistic.DefaultManager == nil {
		return ""
	}
	defer func() {
		if r := recover(); r != nil {
			logError("handleGetConnections panic: %v", r)
		}
	}()
	runLock.Lock()
	defer runLock.Unlock()
	snapshot := statistic.DefaultManager.Snapshot()
	data, err := json.Marshal(snapshot)
	if err != nil {
		logError("Error: %s", err)
		return ""
	}
	return string(data)
}

func handleCloseConnections() bool {
	runLock.Lock()
	defer runLock.Unlock()
	closeConnections()
	return true
}

func closeConnections() {
	if statistic.DefaultManager == nil {
		return
	}
	defer func() {
		if r := recover(); r != nil {
			logError("closeConnections panic: %v", r)
		}
	}()
	statistic.DefaultManager.Range(func(c statistic.Tracker) bool {
		err := c.Close()
		if err != nil {
			return false
		}
		return true
	})
}

func handleResetConnections() bool {
	runLock.Lock()
	defer runLock.Unlock()
	resolver.ResetConnection()
	return true
}

func handleCloseConnection(connectionId string) bool {
	if statistic.DefaultManager == nil {
		return false
	}
	defer func() {
		if r := recover(); r != nil {
			logError("handleCloseConnection panic: %v", r)
		}
	}()
	runLock.Lock()
	defer runLock.Unlock()
	c := statistic.DefaultManager.Get(connectionId)
	if c == nil {
		return false
	}
	_ = c.Close()
	return true
}

func handleGetExternalProviders() string {
	runLock.Lock()
	defer runLock.Unlock()
	externalProviders = getExternalProvidersRaw()
	eps := make([]ExternalProvider, 0)
	for _, p := range externalProviders {
		externalProvider, err := toExternalProvider(p)
		if err != nil {
			continue
		}
		eps = append(eps, *externalProvider)
	}
	slices.SortFunc(eps, func(a, b ExternalProvider) int {
		return cmp.Compare(a.Name, b.Name)
	})
	data, err := json.Marshal(eps)
	if err != nil {
		return ""
	}
	return string(data)
}

func handleGetExternalProvider(externalProviderName string) string {
	runLock.Lock()
	defer runLock.Unlock()
	externalProvider, exist := externalProviders[externalProviderName]
	if !exist {
		return ""
	}
	e, err := toExternalProvider(externalProvider)
	if err != nil {
		return ""
	}
	data, err := json.Marshal(e)
	if err != nil {
		return ""
	}
	return string(data)
}

func handleUpdateGeoData(geoType string, geoName string, fn func(value string)) {
	safeGo("updateGeoData", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		switch geoType {
		case "MMDB":
			err := updater.UpdateMMDB()
			if err != nil {
				fn(err.Error())
				return
			}
		case "ASN":
			err := updater.UpdateASN()
			if err != nil {
				fn(err.Error())
				return
			}
		case "GEOIP":
			err := updater.UpdateGeoIp()
			if err != nil {
				fn(err.Error())
				return
			}
		case "GEOSITE":
			err := updater.UpdateGeoSite()
			if err != nil {
				fn(err.Error())
				return
			}
		}
		fn("")
	})
}

func handleUpdateExternalProvider(providerName string, fn func(value string)) {
	safeGo("updateExternalProvider", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		externalProvider, exist := externalProviders[providerName]
		if !exist {
			fn("external provider is not exist")
			return
		}
		err := externalProvider.Update()
		if err != nil {
			fn(err.Error())
			return
		}
		fn("")
	})
}

func handleSideLoadExternalProvider(providerName string, data []byte, fn func(value string)) {
	safeGo("sideLoadExternalProvider", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		runLock.Lock()
		defer runLock.Unlock()
		externalProvider, exist := externalProviders[providerName]
		if !exist {
			fn("external provider is not exist")
			return
		}
		err := sideUpdateExternalProvider(externalProvider, data)
		if err != nil {
			fn(err.Error())
			return
		}
		fn("")
	})
}

func handleSuspend(suspended bool) bool {
	if suspended {
		tunnel.OnSuspend()
	} else {
		tunnel.OnRunning()
	}
	return true
}

func handleStartLog() {
	if logSubscriber != nil {
		log.UnSubscribe(logSubscriber)
		logSubscriber = nil
	}
	logSubscriber = log.Subscribe()
	safeGo("logSubscriber", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		for logData := range logSubscriber {
			if logData.LogLevel < log.Level() {
				continue
			}
			message := &Message{
				Type: LogMessage,
				Data: logData,
			}
			sendMessage(*message)
		}
	})
}

func handleStopLog() {
	if logSubscriber != nil {
		log.UnSubscribe(logSubscriber)
		logSubscriber = nil
	}
}

func handleGetCountryCode(ip string, fn func(value string)) {
	safeGo("getCountryCode", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		runLock.Lock()
		defer runLock.Unlock()
		codes := mmdb.IPInstance().LookupCode(net.ParseIP(ip))
		if len(codes) == 0 {
			fn("")
			return
		}
		fn(codes[0])
	})
}

func handleGetMemory(fn func(value string)) {
	safeGo("getMemory", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		if statistic.DefaultManager == nil {
			fn("0")
			return
		}
		defer func() {
			if r := recover(); r != nil {
				logError("handleGetMemory panic: %v", r)
				fn("0")
			}
		}()
		fn(strconv.FormatUint(statistic.DefaultManager.Memory(), 10))
	})
}

func handleGetConfig(path string) (*config.RawConfig, error) {
	bytes, err := readFile(path)
	if err != nil {
		return nil, err
	}
	prof, err := config.UnmarshalRawConfig(bytes)
	if err != nil {
		return nil, err
	}
	return prof, nil
}

func handleCrash() {
	panic("handle invoke crash")
}

func handleUpdateConfig(bytes []byte) string {
	var params = &UpdateParams{}
	err := json.Unmarshal(bytes, params)
	if err != nil {
		return err.Error()
	}
	updateConfig(params)
	return ""
}

func handleDelFile(path string, result ActionResult) {
	safeGo("deleteFile", func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		fileInfo, err := os.Stat(path)
		if err != nil {
			if !os.IsNotExist(err) {
				result.success(err.Error())
			}
			result.success("")
			return
		}
		if fileInfo.IsDir() {
			err = os.RemoveAll(path)
			if err != nil {
				result.success(err.Error())
				return
			}
		} else {
			err = os.Remove(path)
			if err != nil {
				result.success(err.Error())
				return
			}
		}
		result.success("")
	})
}

func handleSetupConfig(bytes []byte) string {
	if !isInit {
		return "not initialized"
	}
	var params = defaultSetupParams()
	err := UnmarshalJson(bytes, params)
	if err != nil {
		logError("unmarshalRawConfig error %v", err)
		_ = applyConfig(defaultSetupParams())
		return err.Error()
	}
	err = applyConfig(params)
	if err != nil {
		return err.Error()
	}
	return ""
}

func init() {
	adapter.UrlTestHook = func(url string, name string, delay uint16) {
		defer recoverPanic("UrlTestHook")
		delayData := &Delay{
			Url:  url,
			Name: name,
		}
		if delay == 0 {
			delayData.Value = -1
		} else {
			delayData.Value = int32(delay)
		}
		sendMessage(Message{
			Type: DelayMessage,
			Data: delayData,
		})
	}
	statistic.DefaultRequestNotify = func(c statistic.Tracker) {
		defer recoverPanic("DefaultRequestNotify")
		sendMessage(Message{
			Type: RequestMessage,
			Data: c,
		})
	}
	executor.DefaultProviderLoadedHook = func(providerName string) {
		defer recoverPanic("DefaultProviderLoadedHook")
		sendMessage(Message{
			Type: LoadedMessage,
			Data: providerName,
		})
	}
}
