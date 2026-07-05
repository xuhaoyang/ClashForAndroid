//go:build android && !cgo

package main

import (
	"sync"
)

var (
	resultCallbacks = sync.Map{}
	protectRequests = make(chan protectRequest, 100)
	resolveRequests = make(chan resolveRequest, 100)
)

type protectRequest struct {
	fd int
}

type resolveRequest struct {
	protocol int
	source   string
	target   string
	uid      int
	result   chan string
}

func protect(callback unsafe.Pointer, fd int) {
	select {
	case protectRequests <- protectRequest{fd: fd}:
	default:
	}
}

func resolveProcess(callback unsafe.Pointer, protocol int, source, target string, uid int) string {
	result := make(chan string, 1)
	req := resolveRequest{
		protocol: protocol,
		source:   source,
		target:   target,
		uid:      uid,
		result:   result,
	}
	select {
	case resolveRequests <- req:
		return <-result
	default:
		return ""
	}
}

func invokeResult(callback unsafe.Pointer, data string) {
	if callback == nil {
		return
	}
	if fn, ok := resultCallbacks.Load(uintptr(callback)); ok {
		if f, ok := fn.(func(string)); ok {
			f(data)
		}
	}
}

func releaseObject(callback unsafe.Pointer) {
	if callback == nil {
		return
	}
	resultCallbacks.Delete(uintptr(callback))
}

func registerCallback(callback unsafe.Pointer, fn func(string)) {
	resultCallbacks.Store(uintptr(callback), fn)
}

func takeCString(s *byte) string {
	return ""
}

func getProtectRequests() <-chan protectRequest {
	return protectRequests
}

func getResolveRequests() <-chan resolveRequest {
	return resolveRequests
}