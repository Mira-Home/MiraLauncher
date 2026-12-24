#!/bin/bash
# Trackball movements: handed over in batches (as Android does it), at once, on another app, and none at all.
set -u
PKG=app.miralauncher; mkdir -p results; N=$1
adb wait-for-device; adb root > /dev/null; sleep 3; adb wait-for-device; adb logcat -G 16M
adb install -r -g app-debug.apk || exit 1
adb shell settings put global hide_error_dialogs 1; adb shell settings put global hidden_api_policy 1; adb push .github/watch.sh /data/local/tmp/watch.sh
adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null; adb shell input keyevent HOME; sleep 5
round() { # name package at-once trackball seed
  local d=results/$1-$5; mkdir -p $d
  adb shell settings put global mira_at_once $3; adb shell am force-stop $2; adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null
  adb shell 'rm -f /data/anr/*'; adb logcat -b all -c
  adb shell sh /data/local/tmp/watch.sh $2 > $d/stuck.txt 2>&1 & local W=$!
  timeout 280 adb shell monkey -p $2 -s $5 --throttle 40 --pct-syskeys 0 --pct-appswitch 5 --pct-trackball $4 --ignore-security-exceptions --ignore-timeouts --ignore-crashes 3000 > $d/monkey.txt 2>&1
  sleep 7; adb shell touch /data/local/tmp/stop; wait $W; adb pull /data/anr $d/ > /dev/null 2>&1; adb logcat -b all -d > $d/log.txt
  echo "$1 $5: crashes $(grep -c '^// CRASH' $d/monkey.txt), $(tail -1 $d/monkey.txt | cut -c1-40), lost: $(grep 'am_anr' $d/log.txt | sed -E 's/.*am_anr *: \[[0-9]+,[0-9]+,([^,]+),.*(source=0x[0-9a-f]+).*(action=[A-Z_]+).*/\1 \2 \3/' | cut -c1-90 | sort | uniq -c | tr '\n' ';')" | tee -a results/summary.txt
  gzip $d/log.txt
}
echo "build: $(adb shell getprop ro.build.fingerprint), patches $(adb shell getprop ro.build.version.security_patch)" | tee results/summary.txt
for i in 0 1 2 3 4 5 6 7 8 9 10 11; do round batches $PKG 0 50 $((N + 100 * i)); done
