//go:build windows

package main

import (
	"os"
	"os/exec"
	"strings"
	"syscall"
)

const receiverVersion = "6.0"

func exePath() string {
	p, err := os.Executable()
	if err != nil {
		return "phonekb-receiver.exe"
	}
	return p
}

// hiddenCmd runs a command with no console window (the receiver is a tray app).
func hiddenCmd(name string, args ...string) (string, error) {
	c := exec.Command(name, args...)
	c.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	out, err := c.CombinedOutput()
	return string(out), err
}

// firewallStatus reports whether Windows Firewall has a rule for this program.
func firewallStatus() string {
	out, err := hiddenCmd("netsh", "advfirewall", "firewall", "show", "rule", "name=PhoneKB")
	if err == nil && strings.Contains(out, "PhoneKB") {
		return "allowed"
	}
	return "missing"
}

// ensureFirewall tries to add the inbound rule. Without Administrator rights this fails and the status page tells
// the user the one command to run.
func ensureFirewall() string {
	st := firewallStatus()
	if st == "allowed" {
		return "allowed"
	}
	out, err := hiddenCmd("netsh", "advfirewall", "firewall", "add", "rule",
		"name=PhoneKB", "dir=in", "action=allow", "program="+exePath(),
		"enable=yes", "profile=private,domain")
	if err != nil || strings.Contains(strings.ToLower(out), "elevation") {
		return "needs_admin"
	}
	if firewallStatus() == "allowed" {
		return "added"
	}
	return "needs_admin"
}
