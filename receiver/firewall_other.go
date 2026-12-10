//go:build !windows

package main

import "os"

const receiverVersion = "6.0-dev"

func exePath() string {
	p, err := os.Executable()
	if err != nil {
		return "phonekb-receiver"
	}
	return p
}

// firewallStatus is a Windows concept; the console build reports that it is not checked.
func firewallStatus() string { return "unknown" }

func ensureFirewall() string { return "unknown" }
