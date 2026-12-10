//go:build windows

package main

import (
	"syscall"
	"time"
	"unicode/utf16"
	"unsafe"
)

var (
	k32          = syscall.NewLazyDLL("kernel32.dll")
	pOpenClip    = user32.NewProc("OpenClipboard")
	pCloseClip   = user32.NewProc("CloseClipboard")
	pEmptyClip   = user32.NewProc("EmptyClipboard")
	pGetClipData = user32.NewProc("GetClipboardData")
	pSetClipData = user32.NewProc("SetClipboardData")
	pClipSeq     = user32.NewProc("GetClipboardSequenceNumber")
	pGlobalAlloc = k32.NewProc("GlobalAlloc")
	pGlobalLock  = k32.NewProc("GlobalLock")
	pGlobalUnlk  = k32.NewProc("GlobalUnlock")
)

const (
	cfUnicodeText = 13
	gmemMoveable  = 0x0002
)

type winClipboard struct{}

var (
	lastSeq  uintptr
	lastText string
)

func openClip() bool {
	for i := 0; i < 8; i++ {
		if r, _, _ := pOpenClip.Call(0); r != 0 {
			return true
		}
		time.Sleep(25 * time.Millisecond)
	}
	return false
}

func (winClipboard) Get() (string, bool) {
	seq, _, _ := pClipSeq.Call()
	if seq == lastSeq && seq != 0 {
		return lastText, true
	}
	if !openClip() {
		return "", false
	}
	defer pCloseClip.Call()
	text := ""
	if h, _, _ := pGetClipData.Call(cfUnicodeText); h != 0 {
		if p, _, _ := pGlobalLock.Call(h); p != 0 {
			var u []uint16
			for i := uintptr(0); i < 400000; i++ {
				c := *(*uint16)(unsafe.Pointer(p + i*2))
				if c == 0 {
					break
				}
				u = append(u, c)
			}
			pGlobalUnlk.Call(h)
			text = string(utf16.Decode(u))
		}
	}
	lastSeq, lastText = seq, text
	return text, true
}

func (winClipboard) Set(s string) {
	u := utf16.Encode([]rune(s))
	u = append(u, 0)
	h, _, _ := pGlobalAlloc.Call(gmemMoveable, uintptr(len(u)*2))
	if h == 0 {
		return
	}
	p, _, _ := pGlobalLock.Call(h)
	if p == 0 {
		return
	}
	for i, c := range u {
		*(*uint16)(unsafe.Pointer(p + uintptr(i)*2)) = c
	}
	pGlobalUnlk.Call(h)
	if !openClip() {
		return
	}
	pEmptyClip.Call()
	pSetClipData.Call(cfUnicodeText, h)
	pCloseClip.Call()
	lastSeq = 0
}
