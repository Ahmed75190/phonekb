// PhoneKB receiver: lets a paired phone type on this computer over the local network.
package main

import (
	"bufio"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

type Injector interface {
	Text(s string) error
	Key(name string, mods []string) error
}

type device struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	Hash string `json:"hash"` // sha256 of token, hex
}

type server struct {
	mu        sync.Mutex
	code      string
	codeAt    time.Time
	fails     int
	devices   []device
	statePath string
	inj       Injector
	tcpPort   int
	logf      func(string, ...any)
	pairOpen  bool
	fixedPIN  string
	lockUntil time.Time
	lockLevel int
	onCode    func(code string, open bool, announce bool)
	onChange  func()
	clip      Clipboard
	lastClip  string
	conns     map[net.Conn]bool
}

func randHex(n int) string { b := make([]byte, n); rand.Read(b); return hex.EncodeToString(b) }

func randCode() string {
	b := make([]byte, 4)
	rand.Read(b)
	v := (uint32(b[0])<<24 | uint32(b[1])<<16 | uint32(b[2])<<8 | uint32(b[3])) % 1000000
	return fmt.Sprintf("%06d", v)
}

func (s *server) newCode(announce bool) {
	if s.fixedPIN != "" {
		s.code = s.fixedPIN
		s.pairOpen = true
		s.fails = 0
		if s.onCode != nil {
			s.onCode(s.code, true, false)
		}
		return
	}
	s.code = randCode()
	s.codeAt = time.Now()
	s.fails = 0
	s.pairOpen = true
	s.logf("PAIRING CODE: %s  (type this on your phone)", s.code)
	s.logf("PAIR-URI: %s", pairURI(s.code, s.tcpPort))
	if s.onCode != nil {
		s.onCode(s.code, true, announce)
	}
}

func (s *server) closePairing() {
	s.pairOpen = false
	s.code = ""
	if s.onCode != nil {
		s.onCode("", false, false)
	}
}

// OpenPairing starts a pairing window (5 minutes) with a fresh code.
func (s *server) OpenPairing() { s.mu.Lock(); s.newCode(true); s.mu.Unlock() }

// ForgetAll unpairs every phone and opens pairing.
func (s *server) ForgetAll() {
	s.mu.Lock()
	s.devices = nil
	s.save()
	s.newCode(true)
	s.mu.Unlock()
	if s.onChange != nil {
		s.onChange()
	}
}

func (s *server) DeviceCount() int { s.mu.Lock(); defer s.mu.Unlock(); return len(s.devices) }

func (s *server) load() {
	b, err := os.ReadFile(s.statePath)
	if err == nil {
		json.Unmarshal(b, &s.devices)
	}
}

func (s *server) save() {
	b, _ := json.MarshalIndent(s.devices, "", " ")
	os.WriteFile(s.statePath, b, 0600)
}

func hashTok(t string) string { h := sha256.Sum256([]byte(t)); return hex.EncodeToString(h[:]) }

type msg struct {
	T     string   `json:"t"`
	ID    string   `json:"id"`
	Name  string   `json:"name"`
	Code  string   `json:"code"`
	Token string   `json:"token"`
	S     string   `json:"s"`
	K     string   `json:"k"`
	Mods  []string `json:"mods"`
}

func reply(c net.Conn, m map[string]any) { b, _ := json.Marshal(m); c.Write(append(b, '\n')) }

