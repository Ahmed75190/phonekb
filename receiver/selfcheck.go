package main

import (
	"encoding/base64"
	"fmt"
	"html"
	"net"
	"strings"
	"time"
)

// selfCheck is what the receiver can prove about itself on this machine, without a phone.
type selfCheck struct {
	TCPListen  bool     // our TCP port accepts a connection
	UDPRespond bool     // our discovery responder answers a probe sent from this machine
	Firewall   string   // "allowed", "added", "missing", "needs_admin", "unknown"
	Addresses  []string // the IPv4 addresses a phone could connect to
}

func (sc selfCheck) OK() bool { return sc.TCPListen && sc.UDPRespond }

// runSelfCheck probes our own listening ports from inside the process. It proves the receiver is reachable on
// this machine's own network stack; it cannot prove a router or a firewall lets the phone in.
func (s *server) runSelfCheck(udpPort int) selfCheck {
	sc := selfCheck{Addresses: localHosts(), Firewall: firewallStatus()}

	if c, err := net.DialTimeout("tcp", fmt.Sprintf("127.0.0.1:%d", s.tcpPort), 800*time.Millisecond); err == nil {
		sc.TCPListen = true
		c.Close()
	}

	if c, err := net.Dial("udp", fmt.Sprintf("127.0.0.1:%d", udpPort)); err == nil {
		c.SetDeadline(time.Now().Add(1200 * time.Millisecond))
		if _, err := c.Write([]byte("PHONEKB?1")); err == nil {
			buf := make([]byte, 512)
			if n, err := c.Read(buf); err == nil && strings.Contains(string(buf[:n]), `"app":"phonekb"`) {
				sc.UDPRespond = true
			}
		}
		c.Close()
	}
	return sc
}

func tick(v bool) string {
	if v {
		return "&#10004;"
	}
	return "&#10008;"
}

// statusHTML is the page the receiver opens: what it is doing, the pairing QR, and the self-check result.
func statusHTML(uri, code string, sc selfCheck, devices, tcpPort, udpPort int, version string) string {
	img := base64.StdEncoding.EncodeToString(pairPNG(uri))
	pairBlock := `<p style="font-size:17px;line-height:1.5">This PC is already paired with a phone. To add another one, open the PhoneKB menu in the tray and choose <b>Pair a new phone</b>.</p>`
	if code != "" {
		pairBlock = `<img alt="QR code" src="data:image/png;base64,` + img + `">
<p>Open PhoneKB on your phone (same Wi-Fi), tap <b>Scan QR</b> and point it at this code.</p>
<p>No camera? Type this code in the app:</p>
<div class="code">` + html.EscapeString(code) + `</div>`
	}

	fw := map[string]string{
		"allowed":     "Windows Firewall already allows PhoneKB.",
		"added":       "Windows Firewall rule added for PhoneKB.",
		"missing":     "No Windows Firewall rule for PhoneKB yet. If the phone cannot find this PC, run the command below once in an Administrator Command Prompt.",
		"needs_admin": "Windows Firewall is not allowing PhoneKB. Run the command below once in an Administrator Command Prompt, then restart the receiver.",
		"unknown":     "Could not read the Windows Firewall state.",
	}[sc.Firewall]

	state := `<span class="bad">not reachable</span>`
	if sc.OK() {
		state = `<span class="ok">ready</span>`
	}

	return `<!doctype html><html><head><meta charset="utf-8"><title>PhoneKB receiver</title>
<style>body{margin:0;font-family:Segoe UI,Roboto,sans-serif;background:#FEF7FF;color:#1D192B;display:flex;justify-content:center;padding:28px}
.c{background:#EADDFF;border-radius:32px;padding:28px 36px;max-width:640px}
h1{margin:0 0 4px;font-size:26px}h2{font-size:18px;margin:26px 0 8px}
img{width:260px;height:260px;border-radius:20px;background:#fff;padding:10px}
.code{font-size:40px;letter-spacing:9px;font-weight:700;color:#21005D;margin:10px 0}
p,li{font-size:16px;line-height:1.5}
table{border-collapse:collapse;margin-top:6px}td{padding:4px 10px 4px 0;font-size:16px;vertical-align:top}
.ok{color:#1B7F3B;font-weight:700}.bad{color:#B3261E;font-weight:700}
code{background:#fff;padding:2px 6px;border-radius:6px;font-size:14px;word-break:break-all}
.small{font-size:13px;opacity:.75}</style></head><body><div class="c">
<h1>PhoneKB receiver ` + html.EscapeString(version) + `</h1>
<p>State: ` + state + ` &middot; paired phones: ` + fmt.Sprint(devices) + `</p>
<table>
<tr><td>Phone connects to</td><td><b>` + strings.Join(sc.Addresses, "<br>") + `</b> port <b>` + fmt.Sprint(tcpPort) + `</b></td></tr>
<tr><td>Discovery (UDP)</td><td>port ` + fmt.Sprint(udpPort) + ` &nbsp;` + tick(sc.UDPRespond) + ` answering on this PC</td></tr>
<tr><td>Keyboard port (TCP)</td><td>port ` + fmt.Sprint(tcpPort) + ` &nbsp;` + tick(sc.TCPListen) + ` accepting on this PC</td></tr>
<tr><td>Firewall</td><td>` + fw + `</td></tr>
</table>
<p class="small">Firewall command (Administrator Command Prompt):<br>
<code>netsh advfirewall firewall add rule name="PhoneKB" dir=in action=allow program="` + html.EscapeString(exePath()) + `" enable=yes profile=private,domain</code></p>
<h2>Pair a phone</h2>
` + pairBlock + `
<h2>What to do</h2>
<ol>
<li>Leave this program running. The tray icon stays while it runs.</li>
<li>Phone and PC on the same Wi-Fi, not a guest network.</li>
<li>On the phone: PhoneKB app, tap <b>Scan QR</b>.</li>
<li>Open any text box on the PC and type on the phone.</li>
</ol>
<p class="small">If the phone keeps saying "searching for the computer": check the firewall line above, make sure both devices are on the same Wi-Fi, and avoid networks that block device-to-device traffic (guest Wi-Fi, some hotel and office networks).</p>
</div></body></html>`
}
