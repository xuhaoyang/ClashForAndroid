package main

import (
	b "bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"github.com/metacubex/mihomo/adapter"
	"github.com/metacubex/mihomo/adapter/inbound"
	"github.com/metacubex/mihomo/adapter/outboundgroup"
	"github.com/metacubex/mihomo/adapter/provider"
	"github.com/metacubex/mihomo/common/batch"
	"github.com/metacubex/mihomo/component/dialer"
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/constant/features"
	cp "github.com/metacubex/mihomo/constant/provider"
	"github.com/metacubex/mihomo/hub"
	"github.com/metacubex/mihomo/hub/route"
	"github.com/metacubex/mihomo/listener"
	"github.com/metacubex/mihomo/log"
	rp "github.com/metacubex/mihomo/rules/provider"
	"github.com/metacubex/mihomo/tunnel"
	"os"
	"path/filepath"
	"runtime"
	"sync"
	"sync/atomic"
)

var (
	currentConfig *config.Config
	version       = 0
	isRunning     atomic.Bool
	runLock       sync.Mutex
	mBatch, _     = batch.New[bool](context.Background(), batch.WithConcurrencyNum[bool](50))
	debugError    = false
)

func getExternalProvidersRaw() map[string]cp.Provider {
	eps := make(map[string]cp.Provider)
	for n, p := range tunnel.Providers() {
		if p.VehicleType() != cp.Compatible {
			eps[n] = p
		}
	}
	for n, p := range tunnel.RuleProviders() {
		if p.VehicleType() != cp.Compatible {
			eps[n] = p
		}
	}
	return eps
}

func toExternalProvider(p cp.Provider) (*ExternalProvider, error) {
	switch p.(type) {
	case *provider.ProxySetProvider:
		psp := p.(*provider.ProxySetProvider)
		return &ExternalProvider{
			Name:             psp.Name(),
			Type:             psp.Type().String(),
			VehicleType:      psp.VehicleType().String(),
			Count:            psp.Count(),
			UpdateAt:         psp.UpdatedAt(),
			Path:             psp.Vehicle().Path(),
			SubscriptionInfo: psp.GetSubscriptionInfo(),
		}, nil
	case *rp.RuleSetProvider:
		rsp := p.(*rp.RuleSetProvider)
		return &ExternalProvider{
			Name:        rsp.Name(),
			Type:        rsp.Type().String(),
			VehicleType: rsp.VehicleType().String(),
			Count:       rsp.Count(),
			UpdateAt:    rsp.UpdatedAt(),
			Path:        rsp.Vehicle().Path(),
		}, nil
	default:
		return nil, errors.New("not external provider")
	}
}

func sideUpdateExternalProvider(p cp.Provider, bytes []byte) error {
	switch p.(type) {
	case *provider.ProxySetProvider:
		psp := p.(*provider.ProxySetProvider)
		_, _, err := psp.SideUpdate(bytes)
		if err == nil {
			return err
		}
		return nil
	case rp.RuleSetProvider:
		rsp := p.(*rp.RuleSetProvider)
		_, _, err := rsp.SideUpdate(bytes)
		if err == nil {
			return err
		}
		return nil
	default:
		return errors.New("not external provider")
	}
}

func updateListeners() {
	defer recoverPanic("updateListeners")
	log.Infoln("[APP] updateListeners: enter, isRunning=%v", isRunning.Load())
	if !isRunning.Load() {
		log.Infoln("[APP] updateListeners: not running, skipping")
		return
	}
	if currentConfig == nil || currentConfig.General == nil {
		log.Warnln("[APP] updateListeners: currentConfig is nil, skipping")
		return
	}
	listeners := currentConfig.Listeners
	general := currentConfig.General
	log.Infoln("[APP] updateListeners: mode=%s, mixedPort=%d, socksPort=%d, port=%d",
		general.Mode, general.MixedPort, general.SocksPort, general.Port)
	listener.PatchInboundListeners(listeners, tunnel.Tunnel, true)

	allowLan := general.AllowLan
	listener.SetAllowLan(allowLan)
	inbound.SetSkipAuthPrefixes(general.SkipAuthPrefixes)
	inbound.SetAllowedIPs(general.LanAllowedIPs)
	inbound.SetDisAllowedIPs(general.LanDisAllowedIPs)

	bindAddress := general.BindAddress
	listener.SetBindAddress(bindAddress)
	listener.ReCreateHTTP(general.Port, tunnel.Tunnel)
	listener.ReCreateSocks(general.SocksPort, tunnel.Tunnel)
	listener.ReCreateRedir(general.RedirPort, tunnel.Tunnel)
	listener.ReCreateTProxy(general.TProxyPort, tunnel.Tunnel)
	listener.ReCreateMixed(general.MixedPort, tunnel.Tunnel)
	listener.ReCreateShadowSocks(general.ShadowSocksConfig, tunnel.Tunnel)
	listener.ReCreateVmess(general.VmessConfig, tunnel.Tunnel)
	listener.ReCreateTuic(general.TuicServer, tunnel.Tunnel)
	if !features.Android {
		listener.ReCreateTun(general.Tun, tunnel.Tunnel)
	}
	log.Infoln("[APP] updateListeners: completed")
}

