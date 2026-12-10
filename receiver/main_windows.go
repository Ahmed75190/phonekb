//go:build windows

package main

import (
	"bytes"
	"encoding/binary"
	"flag"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"syscall"
	"time"
	"unsafe"

	"fyne.io/systray"
	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const runKey = `Software\Microsoft\Windows\CurrentVersion\Run`

func msgBox(title, text string) {
	go func() {
		runtime.LockOSThread()
		t, _ := syscall.UTF16PtrFromString(title)
		x, _ := syscall.UTF16PtrFromString(text)
		// MB_OK | MB_ICONINFORMATION | MB_TOPMOST | MB_SETFOREGROUND
		syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(x)), uintptr(unsafe.Pointer(t)), 0x40|0x40000|0x10000)
	}()
}

func autostartOn() bool {
	k, err := registry.OpenKey(registry.CURRENT_USER, runKey, registry.QUERY_VALUE)
	if err != nil {
		return false
	}
	defer k.Close()
	_, _, err = k.GetStringValue("PhoneKB")
	return err == nil
}

func setAutostart(on bool) {
	k, _, err := registry.CreateKey(registry.CURRENT_USER, runKey, registry.SET_VALUE)
	if err != nil {
		return
	}
	defer k.Close()
	if on {
		exe, _ := os.Executable()
		k.SetStringValue("PhoneKB", `"`+exe+`"`)
	} else {
		k.DeleteValue("PhoneKB")
	}
}

func makeIcon() []byte {
	img := image.NewRGBA(image.Rect(0, 0, 32, 32))
	bg := color.RGBA{0x67, 0x50, 0xA4, 255}
	fg := color.RGBA{255, 255, 255, 255}
	for y := 0; y < 32; y++ {
		for x := 0; x < 32; x++ {
			dx, dy := float64(x)-15.5, float64(y)-15.5
			if dx*dx+dy*dy < 15.5*15.5 {
				img.Set(x, y, bg)
			}
		}
	}
	for r := 0; r < 3; r++ { // keyboard keys
		for c := 0; c < 4; c++ {
			x0, y0 := 6+c*5, 9+r*5
			for y := y0; y < y0+3; y++ {
				for x := x0; x < x0+4; x++ {
					img.Set(x, y, fg)
				}
			}
		}
	}
	var p bytes.Buffer
	png.Encode(&p, img)
	var b bytes.Buffer
	binary.Write(&b, binary.LittleEndian, []uint16{0, 1, 1})
	b.Write([]byte{32, 32, 0, 0})
	binary.Write(&b, binary.LittleEndian, []uint16{1, 32})
	binary.Write(&b, binary.LittleEndian, uint32(p.Len()))
	binary.Write(&b, binary.LittleEndian, uint32(22))
	b.Write(p.Bytes())
	return b.Bytes()
}

