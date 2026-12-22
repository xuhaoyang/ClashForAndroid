//go:build android && cgo

package main

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime/debug"
	"strings"
	"sync/atomic"
	"time"

	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
)

const maxCrashLogBytes = 1 << 20 // 1 MiB

var (
	panicCount       atomic.Int64
	lastPanicAtNano  atomic.Int64
	lastActivityNano atomic.Int64
)

func init() {
	lastActivityNano.Store(time.Now().UnixNano())
}

func touchActivity() {
	lastActivityNano.Store(time.Now().UnixNano())
}

// safeGo starts fn in a goroutine with panic containment. A single unrecovered
// panic in any mihomo goroutine (provider updates, TUN callbacks, delay tests,
// logging, etc.) terminates the whole :clash process and leaves the app unable
// to bind the core, so every goroutine must go through this helper.
func safeGo(name string, fn func()) {
	go func() {
		defer recoverPanic(name)
		fn()
	}()
}

// guardCall runs fn on the current goroutine and contains any panic before it
// can cross the CGO boundary. Crossing that boundary with a live Go panic
// aborts the process immediately.
func guardCall(name string, fn func()) (ok bool) {
	defer func() {
		if r := recover(); r != nil {
			reportPanic(name, r)
			ok = false
		}
	}()
	touchActivity()
	fn()
	return true
}

func recoverPanic(name string) {
	if r := recover(); r != nil {
		reportPanic(name, r)
	}
}

func reportPanic(name string, r interface{}) {
	count := panicCount.Add(1)
	lastPanicAtNano.Store(time.Now().UnixNano())
	stack := string(debug.Stack())

	entry := fmt.Sprintf("\n===== PANIC #%d at %s in %s =====\n%v\n%s\n",
		count, time.Now().Format(time.RFC3339), name, r, stack)
	// Persist first: logging itself goes through subscribers that could panic.
	writeCrashLog(entry)

	defer func() { _ = recover() }()
	log.Errorln("[GUARD] recovered panic #%d in %s: %v", count, name, r)
	for _, line := range strings.Split(stack, "\n") {
		if line != "" {
			log.Errorln("[GUARD] %s", line)
		}
	}
}

func writeCrashLog(entry string) {
	defer func() { _ = recover() }()
	homeDir := constant.Path.HomeDir()
	if homeDir == "" {
		return
	}
	path := filepath.Join(homeDir, "crash.log")
	f, err := os.OpenFile(path, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0600)
	if err != nil {
		return
	}
	defer f.Close()

	if info, err := f.Stat(); err == nil && info.Size() > maxCrashLogBytes {
		_ = f.Truncate(0)
		_, _ = f.Seek(0, 0)
	}
	_, _ = f.WriteString(entry)
}
