//go:build !windows

package main

import (
	"flag"
	"fmt"
	"os"
	"os/signal"
	"syscall"
	"time"
)

// Console build for Linux/mac testing. SIGUSR1 opens pairing (like the tray menu item on Windows).
func main() {
	tcp := flag.Int("tcp", 48222, "TCP port")
	udp := flag.Int("udp", 48221, "UDP discovery port")
	state := flag.String("state", "phonekb-paired.json", "paired devices file")
	flag.Bool("fake", true, "")
	clipf := flag.String("clipfile", "/tmp/phonekb-fake-clip.txt", "file standing in for the clipboard (tests)")
	qrOut := flag.String("qrout", "", "write the pairing page HTML here when a code is shown (tests)")
	statusOut := flag.String("statusout", "", "write the full status page HTML here (tests)")
	flag.Parse()
	logf := func(f string, a ...any) { fmt.Printf(time.Now().Format("15:04:05 ")+f+"\n", a...) }
	var srv *server
	writeStatus := func() {
		if *statusOut == "" || srv == nil {
			return
		}
		srv.mu.Lock()
		code := srv.code
		n := len(srv.devices)
		srv.mu.Unlock()
		sc := srv.runSelfCheck(*udp)
		page := statusHTML(pairURI(code, *tcp), code, sc, n, *tcp, *udp, receiverVersion)
		os.WriteFile(*statusOut, []byte(page), 0600)
	}
	onCode := func(code string, open bool, announce bool) {
		if open && *qrOut != "" {
			os.WriteFile(*qrOut, []byte(pairHTML(pairURI(code, *tcp), code)), 0600)
		}
		writeStatus()
	}
	s, err := start(*tcp, *udp, *state, fakeInjector{logf}, &fileClipboard{path: *clipf}, logf, onCode, nil)
	if err != nil {
		logf("%v", err)
		os.Exit(1)
	}
	srv = s
	writeStatus()
	ch := make(chan os.Signal, 4)
	signal.Notify(ch, syscall.SIGUSR1, syscall.SIGUSR2)
	for sg := range ch {
		if sg == syscall.SIGUSR1 {
			s.OpenPairing()
		} else {
			s.ForgetAll()
		}
	}
}