func (s *server) tryPair(m msg) (string, string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.pairOpen {
		return "", "pairing_closed"
	}
	if time.Now().Before(s.lockUntil) {
		return "", "locked"
	}
	if s.fixedPIN == "" && time.Since(s.codeAt) > 5*time.Minute {
		if len(s.devices) == 0 {
			s.newCode(false)
		} else {
			s.closePairing()
			return "", "pairing_closed"
		}
	}
	if len(m.ID) == 0 || len(m.ID) > 64 {
		return "", "bad_request"
	}
	if subtle.ConstantTimeCompare([]byte(m.Code), []byte(s.code)) != 1 {
		s.fails++
		if s.fails >= 5 {
			s.fails = 0
			if s.fixedPIN != "" {
				// fixed PIN cannot rotate: lock out guessing, 1 min, doubling up to 30 min
				d := time.Minute << uint(s.lockLevel)
				if d > 30*time.Minute {
					d = 30 * time.Minute
				}
				s.lockLevel++
				s.lockUntil = time.Now().Add(d)
				s.logf("too many wrong PINs, pairing locked for %v", d)
			} else {
				s.logf("too many wrong codes, new code issued")
				s.newCode(false)
			}
		}
		return "", "bad_code"
	}
	tok := randHex(32)
	name := m.Name
	if len(name) > 40 {
		name = name[:40]
	}
	nd := device{m.ID, name, hashTok(tok)}
	replaced := false
	for i, d := range s.devices {
		if d.ID == m.ID {
			s.devices[i] = nd
			replaced = true
		}
	}
	if !replaced {
		s.devices = append(s.devices, nd)
	}
	s.save()
	s.logf("paired device %q", name)
	s.fails = 0
	s.lockLevel = 0
	if s.fixedPIN == "" {
		s.closePairing() // code is single use; pairing stays closed until the user opens it
	}
	if s.onChange != nil {
		go s.onChange()
	}
	return tok, ""
}

func (s *server) checkAuth(m msg) bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	h := hashTok(m.Token)
	for _, d := range s.devices {
		if d.ID == m.ID && subtle.ConstantTimeCompare([]byte(d.Hash), []byte(h)) == 1 {
			return true
		}
	}
	return false
}

func (s *server) handle(c net.Conn) {
	defer c.Close()
	r := bufio.NewReaderSize(c, 1<<20)
	authed := false
	c.SetReadDeadline(time.Now().Add(15 * time.Second))
	for {
		line, err := r.ReadSlice('\n')
		if err != nil || (!authed && len(line) > 4096) {
			return
		}
		var m msg
		if json.Unmarshal(line, &m) != nil {
			return
		}
		if !authed {
			switch m.T {
			case "pair":
				tok, e := s.tryPair(m)
				if e != "" {
					reply(c, map[string]any{"t": "error", "m": e})
					return
				}
				reply(c, map[string]any{"t": "paired", "token": tok})
				authed = true
				s.addConn(c)
				defer s.delConn(c)
			case "auth":
				if !s.checkAuth(m) {
					reply(c, map[string]any{"t": "error", "m": "unauthorized"})
					return
				}
				reply(c, map[string]any{"t": "ok"})
				authed = true
				s.addConn(c)
				defer s.delConn(c)
			default:
				reply(c, map[string]any{"t": "error", "m": "unauthorized"})
				return
			}
			c.SetReadDeadline(time.Now().Add(45 * time.Second))
			continue
		}
		c.SetReadDeadline(time.Now().Add(45 * time.Second)) // phone pings every 15s
		switch m.T {
		case "ping":
			reply(c, map[string]any{"t": "pong"})
		case "text":
			if len(m.S) <= 4000 {
				s.inj.Text(m.S)
			}
		case "clip":
			if len(m.S) > 0 && len(m.S) <= 100000 && s.clip != nil {
				s.mu.Lock()
				s.lastClip = m.S
				s.mu.Unlock()
				s.clip.Set(m.S)
			}
		case "key":
			if err := s.inj.Key(strings.ToLower(m.K), m.Mods); err != nil {
				reply(c, map[string]any{"t": "error", "m": "bad_key"})
			}
		}
	}
}

// discoveryLoop answers "PHONEKB?1" probes on an already-bound socket, so the port is listening before start()
// returns and the self-check can trust what it sees.
func (s *server) discoveryLoop(pc net.PacketConn) {
	host, _ := os.Hostname()
	buf := make([]byte, 256)
	for {
		n, addr, err := pc.ReadFrom(buf)
		if err != nil {
			return
		}
		if strings.TrimSpace(string(buf[:n])) == "PHONEKB?1" {
			b, _ := json.Marshal(map[string]any{"app": "phonekb", "name": host, "port": s.tcpPort})
			pc.WriteTo(b, addr)
		}
	}
}

