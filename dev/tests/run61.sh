#!/bin/bash
cd /tmp/e2e
rm -f /tmp/e2e/cls/com/phonekb/*.class
/home/sandbox/and/jdk17/bin/javac -d /tmp/e2e/cls \
  /home/sandbox/and/kb/app/src/main/java/com/phonekb/PhoneKbClient.java \
  /tmp/e2e/Test.java /tmp/e2e/PairTest.java /tmp/e2e/ClipTest.java /tmp/e2e/LatTest.java 2>&1 | head -10
bash /tmp/e2e/run1.sh 2>&1 | grep -E "SCENARIO|connected=|sendText=|sendClip=|CLIP_FROM_PC|INJECT|reached=|state |PASS|FAIL" | head -40
