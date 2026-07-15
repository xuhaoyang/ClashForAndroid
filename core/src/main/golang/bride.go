//go:build android && cgo

package main

/*
#include <stdlib.h>

typedef void (*protect_fn_t)(void*, int);
typedef char* (*resolve_fn_t)(void*, int, const char*, const char*, int);
typedef void (*release_fn_t)(void*);

static protect_fn_t g_protect_fn = NULL;
static resolve_fn_t g_resolve_fn = NULL;
static release_fn_t g_release_fn = NULL;

static void set_protect_fn(void *fn) {
    g_protect_fn = (protect_fn_t)fn;
}
static void set_resolve_fn(void *fn) {
    g_resolve_fn = (resolve_fn_t)fn;
}
static void set_release_fn(void *fn) {
    g_release_fn = (release_fn_t)fn;
}

static void call_protect(void *cb, int fd) {
    if (g_protect_fn) g_protect_fn(cb, fd);
}

static char* call_resolve(void *cb, int protocol, const char *source, const char *target, int uid) {
    if (g_resolve_fn) return g_resolve_fn(cb, protocol, source, target, uid);
    return NULL;
}

static void call_release(void *cb) {
    if (g_release_fn) g_release_fn(cb);
}
*/
import "C"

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

//export registerCallbacks
func registerCallbacks(protectFn, resolveFn, releaseFn unsafe.Pointer) {
	C.set_protect_fn(protectFn)
	C.set_resolve_fn(resolveFn)
	C.set_release_fn(releaseFn)
}

func protect(callback unsafe.Pointer, fd int) {
	C.call_protect(callback, C.int(fd))
}

func resolveProcess(callback unsafe.Pointer, protocol int, source, target string, uid int) string {
	cSource := C.CString(source)
	defer C.free(unsafe.Pointer(cSource))
	cTarget := C.CString(target)
	defer C.free(unsafe.Pointer(cTarget))
	result := C.call_resolve(callback, C.int(protocol), cSource, cTarget, C.int(uid))
	if result == nil {
		return ""
	}
	goResult := C.GoString(result)
	C.free(unsafe.Pointer(result))
	return goResult
}

func releaseObject(callback unsafe.Pointer) {
	C.call_release(callback)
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
