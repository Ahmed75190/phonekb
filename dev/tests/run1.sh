#!/bin/bash
# Scenario 1: fresh pair, send text/key/clip, PC->phone clip, then receiver restart + resume, then forget.
cd /tmp/e2e
rm -f paired.json clip.txt recv.log store.txt
JAVA=/home/sandbox/and/jdk17/bin/java

start_recv() {
  /tmp/recv-linux -tcp 48222 -udp 48221 -state /tmp/e2e/paired.json -clipfile /tmp/e2e/clip.txt -qrout /tmp/e2e/pair.html >> /tmp/e2e/recv.log 2>&1 &
  RECV_PID=$!
  sleep 1.5
}

echo "===== SCENARIO 1: fresh pair ====="
start_recv
CODE=$(grep -o 'PAIRING CODE: [0-9]*' /tmp/e2e/recv.log | head -1 | grep -o '[0-9]*')
echo "pairing code shown by the receiver: $CODE"
$JAVA -cp /tmp/e2e/cls Test pair "$CODE" 2>&1
sleep 0.5
echo "--- receiver log"
cat /tmp/e2e/recv.log
echo "--- PC clipboard file after the phone pushed text"
cat /tmp/e2e/clip.txt; echo
echo "--- paired.json"
cat /tmp/e2e/paired.json; echo
echo "--- client store (stands in for SharedPreferences)"
cat /tmp/e2e/store.txt

echo
echo "===== SCENARIO 2: receiver restarts, phone reconnects with the stored token (no re-pair) ====="
kill $RECV_PID 2>/dev/null; wait $RECV_PID 2>/dev/null
sleep 0.5
start_recv
$JAVA -cp /tmp/e2e/cls Test resume 2>&1
sleep 0.5
echo "--- receiver log (tail)"
tail -5 /tmp/e2e/recv.log

echo
echo "===== SCENARIO 3: PC forgets all phones, phone must go back to pairing ====="
kill -USR2 $RECV_PID
sleep 1
$JAVA -cp /tmp/e2e/cls Test forget 2>&1
echo "--- receiver log (tail)"
tail -4 /tmp/e2e/recv.log

kill $RECV_PID 2>/dev/null
wait 2>/dev/null
echo "DONE"