func stopListeners() {
	listener.StopListener()
}

func patchSelectGroup(mapping map[string]string) {
	log.Infoln("[APP] patchSelectGroup: enter, mapping has %d entries", len(mapping))
	for name, sel := range mapping {
		log.Infoln("[APP] patchSelectGroup: mapping[%s] = %s", name, sel)
	}
	successCount := 0
	for name, proxy := range tunnel.AllProxies() {
		outbound, ok := proxy.(*adapter.Proxy)
		if !ok {
			continue
		}

		selector, ok := outbound.ProxyAdapter.(outboundgroup.SelectAble)
		if !ok {
			continue
		}

		selected, exist := mapping[name]
		if !exist {
			continue
		}

		log.Infoln("[APP] patchSelectGroup: setting group %s -> %s", name, selected)
		selector.ForceSet(selected)
		log.Infoln("[APP] patchSelectGroup: success %s -> %s", name, selected)
		successCount++
	}
	log.Infoln("[APP] patchSelectGroup: completed, %d groups successfully patched", successCount)
}

func defaultSetupParams() *SetupParams {
	return &SetupParams{
		TestURL:     "https://cp.cloudflare.com/generate_204",
		SelectedMap: map[string]string{},
	}
}

func readFile(path string) ([]byte, error) {
	if _, err := os.Stat(path); os.IsNotExist(err) {
		return nil, err
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}

	return data, err
}

func updateConfig(params *UpdateParams) {
	defer recoverPanic("updateConfig")
	if params == nil {
		return
	}
	runLock.Lock()
	defer runLock.Unlock()
	if currentConfig == nil || currentConfig.General == nil {
		log.Warnln("[APP] updateConfig: core is not configured")
		return
	}
	general := currentConfig.General
	if params.MixedPort != nil {
		general.MixedPort = *params.MixedPort
	}
	if params.Sniffing != nil {
		general.Sniffing = *params.Sniffing
		tunnel.SetSniffing(general.Sniffing)
	}
	if params.FindProcessMode != nil {
		general.FindProcessMode = *params.FindProcessMode
		tunnel.SetFindProcessMode(general.FindProcessMode)
	}
	if params.TCPConcurrent != nil {
		general.TCPConcurrent = *params.TCPConcurrent
		dialer.SetTcpConcurrent(general.TCPConcurrent)
	}
	if params.Interface != nil {
		general.Interface = *params.Interface
		dialer.DefaultInterface.Store(general.Interface)
	}
	if params.UnifiedDelay != nil {
		general.UnifiedDelay = *params.UnifiedDelay
		adapter.UnifiedDelay.Store(general.UnifiedDelay)
	}
	if params.Mode != nil {
		general.Mode = *params.Mode
		tunnel.SetMode(general.Mode)
	}
	if params.LogLevel != nil {
		general.LogLevel = *params.LogLevel
		log.SetLevel(general.LogLevel)
	}
	if params.IPv6 != nil {
		general.IPv6 = *params.IPv6
		resolver.DisableIPv6 = !general.IPv6
	}
	if params.ExternalController != nil && currentConfig.Controller != nil {
		currentConfig.Controller.ExternalController = *params.ExternalController
		route.ReCreateServer(&route.Config{
			Addr: currentConfig.Controller.ExternalController,
		})
	}

	if params.Tun != nil {
		general.Tun.Enable = params.Tun.Enable
		if params.Tun.AutoRoute != nil {
			general.Tun.AutoRoute = *params.Tun.AutoRoute
		}
		if params.Tun.Device != nil {
			general.Tun.Device = *params.Tun.Device
		}
		if params.Tun.RouteAddress != nil {
			general.Tun.RouteAddress = *params.Tun.RouteAddress
		}
		if params.Tun.DNSHijack != nil {
			general.Tun.DNSHijack = *params.Tun.DNSHijack
		}
		if params.Tun.Stack != nil {
			general.Tun.Stack = *params.Tun.Stack
		}
	}

	updateListeners()
}

