import json, socket, subprocess, time, sys, os, re, signal

# Receiver already started by the shell wrapper on 48222/48221 with a fresh state file.
code = sys.argv[1]
s = socket.create_connection(("127.0.0.1", 48222), timeout=5)
f = s.makefile("rwb")
s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)

def send(o):
    f.write((json.dumps(o) + "\n").encode()); f.flush()

def recv():
    return json.loads(f.readline())

send({"t": "pair", "id": "py-probe", "name": "PyProbe", "code": code})
r = recv()
assert r.get("t") == "paired", r
print("paired ok")

# warm up
for _ in range(20):
    send({"t": "text", "s": "x"})
send({"t": "ping"}); recv()

N = 500
t0 = time.perf_counter()
for _ in range(N):
    send({"t": "text", "s": "ا"})
t_send = time.perf_counter() - t0
send({"t": "ping"})
recv()                       # pong: everything before it has been processed
t_all = time.perf_counter() - t0
print("500 chars: python send-only %.1f ms (%.3f ms/char)" % (t_send * 1000, t_send * 1000 / N))
print("500 chars: send + receiver processing + pong %.1f ms (%.3f ms/char)" % (t_all * 1000, t_all * 1000 / N))

# single character round trip, 20 samples
lat = []
for _ in range(20):
    a = time.perf_counter()
    send({"t": "text", "s": "b"})
    send({"t": "ping"}); recv()
    lat.append((time.perf_counter() - a) * 1000)
lat.sort()
print("single char then ping round trip: median %.2f ms, min %.2f, max %.2f" % (lat[len(lat)//2], lat[0], lat[-1]))
s.close()
