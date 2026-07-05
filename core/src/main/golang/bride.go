//go:build android && cgo

package main

import (
	"encoding/json"
	"sync"
	"unsafe"
)

type PendingResult struct {
	ActionID string `json:"actionId"`
	Data     string `json:"data"`
}

var (
	pendingResults = make([]PendingResult, 0)
	resultsMutex   sync.Mutex
)

func protect(callback unsafe.Pointer, fd int) {
}

func resolveProcess(callback unsafe.Pointer, protocol int, source, target string, uid int) string {
	return ""
}

func invokeResult(actionID string, data string) {
	if actionID == "" {
		return
	}
	resultsMutex.Lock()
	pendingResults = append(pendingResults, PendingResult{
		ActionID: actionID,
		Data:     data,
	})
	resultsMutex.Unlock()
}

func releaseObject(callback unsafe.Pointer) {
}

func registerCallback(callback unsafe.Pointer, fn func(string)) {
}

func takeCString(s unsafe.Pointer) string {
	if s == nil {
		return ""
	}
	var buf []byte
	for i := 0; ; i++ {
		b := *(*byte)(unsafe.Pointer(uintptr(s) + uintptr(i)))
		if b == 0 {
			break
		}
		buf = append(buf, b)
	}
	return string(buf)
}

func getPendingResults() string {
	resultsMutex.Lock()
	if len(pendingResults) == 0 {
		resultsMutex.Unlock()
		return ""
	}
	results := pendingResults
	pendingResults = make([]PendingResult, 0)
	resultsMutex.Unlock()

	data, err := json.Marshal(results)
	if err != nil {
		return ""
	}
	return string(data)
}