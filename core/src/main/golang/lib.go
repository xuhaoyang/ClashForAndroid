//go:build android && cgo

package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"context"
	"core/platform"
	t "core/tun"
	"encoding/json"
	"errors"
	"github.com/metacubex/mihomo/component/dialer"
	"github.com/metacubex/mihomo/component/process"
	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/dns"
	"github.com/metacubex/mihomo/listener/sing_tun"
	"github.com/metacubex/mihomo/log"
	"golang.org/x/sync/semaphore"
	"net"
	"strings"
	"sync"
	"syscall"
	"time"
	"unsafe"
)

var eventListener unsafe.Pointer

type TunHandler struct {
	listener *sing_tun.Listener
	callback unsafe.Pointer

	limit *semaphore.Weighted
}

const tunHookAcquireTimeout = 3 * time.Second

func (th *TunHandler) start(fd int, stack, address, dns string) {
	defer recoverPanic("TunHandler.start")
	runLock.Lock()
	defer runLock.Unlock()
	log.Infoln("[TUN] TunHandler.start: fd=%d, stack=%s, address=%s, dns=%s", fd, stack, address, dns)
	ctx, cancel := context.WithTimeout(context.Background(), tunHookAcquireTimeout)
	defer cancel()
	if err := th.limit.Acquire(ctx, 4); err != nil {
		log.Errorln("[TUN] TunHandler.start: acquire hook slot failed: %v", err)
		return
	}
	defer th.limit.Release(4)
	log.Infoln("[TUN] TunHandler.start: calling initHook")
	th.initHook()
	log.Infoln("[TUN] TunHandler.start: calling sing_tun.Start")
	tunListener := t.Start(fd, stack, address, dns)
	if tunListener != nil {
		log.Infoln("[TUN] TUN address: %v", tunListener.Address())
		th.listener = tunListener
		log.Infoln("[TUN] TunHandler.start: TUN started successfully")
		return
	}
	log.Errorln("[TUN] TunHandler.start: tunListener is nil, TUN start failed")
	th.clear()
}

func (th *TunHandler) close() {
	defer recoverPanic("TunHandler.close")
	ctx, cancel := context.WithTimeout(context.Background(), tunHookAcquireTimeout)
	defer cancel()
	if err := th.limit.Acquire(ctx, 4); err != nil {
		log.Warnln("[TUN] TunHandler.close: acquire hook slot failed: %v", err)
		return
	}
	defer th.limit.Release(4)
	th.clear()
}

func (th *TunHandler) clear() {
	th.removeHook()
	if th.listener != nil {
		_ = th.listener.Close()
	}
	if th.callback != nil {
		releaseObject(th.callback)
	}
	th.callback = nil
	th.listener = nil
}

func (th *TunHandler) handleProtect(fd int) {
	defer recoverPanic("TunHandler.handleProtect")
	ctx, cancel := context.WithTimeout(context.Background(), tunHookAcquireTimeout)
	defer cancel()
	if err := th.limit.Acquire(ctx, 1); err != nil {
		return
	}
	defer th.limit.Release(1)

	if th.listener == nil {
		return
	}

	protect(th.callback, fd)
}

func (th *TunHandler) handleResolveProcess(source, target net.Addr) string {
	defer recoverPanic("TunHandler.handleResolveProcess")
	ctx, cancel := context.WithTimeout(context.Background(), tunHookAcquireTimeout)
	defer cancel()
	if err := th.limit.Acquire(ctx, 1); err != nil {
		return ""
	}
	defer th.limit.Release(1)

	if th.listener == nil {
		return ""
	}
	var protocol int
	uid := -1
	switch source.Network() {
	case "udp", "udp4", "udp6":
		protocol = syscall.IPPROTO_UDP
	case "tcp", "tcp4", "tcp6":
		protocol = syscall.IPPROTO_TCP
	}
	if version < 29 {
		uid = platform.QuerySocketUidFromProcFs(source, target)
	}
	return resolveProcess(th.callback, protocol, source.String(), target.String(), uid)
}

func (th *TunHandler) initHook() {
	dialer.DefaultSocketHook = func(network, address string, conn syscall.RawConn) error {
		defer recoverPanic("DefaultSocketHook")
		if platform.ShouldBlockConnection() {
			return errBlocked
		}
		return conn.Control(func(fd uintptr) {
			defer recoverPanic("DefaultSocketHook.control")
			tunHandler.handleProtect(int(fd))
		})
	}
	process.DefaultPackageNameResolver = func(metadata *constant.Metadata) (string, error) {
		defer recoverPanic("DefaultPackageNameResolver")
		if metadata == nil {
			return "", process.ErrInvalidNetwork
		}
		src, dst := metadata.RawSrcAddr, metadata.RawDstAddr
		if src == nil || dst == nil {
			return "", process.ErrInvalidNetwork
		}
		return tunHandler.handleResolveProcess(src, dst), nil
	}
}

func (th *TunHandler) removeHook() {
	dialer.DefaultSocketHook = nil
	process.DefaultPackageNameResolver = nil
}

var (
	tunLock    sync.Mutex
	errBlocked = errors.New("blocked")
	tunHandler *TunHandler
)

func handleStopTun() {
	tunLock.Lock()
	defer tunLock.Unlock()
	if tunHandler != nil {
		tunHandler.close()
	}
}

func handleStartTun(callback unsafe.Pointer, fd int, stack, address, dns string) {
	handleStopTun()
	tunLock.Lock()
	defer tunLock.Unlock()
	if fd != 0 {
		tunHandler = &TunHandler{
			callback: callback,
			limit:    semaphore.NewWeighted(4),
		}
		tunHandler.start(fd, stack, address, dns)
	}
}

