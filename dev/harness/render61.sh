#!/bin/bash
set -e
cp /home/sandbox/and/kb/app/src/main/java/com/phonekb/*.java /home/sandbox/and/kbp/app/src/main/java/com/phonekb/
rm -rf /home/sandbox/and/kbp/app/src/main/res
cp -r /home/sandbox/and/kb/app/src/main/res /home/sandbox/and/kbp/app/src/main/
cp /home/sandbox/and/kb/app/src/main/AndroidManifest.xml /home/sandbox/and/kbp/app/src/main/
rm -rf /home/sandbox/and/kbp/app/build/reports/paparazzi /home/sandbox/and/kbp/app/build/test-results
cd /home/sandbox/and/kbp
PATH=/home/sandbox/and/gradle-8.7/bin:$PATH ANDROID_HOME=/home/sandbox/and/sdk ANDROID_SDK_ROOT=/home/sandbox/and/sdk JAVA_HOME=/home/sandbox/and/jdk17 \
  gradle --offline -q testDebugUnitTest 2>&1 | grep -v "deprecat" | tail -25
mkdir -p /downloads/kb61
python3 - <<'PY'
import json, shutil, glob, os
base = '/home/sandbox/and/kbp/app/build/reports/paparazzi/debug/'
runs = sorted(glob.glob(base + 'runs/*.js'))
n = 0
for r in runs:
    s = open(r).read()
    try: items = json.loads(s[s.index('= ') + 2:].rstrip().rstrip(';'))
    except Exception: continue
    for it in items:
        name = it['name'].replace('-NIGHT', '')
        shutil.copy(base + it['file'], '/downloads/kb61/%s.png' % name)
        n += 1
print('snapshots:', n, 'from', len(runs), 'runs')
PY
