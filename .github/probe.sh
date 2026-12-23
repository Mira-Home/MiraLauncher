#!/bin/bash
# Random taps, as in device-tests.sh, with everything noted that can say why something stopped responding.
set -u
PKG=app.miralauncher; mkdir -p results
adb wait-for-device; adb root > /dev/null; sleep 3; adb wait-for-device; adb logcat -G 16M
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell settings put global hide_error_dialogs 1
adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null; adb shell input keyevent HOME; sleep 5
for s in 42 $1 $(($1 + 100)) $(($1 + 200)); do
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null
  adb shell 'rm -f /data/anr/*'; adb logcat -b all -c; mkdir -p results/$s
  adb shell "while true; do date +%T; cat /proc/loadavg; top -b -n1 -m6 -o PID,%CPU,ARGS | tail -6; sleep 2; done" > results/$s/load.txt & L=$!
  timeout 400 adb shell monkey -p $PKG -s $s --throttle 40 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions --ignore-timeouts 4000 > results/$s/monkey.txt 2>&1
  sleep 8; kill $L
  adb pull /data/anr results/$s/ > /dev/null 2>&1; adb logcat -b all -d | gzip > results/$s/log.gz
  echo "seed $s: $(grep -c '^// CRASH' results/$s/monkey.txt) crashes, not responding: $(grep '^// NOT RESPONDING' results/$s/monkey.txt | sed 's/.*RESPONDING: //' | sort | uniq -c | tr '\n' ';')" | tee -a results/summary.txt
done