func handleUpdateDns(value string) {
	safeGo("updateDns", func() {
		log.Infoln("[DNS] updateDns %s", value)
		dns.UpdateSystemDNS(strings.Split(value, ","))
		dns.FlushCacheWithDefaultResolver()
	})
}

func (result ActionResult) send() {
	data, err := result.Json()
	if err != nil {
		invokeResult(result.Id, `{"code":-1,"data":"marshal action result failed"}`)
		return
	}
	invokeResult(result.Id, string(data))
}

func nextHandle(action *Action, result ActionResult) bool {
	switch action.Method {
	case updateDnsMethod:
		data := action.Data.(string)
		handleUpdateDns(data)
		result.success(true)
		return true
	}
	return false
}

func allocateString(dataStr string) unsafe.Pointer {
	if dataStr == "" {
		return nil
	}
	size := len(dataStr) + 1
	addr, _, err := syscall.Syscall6(syscall.SYS_MMAP, 0, uintptr(size), syscall.PROT_READ|syscall.PROT_WRITE, syscall.MAP_ANONYMOUS|syscall.MAP_PRIVATE, ^uintptr(0), 0)
	if err != 0 || addr == 0 {
		return nil
	}
	bytes := (*[1 << 30]byte)(unsafe.Pointer(addr))
	copy(bytes[:len(dataStr)], dataStr)
	bytes[len(dataStr)] = 0
	return unsafe.Pointer(addr)
}

//export invokeAction
func invokeAction(callback unsafe.Pointer, paramsChar unsafe.Pointer) {
	params := takeCString(paramsChar)
	var action = &Action{}
	err := json.Unmarshal([]byte(params), action)
	if err != nil {
		return
	}
	result := ActionResult{
		Id:       action.Id,
		Method:   action.Method,
		callback: callback,
	}
	safeGo("action:"+string(action.Method), func() {
		handleAction(action, result)
	})
}

//export startTUN
func startTUN(callback unsafe.Pointer, fd C.int, stackChar, addressChar, dnsChar unsafe.Pointer) bool {
	return guardCall("startTUN", func() {
		handleStartTun(callback, int(fd), takeCString(stackChar), takeCString(addressChar), takeCString(dnsChar))
		if !isRunning.Load() {
			handleStartListener()
		} else {
			handleResetConnections()
		}
	})
}

//export quickSetup
func quickSetup(callback unsafe.Pointer, initParamsChar, setupParamsChar unsafe.Pointer) {
	initParamsString := takeCString(initParamsChar)
	setupParamsString := takeCString(setupParamsChar)
	log.Infoln("[APP] quickSetup: called, initParams=%s, setupParams=%s", initParamsString, setupParamsString)
	safeGo("quickSetup", func() {
		log.Infoln("[APP] quickSetup: calling handleInitClash")
		message := "init failed"
		if !guardCall("quickSetup.init", func() {
			if handleInitClash(initParamsString) {
				message = ""
			}
		}) {
			message = "internal panic during init"
		}
		if message != "" {
			log.Errorln("[APP] quickSetup: init failed: %s", message)
			invokeResult("_quickSetup", message)
			return
		}
		log.Infoln("[APP] quickSetup: init success, setting isRunning=true")
		isRunning.Store(true)
		log.Infoln("[APP] quickSetup: calling handleSetupConfig")
		if !guardCall("quickSetup.setup", func() {
			message = handleSetupConfig([]byte(setupParamsString))
		}) {
			message = "internal panic during config setup"
		}
		log.Infoln("[APP] quickSetup: setup result message=%s", message)
		if message == "" {
			log.Infoln("[APP] quickSetup: setup success, calling handleStartListener")
			guardCall("quickSetup.listener", handleStartListener)
		} else {
			log.Errorln("[APP] quickSetup: setup failed: %s", message)
		}
		invokeResult("_quickSetup", message)
	})
}

//export setEventListener
func setEventListener(listener unsafe.Pointer) {
	guardCall("setEventListener", func() {
		if eventListener != nil {
			releaseObject(eventListener)
		}
		eventListener = listener
	})
}

//export getTotalTraffic
func getTotalTraffic(onlyStatisticsProxy bool) unsafe.Pointer {
	var dataStr string
	guardCall("getTotalTraffic", func() {
		dataStr = handleGetTotalTraffic(onlyStatisticsProxy)
	})
	return allocateString(dataStr)
}

//export getTraffic
func getTraffic(onlyStatisticsProxy bool) unsafe.Pointer {
	var dataStr string
	guardCall("getTraffic", func() {
		dataStr = handleGetTraffic(onlyStatisticsProxy)
	})
	return allocateString(dataStr)
}

func sendMessage(message Message) {
	defer func() { _ = recover() }()
	data, err := json.Marshal(message)
	if err != nil {
		return
	}
	invokeResult("_event", string(data))
}

//export stopTun
func stopTun() {
	guardCall("stopTun", func() {
		handleStopTun()
		if isRunning.Load() {
			handleStopListener()
		}
	})
}

//export suspend
func suspend(suspended bool) {
	guardCall("suspend", func() {
		handleSuspend(suspended)
	})
}

//export forceGC
func forceGC() {
	guardCall("forceGC", handleForceGC)
}

//export updateDns
func updateDns(s unsafe.Pointer) {
	guardCall("updateDns", func() {
		handleUpdateDns(takeCString(s))
	})
}

//export pollResults
func pollResults() unsafe.Pointer {
	var dataStr string
	guardCall("pollResults", func() {
		dataStr = getPendingResults()
	})
	return allocateString(dataStr)
}
