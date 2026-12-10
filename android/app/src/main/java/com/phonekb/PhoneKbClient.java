package com.phonekb;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;

/** Platform-independent client: discovery, pairing, auth, reconnect, sending keys. No Android classes. */
public class PhoneKbClient {
    public enum State { SEARCHING, NEED_PAIR, CONNECTING, CONNECTED, RECONNECTING }

    public interface Store { String get(String k); void put(String k, String v); void remove(String k); }
    public interface Listener { void onState(State s, String detail); }
    public interface ClipListener { void onClip(String text); }

    private final Store store;
    private final Listener listener;
    private volatile ClipListener clipListener;
    private final String deviceId, deviceName;
    private final int udpPort;
    private final List<String> extraTargets;
    private final Object lock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile Thread loop;
    private volatile Socket sock;
    private volatile OutputStream out;
    // Everything the keyboard sends goes through this queue, so a touch never waits on the network.
    private final Object qLock = new Object();
    private final java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<String>();
    private Thread writer;
    private String pendingCode;
    private String lastError;
    // Receivers heard on the network: {host, name, port}. Only the settings screen reads this.
    private final java.util.List<String[]> found = java.util.Collections.synchronizedList(new java.util.ArrayList<String[]>());

    public PhoneKbClient(Store store, Listener l, String deviceId, String deviceName, int udpPort, List<String> extraTargets) {
        this.store = store; this.listener = l; this.deviceId = deviceId; this.deviceName = deviceName;
        this.udpPort = udpPort; this.extraTargets = extraTargets == null ? new ArrayList<String>() : extraTargets;
    }

    public void start() {
        if (!running.compareAndSet(false, true)) return;
        loop = new Thread(new Runnable() { public void run() { runLoop(); } }, "phonekb-loop");
        loop.setDaemon(true);
        loop.start();
    }

    private boolean active() { return running.get() && Thread.currentThread() == loop; }

    public void stop() {
        running.set(false);
        closeSock();
        synchronized (lock) { lock.notifyAll(); }
    }

    /** User typed the code shown on the PC. */
    public void pair(String code) {
        synchronized (lock) { pendingCode = code.trim(); lock.notifyAll(); }
    }

    /** Forget the paired PC; go back to searching. */
    public void forget() {
        store.remove("token"); store.remove("host"); store.remove("port");
        store.remove("prefHost"); store.remove("prefPort");
        closeSock();
        synchronized (lock) { lock.notifyAll(); }
    }

    public String lastError() { return lastError; }

    /** Wakes the connection loop so a changed PC choice takes effect at once instead of after the next sleep. */
    public void poke() { synchronized (lock) { lock.notifyAll(); } }

    public void setClipListener(ClipListener l) { clipListener = l; }

    public boolean sendClip(String s) { return s.length() > 0 && s.length() <= 100000 && send("{\"t\":\"clip\",\"s\":" + q(s) + "}"); }

    /** Parsed QR content: phonekb://pair?c=123456&p=48222&h=ip1,ip2 */
    public static class PairInfo { public String code; public int port; public List<String> hosts = new ArrayList<String>(); }

    public static PairInfo parsePairUri(String uri) {
        if (uri == null || !uri.startsWith("phonekb://pair?")) return null;
        PairInfo pi = new PairInfo();
        for (String kv : uri.substring("phonekb://pair?".length()).split("&")) {
            String[] a = kv.split("=", 2);
            if (a.length != 2) continue;
            if (a[0].equals("c")) pi.code = a[1];
            else if (a[0].equals("p")) { try { pi.port = Integer.parseInt(a[1]); } catch (NumberFormatException e) { return null; } }
            else if (a[0].equals("h")) for (String h : a[1].split(",")) if (h.length() > 0) pi.hosts.add(h);
        }
        if (pi.code == null || !pi.code.matches("\\d{6,12}") || pi.port <= 0 || pi.port > 65535 || pi.hosts.isEmpty()) return null;
        return pi;
    }

    /** Pair using a scanned QR. Replaces any current pairing. Returns false if the QR is not a PhoneKB code. */
    public boolean pairFromUri(String uri) {
        final PairInfo pi = parsePairUri(uri);
        if (pi == null) return false;
        new Thread(new Runnable() { public void run() {
            String found = null;
            for (String h : pi.hosts) {
                try { Socket t = new Socket(); t.connect(new InetSocketAddress(h, pi.port), 1500); t.close(); found = h; break; } catch (IOException ignored) {}
            }
            if (found == null) found = pi.hosts.get(0);
            store.remove("token");
            store.put("host", found); store.put("port", String.valueOf(pi.port));
            closeSock();
            lastError = null;
            pair(pi.code);
        } }, "phonekb-qr").start();
        return true;
    }