func main() {
	tcp := flag.Int("tcp", 48222, "TCP port")
	udp := flag.Int("udp", 48221, "UDP discovery port")
	flag.Parse()

	if _, err := windows.CreateMutex(nil, false, windows.StringToUTF16Ptr(`Local\PhoneKBReceiver`)); err == windows.ERROR_ALREADY_EXISTS {
		return // already running (see tray icon)
	}
	dir := filepath.Join(os.Getenv("LOCALAPPDATA"), "PhoneKB")
	os.MkdirAll(dir, 0700)
	lf, _ := os.OpenFile(filepath.Join(dir, "log.txt"), os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0600)
	logf := func(f string, a ...any) {
		if lf != nil {
			fmt.Fprintf(lf, time.Now().Format("15:04:05 ")+f+"\n", a...)
		}
	}

	var pairItem, countItem *systray.MenuItem
	var s *server
	refresh := func() {
		if countItem != nil && s != nil {
			countItem.SetTitle(fmt.Sprintf("Paired phones: %d", s.DeviceCount()))
		}
	}
	statusPath := filepath.Join(dir, "status.html")
	// writeStatus renders the one page that shows the ports, the self-check, the firewall state and the QR.
	writeStatus := func(open bool) {
		if s == nil {
			return
		}
		s.mu.Lock()
		code := s.code
		n := len(s.devices)
		s.mu.Unlock()
		sc := s.runSelfCheck(*udp)
		page := statusHTML(pairURI(code, *tcp), code, sc, n, *tcp, *udp, receiverVersion)
		if os.WriteFile(statusPath, []byte(page), 0600) != nil {
			return
		}
		if open {
			cmd := exec.Command("rundll32", "url.dll,FileProtocolHandler", statusPath)
			cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
			cmd.Start()
		}
	}
	onCode := func(code string, open bool, announce bool) {
		if pairItem != nil && !(s != nil && s.fixedPIN != "") {
			if open {
				pairItem.SetTitle("Pairing code: " + code)
			} else {
				pairItem.SetTitle("Pair a new phone...")
			}
		}
		if open && s != nil && s.fixedPIN != "" {
			pairItem.SetTitle("Pairing: fixed PIN (phonekb.conf)")
			return
		}
		if open && announce {
			writeStatus(true)
			msgBox("PhoneKB pairing", "A page with a QR code was opened in your browser.\nIn PhoneKB on your phone tap Scan QR.\n\nOr type this code in the app:\n\n      "+code+"\n\nOnly needed once.")
		}
	}
	onChange := func() { refresh() }

	var err error
	s, err = start(*tcp, *udp, filepath.Join(dir, "paired.json"), realInjector(), winClipboard{}, logf, onCode, onChange)
	if err != nil {
		msgBox("PhoneKB", "Could not start: "+err.Error()+"\nIs another copy running?")
		time.Sleep(10 * time.Second)
		return
	}
	if fw := ensureFirewall(); fw != "allowed" {
		logf("firewall: %s", fw)
	}
	// First run: start with Windows by default (can be turned off in the tray menu) and show the status page once.
	marker := filepath.Join(dir, "first-run-done")
	if _, e := os.Stat(marker); e != nil {
		setAutostart(true)
		os.WriteFile(marker, []byte("1"), 0600)
		go func() { time.Sleep(800 * time.Millisecond); writeStatus(true) }()
	}

	systray.Run(func() {
		systray.SetIcon(makeIcon())
		systray.SetTitle("PhoneKB")
		systray.SetTooltip("PhoneKB receiver")
		countItem = systray.AddMenuItem("", "")
		countItem.Disable()
		pairItem = systray.AddMenuItem("Pair a new phone...", "Show a pairing code for a new phone")
		statusItem := systray.AddMenuItem("Show status and pairing...", "Open the status page")
		forgetItem := systray.AddMenuItem("Forget all phones", "Unpair every phone")
		systray.AddSeparator()
		auto := systray.AddMenuItemCheckbox("Start with Windows", "", autostartOn())
		quit := systray.AddMenuItem("Quit", "")
		refresh()
		if s.fixedPIN != "" {
			pairItem.SetTitle("Pairing: fixed PIN (phonekb.conf)")
		} else if s.DeviceCount() == 0 {
			s.mu.Lock()
			pairItem.SetTitle("Pairing code: " + s.code)
			s.mu.Unlock()
		}
		go func() {
			for {
				select {
				case <-pairItem.ClickedCh:
					s.OpenPairing()
				case <-statusItem.ClickedCh:
					writeStatus(true)
				case <-forgetItem.ClickedCh:
					s.ForgetAll()
				case <-auto.ClickedCh:
					if auto.Checked() {
						auto.Uncheck()
						setAutostart(false)
					} else {
						auto.Check()
						setAutostart(true)
					}
				case <-quit.ClickedCh:
					systray.Quit()
				}
			}
		}()
	}, func() { os.Exit(0) })
}
