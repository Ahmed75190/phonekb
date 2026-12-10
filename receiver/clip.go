package main

import (
	"os"
	"sync"
)

// Clipboard is the PC clipboard. Get returns text and whether reading worked.
type Clipboard interface {
	Get() (string, bool)
	Set(s string)
}

// fileClipboard is a test stand-in: the "clipboard" is a file.
type fileClipboard struct {
	mu   sync.Mutex
	path string
}

func (f *fileClipboard) Get() (string, bool) {
	f.mu.Lock()
	defer f.mu.Unlock()
	b, err := os.ReadFile(f.path)
	if err != nil {
		return "", true
	}
	return string(b), true
}
func (f *fileClipboard) Set(s string) {
	f.mu.Lock()
	defer f.mu.Unlock()
	os.WriteFile(f.path, []byte(s), 0600)
}