func applyConfig(params *SetupParams) error {
	defer recoverPanic("applyConfig")
	runtime.GC()
	runLock.Lock()
	defer runLock.Unlock()
	constant.DefaultTestURL = params.TestURL
	log.Infoln("[APP] applyConfig: enter, testUrl=%s", params.TestURL)

	configPath := filepath.Join(constant.Path.HomeDir(), "config.yaml")
	log.Infoln("[APP] applyConfig: Reading config from:", configPath)

	fileInfo, statErr := os.Stat(configPath)
	if statErr != nil {
		log.Infoln("[APP] applyConfig: Config file not found:", statErr.Error())
	} else {
		log.Infoln("[APP] applyConfig: Config file exists, size:", fileInfo.Size())
	}

	buf, readErr := os.ReadFile(configPath)
	if readErr != nil {
		log.Errorln("[APP] applyConfig: Failed to read config file:", readErr.Error())
		return readErr
	}

	log.Infoln("[APP] applyConfig: Config content preview (first 500 chars):", string(buf[:min(len(buf), 500)]))

	rawConfig, err := config.UnmarshalRawConfig(buf)
	if err != nil {
		log.Errorln("[APP] applyConfig: Failed to parse config:", err.Error())
		// Keep the last known-good config and running listeners untouched.
		return err
	}
	if len(params.Hosts) > 0 {
		if rawConfig.Hosts == nil {
			rawConfig.Hosts = make(map[string]any)
		}
		for domain, ip := range params.Hosts {
			rawConfig.Hosts[domain] = ip
		}
	}
	parsedConfig, err := config.ParseRawConfig(rawConfig)
	if err != nil {
		log.Errorln("[APP] applyConfig: Failed to parse config:", err.Error())
		// Do not swap in the built-in default config on failure: it contains
		// GLOBAL/DIRECT/REJECT only and would masquerade as the user's proxies.
		return err
	}
	currentConfig = parsedConfig

	log.Infoln("[APP] applyConfig: Config parsed successfully")
	if currentConfig.Proxies != nil && len(currentConfig.Proxies) > 0 {
		log.Infoln("[APP] applyConfig: Has", len(currentConfig.Proxies), "proxies in config")
		i := 0
		for name, p := range currentConfig.Proxies {
			if i < 5 {
				log.Infoln("[APP] applyConfig: Proxy", i, ":", name, "type:", p.Type())
			}
			i++
		}
	} else {
		log.Warnln("[APP] applyConfig: No proxies in config")
	}
	if currentConfig.General != nil {
		log.Infoln("[APP] applyConfig: Mode:", currentConfig.General.Mode,
			", MixedPort:", currentConfig.General.MixedPort,
			", SocksPort:", currentConfig.General.SocksPort,
			", Port:", currentConfig.General.Port)
	}

	log.Infoln("[APP] applyConfig: calling hub.ApplyConfig")
	hub.ApplyConfig(currentConfig)

	allProxies := tunnel.AllProxies()
	if len(allProxies) > 0 {
		log.Infoln("[APP] applyConfig: After ApplyConfig - has", len(allProxies), "proxies")
		i := 0
		for name := range allProxies {
			if i < 10 {
				log.Infoln("[APP] applyConfig: Proxy", i, ":", name)
			}
			i++
		}
	} else {
		log.Warnln("[APP] applyConfig: After ApplyConfig - no proxies")
	}

	log.Infoln("[APP] applyConfig: calling patchSelectGroup with %d selected proxies", len(params.SelectedMap))
	patchSelectGroup(params.SelectedMap)

	log.Infoln("[APP] applyConfig: calling updateListeners")
	updateListeners()

	log.Infoln("[APP] applyConfig: completed, mode=%s", tunnel.Mode().String())
	return nil
}

func min(a, b int) int {
	if a < b {
		return a
	}
	return b
}

func UnmarshalJson(data []byte, v any) error {
	decoder := json.NewDecoder(b.NewReader(data))
	decoder.UseNumber()
	err := decoder.Decode(v)
	return err
}

func logError(format string, args ...interface{}) {
	log.Errorln(format, args...)
	if debugError {
		fmt.Fprintf(os.Stderr, "[ERROR] "+format+"\n", args...)
	}
}
