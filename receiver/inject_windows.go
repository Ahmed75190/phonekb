//go:build windows

package main

import (
	"errors"
	"syscall"
	"unicode/utf16"
	"unsafe"
)

var (
	user32        = syscall.NewLazyDLL("user32.dll")
	procSendInput = user32.NewProc("SendInput")
)

const (
	inputKeyboard    = 1
	keyeventfKeyUp   = 0x0002
	keyeventfUnicode = 0x0004
)

// 64-bit INPUT layout: type(4)+pad(4)+KEYBDINPUT(wVk2,wScan2,dwFlags4,time4,pad4,dwExtraInfo8)+pad8 = 40 bytes
type kbInput struct {
	typ         uint32
	_           uint32
	wVk         uint16
	wScan       uint16
	dwFlags     uint32
	time        uint32
	_           uint32
	dwExtraInfo uintptr
	_           [8]byte
}

type winInjector struct{}

func realInjector() Injector { return winInjector{} }

func send(in []kbInput) {
	if len(in) == 0 {
		return
	}
	procSendInput.Call(uintptr(len(in)), uintptr(unsafe.Pointer(&in[0])), unsafe.Sizeof(in[0]))
}

func vkIn(vk uint16, up bool) kbInput {
	k := kbInput{typ: inputKeyboard, wVk: vk}
	if up {
		k.dwFlags = keyeventfKeyUp
	}
	return k
}

func (winInjector) Text(s string) error {
	var in []kbInput
	for _, u := range utf16.Encode([]rune(s)) {
		switch u {
		case '\n', '\r':
			in = append(in, vkIn(0x0D, false), vkIn(0x0D, true))
			continue
		case '\t':
			in = append(in, vkIn(0x09, false), vkIn(0x09, true))
			continue
		}
		in = append(in,
			kbInput{typ: inputKeyboard, wScan: u, dwFlags: keyeventfUnicode},
			kbInput{typ: inputKeyboard, wScan: u, dwFlags: keyeventfUnicode | keyeventfKeyUp})
	}
	for i := 0; i < len(in); i += 200 {
		j := i + 200
		if j > len(in) {
			j = len(in)
		}
		send(in[i:j])
	}
	return nil
}

func (winInjector) Key(name string, mods []string) error {
	vk, ok := vkFor(name)
	if !ok {
		return errors.New("bad key")
	}
	var mv []uint16
	for _, m := range mods {
		v, ok := modVK(m)
		if !ok {
			return errors.New("bad mod")
		}
		mv = append(mv, v)
	}
	var in []kbInput
	for _, v := range mv {
		in = append(in, vkIn(v, false))
	}
	in = append(in, vkIn(vk, false), vkIn(vk, true))
	for i := len(mv) - 1; i >= 0; i-- {
		in = append(in, vkIn(mv[i], true))
	}
	send(in)
	return nil
}