// start loads state, listens and runs discovery. Pairing opens only if no phone is paired.
func start(tcp, udp int, state string, inj Injector, clip Clipboard, logf func(string, ...any), onCode func(string, bool, bool), onChange func()) (*server, error) {
	s := &server{statePath: state, tcpPort: tcp, logf: logf, inj: inj, clip: clip, onCode: onCode, onChange: onChange, conns: map[net.Conn]bool{}}
	s.load()
	s.fixedPIN = readPIN(logf)
	l, err := net.Listen("tcp", fmt.Sprintf(":%d", tcp))
	if err != nil {
		return nil, errors.New(fmt.Sprintf("cannot listen on port %d: %v", tcp, err))
	}
	logf("PhoneKB receiver %s running. TCP %d, discovery UDP %d. Paired phones: %d", receiverVersion, tcp, udp, len(s.devices))
	if s.fixedPIN != "" {
		logf("Fixed pairing PIN from config is in use (pairing always open, wrong guesses are rate limited)")
	}
	if len(s.devices) == 0 || s.fixedPIN != "" {
		s.mu.Lock()
		s.newCode(true)
		s.mu.Unlock()
	}
	if pc, derr := net.ListenPacket("udp4", fmt.Sprintf(":%d", udp)); derr != nil {
		logf("discovery disabled: %v", derr)
	} else {
		go s.discoveryLoop(pc)
	}
	sc := s.runSelfCheck(udp)
	logf("self-check: tcp-port=%v discovery-responder=%v firewall=%s addresses=%s",
		sc.TCPListen, sc.UDPRespond, sc.Firewall, strings.Join(sc.Addresses, ","))
	go s.clipLoop()
	go func() {
		for {
			c, err := l.Accept()
			if err != nil {
				continue
			}
			go s.handle(c)
		}
	}()
	return s, nil
}

// readPIN reads "pin=NNNNNN" from phonekb.conf next to the exe (or in the state folder). 6-12 digits only.
func readPIN(logf func(string, ...any)) string {
	dirs := []string{}
	if exe, err := os.Executable(); err == nil {
		dirs = append(dirs, filepath.Dir(exe))
	}
	if d := os.Getenv("PHONEKB_CONF_DIR"); d != "" {
		dirs = append(dirs, d)
	}
	if d := os.Getenv("LOCALAPPDATA"); d != "" {
		dirs = append(dirs, filepath.Join(d, "PhoneKB"))
	}
	for _, d := range dirs {
		b, err := os.ReadFile(filepath.Join(d, "phonekb.conf"))
		if err != nil {
			continue
		}
		for _, ln := range strings.Split(string(b), "\n") {
			ln = strings.TrimSpace(ln)
			if strings.HasPrefix(ln, "#") || !strings.Contains(ln, "=") {
				continue
			}
			kv := strings.SplitN(ln, "=", 2)
			if strings.ToLower(strings.TrimSpace(kv[0])) != "pin" {
				continue
			}
			p := strings.TrimSpace(kv[1])
			if len(p) >= 6 && len(p) <= 12 && strings.Trim(p, "0123456789") == "" {
				return p
			}
			logf("ignoring pin in phonekb.conf: must be 6 to 12 digits")
		}
	}
	return ""
}

func (s *server) addConn(c net.Conn) { s.mu.Lock(); s.conns[c] = true; s.mu.Unlock() }
func (s *server) delConn(c net.Conn) { s.mu.Lock(); delete(s.conns, c); s.mu.Unlock() }

// clipLoop sends PC clipboard changes to every authenticated phone.
func (s *server) clipLoop() {
	if s.clip == nil {
		return
	}
	if cur, ok := s.clip.Get(); ok {
		s.mu.Lock()
		s.lastClip = cur // do not push what was already there at start
		s.mu.Unlock()
	}
	for {
		time.Sleep(700 * time.Millisecond)
		s.mu.Lock()
		n := len(s.conns)
		s.mu.Unlock()
		if n == 0 {
			continue // no phone connected: leave the clipboard alone
		}
		cur, ok := s.clip.Get()
		if !ok || cur == "" || len(cur) > 100000 {
			continue
		}
		s.mu.Lock()
		if cur == s.lastClip {
			s.mu.Unlock()
			continue
		}
		s.lastClip = cur
		cs := make([]net.Conn, 0, len(s.conns))
		for c := range s.conns {
			cs = append(cs, c)
		}
		s.mu.Unlock()
		for _, c := range cs {
			reply(c, map[string]any{"t": "clip", "s": cur})
		}
	}
}
