package main

import (
	"encoding/base64"
	"fmt"
	"html"
	"net"
	"os"
	"sort"
	"strings"

	qrcode "github.com/skip2/go-qrcode"
)

// localHosts lists this PC's IPv4 addresses (PHONEKB_HOSTS overrides, for tests).
func localHosts() []string {
	if e := os.Getenv("PHONEKB_HOSTS"); e != "" {
		return strings.Split(e, ",")
	}
	var priv, other []string
	ifs, _ := net.Interfaces()
	for _, ifc := range ifs {
		if ifc.Flags&net.FlagUp == 0 || ifc.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := ifc.Addrs()
		for _, a := range addrs {
			ip, _, err := net.ParseCIDR(a.String())
			if err != nil || ip.To4() == nil || ip.IsLinkLocalUnicast() {
				continue
			}
			if ip.IsPrivate() {
				priv = append(priv, ip.String())
			} else {
				other = append(other, ip.String())
			}
		}
	}
	sort.Strings(priv)
	return append(priv, other...)
}

func pairURI(code string, port int) string {
	return fmt.Sprintf("phonekb://pair?c=%s&p=%d&h=%s", code, port, strings.Join(localHosts(), ","))
}

func pairPNG(uri string) []byte {
	b, _ := qrcode.Encode(uri, qrcode.Medium, 480)
	return b
}

func pairHTML(uri, code string) string {
	img := base64.StdEncoding.EncodeToString(pairPNG(uri))
	return `<!doctype html><html><head><meta charset="utf-8"><title>PhoneKB pairing</title>
<style>body{margin:0;font-family:Segoe UI,Roboto,sans-serif;background:#FEF7FF;color:#1D192B;display:flex;justify-content:center;padding:32px}
.c{background:#EADDFF;border-radius:36px;padding:32px 40px;text-align:center;max-width:520px}
img{width:300px;height:300px;border-radius:24px;background:#fff;padding:12px}
.code{font-size:44px;letter-spacing:10px;font-weight:700;color:#21005D;margin:12px 0}
p{font-size:17px;line-height:1.5}</style></head><body><div class="c">
<h1>Pair your phone</h1>
<img alt="QR code" src="data:image/png;base64,` + img + `">
<p>Open PhoneKB on your phone (same Wi-Fi), tap <b>Scan QR</b> and point it here.</p>
<p>No camera? Type this code in the app:</p>
<div class="code">` + html.EscapeString(code) + `</div>
<p style="font-size:14px;opacity:.7">The code works once. You can close this page.</p>
</div></body></html>`
}