    // ---------- sending ----------
    public boolean sendText(String s) { return s.length() > 0 && send("{\"t\":\"text\",\"s\":" + q(s) + "}"); }

    public boolean sendKey(String key, String... mods) {
        StringBuilder sb = new StringBuilder("{\"t\":\"key\",\"k\":" + q(key) + ",\"mods\":[");
        for (int i = 0; i < mods.length; i++) { if (i > 0) sb.append(','); sb.append(q(mods[i])); }
        return send(sb.append("]}").toString());
    }

    /**
     * Queues one message and returns at once. The socket is written by the writer thread, so a key press never
     * waits for the network: if the PC stalls, the touch handler still returns immediately.
     */
    private boolean send(String json) {
        OutputStream o = out;
        if (o == null) return false;
        synchronized (qLock) {
            if (out != o) return false;
            if (queue.size() >= 512) return false;   // link is stuck; do not grow without bound
            queue.add(json);
            qLock.notifyAll();
        }
        return true;
    }

    /** Drains the queue onto the socket. One per connection. */
    private void startWriter(final Socket s, final OutputStream o) {
        Thread t = new Thread(new Runnable() { public void run() {
            while (true) {
                String msg;
                synchronized (qLock) {
                    while (queue.isEmpty()) {
                        if (sock != s || out != o) return;
                        try { qLock.wait(500); } catch (InterruptedException e) { return; }
                    }
                    if (sock != s || out != o) return;
                    msg = queue.poll();
                }
                try {
                    o.write((msg + "\n").getBytes(StandardCharsets.UTF_8));
                    o.flush();
                } catch (IOException e) { closeSock(); return; }
            }
        } }, "phonekb-writer");
        t.setDaemon(true);
        t.start();
    }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') b.append("\\\""); else if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n"); else if (c == '\r') b.append("\\r"); else if (c == '\t') b.append("\\t");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
        }
        return b.append('"').toString();
    }

    /** Reads a JSON string value with full unescaping. */
    static String jsonStr(String json, String name) {
        int i = json.indexOf("\"" + name + "\"");
        if (i < 0) return null;
        i = json.indexOf(':', i);
        if (i < 0) return null;
        i++;
        while (i < json.length() && json.charAt(i) == ' ') i++;
        if (i >= json.length() || json.charAt(i) != '"') return null;
        i++;
        StringBuilder b = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= json.length()) return null;
            char e = json.charAt(i++);
            switch (e) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 > json.length()) return null;
                    try { b.append((char) Integer.parseInt(json.substring(i, i + 4), 16)); } catch (NumberFormatException x) { return null; }
                    i += 4; break;
                default: b.append(e);
            }
        }
        return null;
    }

    static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    // ---------- loop ----------
    private void state(State s, String d) { listener.onState(s, d); }

    private void closeSock() {
        Socket s = sock; out = null;
        synchronized (qLock) { queue.clear(); qLock.notifyAll(); }
        if (s != null) try { s.close(); } catch (IOException ignored) {}
    }

    private void sleep(long ms) {
        synchronized (lock) { try { lock.wait(ms); } catch (InterruptedException ignored) {} }
    }

    private void runLoop() {
        int failures = 0;
        int searchSleep = 1500;
        while (active()) {
            String host = store.get("host");
            int port = 0;
            if (host != null) { try { port = Integer.parseInt(store.get("port")); } catch (Exception e) { host = null; } }
            if (host == null) {
                // A PC he picked by hand is used as-is, so the keyboard stops hunting for another one.
                String ph = store.get("prefHost");
                if (ph != null && ph.length() > 0) {
                    try { port = Integer.parseInt(store.get("prefPort")); host = ph; } catch (Exception ignored) { host = null; }
                }
            }
            if (host == null) {
                state(State.SEARCHING, "");
                String[] f = discover(1500);
                if (f == null) { sleep(searchSleep); if (searchSleep < 6000) searchSleep += 1000; continue; }
                searchSleep = 1500;
                host = f[0]; port = Integer.parseInt(f[1]);
                store.put("host", host); store.put("port", String.valueOf(port));
                failures = 0;
            }
            String token = store.get("token");
            String code = null;
            if (token == null) {
                state(State.NEED_PAIR, lastError == null ? "" : lastError);
                synchronized (lock) {
                    while (active() && pendingCode == null && store.get("token") == null && store.get("host") != null) {
                        try { lock.wait(1000); } catch (InterruptedException ignored) {}
                    }
                    code = pendingCode; pendingCode = null;
                }
                if (!active()) break;
                if (code == null) continue; // forgotten or token appeared
            } else {
                state(failures > 0 ? State.RECONNECTING : State.CONNECTING, "");
            }
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(host, port), 3000);
                s.setTcpNoDelay(true);
                s.setSoTimeout(5000);
                sock = s;
                OutputStream o = s.getOutputStream();
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                if (code != null) {
                    o.write(("{\"t\":\"pair\",\"id\":" + q(deviceId) + ",\"name\":" + q(deviceName) + ",\"code\":" + q(code) + "}\n").getBytes(StandardCharsets.UTF_8));
                } else {
                    o.write(("{\"t\":\"auth\",\"id\":" + q(deviceId) + ",\"token\":" + q(token) + "}\n").getBytes(StandardCharsets.UTF_8));
                }
                o.flush();
                String line = r.readLine();
                if (line == null) throw new IOException("closed");
                String t = field(line, "t");
                if ("paired".equals(t)) { store.put("token", field(line, "token")); lastError = null; }
                else if ("ok".equals(t)) { /* authed */ }
                else {
                    String m = field(line, "m");
                    s.close();
                    if ("unauthorized".equals(m)) { store.remove("token"); lastError = "unauthorized"; }
                    else if (m != null) { lastError = m; }
                    continue;
                }
                lastError = null; failures = 0;
                synchronized (qLock) { queue.clear(); }
                out = o;
                startWriter(s, o);
                state(State.CONNECTED, host);
                s.setSoTimeout(40000); // PC answers our 15 s pings, so silence for 40 s means the link is dead
                final Socket cur = s;
                final Thread me = Thread.currentThread();
                Thread pinger = new Thread(new Runnable() { public void run() {
                    while (running.get() && loop == me && sock == cur && !cur.isClosed()) {
                        try { Thread.sleep(15000); } catch (InterruptedException e) { return; }
                        if (sock != cur || !send("{\"t\":\"ping\"}")) return;
                    }
                } }, "phonekb-ping");
                pinger.setDaemon(true);
                pinger.start();
                while (active() && sock == s && !s.isClosed()) {
                    String l = r.readLine(); // throws on timeout or close
                    if (l == null) break;
                    if ("clip".equals(field(l, "t"))) {
                        String txt = jsonStr(l, "s");
                        ClipListener cl = clipListener;
                        if (txt != null && cl != null) cl.onClip(txt);
                    }
                }
                pinger.interrupt();
            } catch (IOException e) {
                failures++;
            } finally {
                closeSock();
            }
            if (!active()) break;
            failures++;
            state(State.RECONNECTING, "");
            if (failures >= 3) { store.remove("host"); store.remove("port"); failures = 0; } // PC IP may have changed: rediscover
            sleep(1000);
        }
    }

    // ---------- discovery ----------
    private void remember(String host, String name, String port) {
        synchronized (found) {
            for (int i = 0; i < found.size(); i++) {
                if (found.get(i)[0].equals(host)) { found.set(i, new String[]{host, name, port}); return; }
            }
            found.add(0, new String[]{host, name, port});
            while (found.size() > 20) found.remove(found.size() - 1);
        }
    }

    /** Every receiver heard on the network so far: {host, name, port}. */
    public java.util.List<String[]> devices() {
        synchronized (found) { return new java.util.ArrayList<String[]>(found); }
    }

    /** Listens for a while and collects every receiver that answers, for the settings screen's picker. */
    public java.util.List<String[]> scan(int ms) { discover(ms, true); return devices(); }

    /** @return {host, port} or null */
    public String[] discover(int timeoutMs) { return discover(timeoutMs, false); }

    private String[] discover(int timeoutMs, boolean collectAll) {
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setBroadcast(true);
            ds.setSoTimeout(300);
            byte[] probe = "PHONEKB?1".getBytes(StandardCharsets.UTF_8);
            Set<String> targets = new LinkedHashSet<String>(extraTargets);
            targets.add("255.255.255.255");
            try {
                for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                        if (ia.getBroadcast() != null) targets.add(ia.getBroadcast().getHostAddress());
                    }
                }
            } catch (SocketException ignored) {}
            long end = System.currentTimeMillis() + timeoutMs;
            long nextProbe = 0;
            byte[] buf = new byte[512];
            while (System.currentTimeMillis() < end && running.get()) {
                if (System.currentTimeMillis() >= nextProbe) {
                    for (String t : targets) {
                        try { ds.send(new DatagramPacket(probe, probe.length, InetAddress.getByName(t), udpPort)); } catch (IOException ignored) {}
                    }
                    nextProbe = System.currentTimeMillis() + 500;
                }
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { ds.receive(p); } catch (SocketTimeoutException e) { continue; }
                String s = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                if (!"phonekb".equals(field(s, "app"))) continue;
                Matcher m = Pattern.compile("\"port\"\\s*:\\s*(\\d+)").matcher(s);
                if (!m.find()) continue;
                String ip = p.getAddress().getHostAddress();
                remember(ip, field(s, "name"), m.group(1));
                if (collectAll) continue;
                return new String[]{ip, m.group(1)};
            }
        } catch (IOException ignored) {}
        return null;
    }
}
