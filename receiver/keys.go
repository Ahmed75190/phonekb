package main

import "strings"

// vkFor maps allowed key names to Windows virtual-key codes.
func vkFor(name string) (uint16, bool) {
	m := map[string]uint16{
		"enter": 0x0D, "backspace": 0x08, "tab": 0x09, "esc": 0x1B, "space": 0x20,
		"left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28,
		"delete": 0x2E, "home": 0x24, "end": 0x23, "pageup": 0x21, "pagedown": 0x22,
	}
	if v, ok := m[name]; ok {
		return v, true
	}
	if len(name) == 1 {
		c := name[0]
		if c >= 'a' && c <= 'z' {
			return uint16(c - 32), true
		}
		if c >= '0' && c <= '9' {
			return uint16(c), true
		}
	}
	if strings.HasPrefix(name, "f") && len(name) <= 3 {
		n := 0
		for _, ch := range name[1:] {
			if ch < '0' || ch > '9' {
				return 0, false
			}
			n = n*10 + int(ch-'0')
		}
		if n >= 1 && n <= 12 {
			return uint16(0x70 + n - 1), true
		}
	}
	return 0, false
}

func modVK(m string) (uint16, bool) {
	switch m {
	case "ctrl":
		return 0x11, true
	case "shift":
		return 0x10, true
	case "alt":
		return 0x12, true
	}
	return 0, false // no "win" key on purpose
}
