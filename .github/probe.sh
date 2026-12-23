#!/bin/bash
# Each case runs on its own, three times, as a crash ends the whole test program.
set -u
PKG=app.miralauncher; mkdir -p results
adb wait-for-device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk && adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb logcat -G 16M
for i in $(seq 20); do
  adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null; adb shell input keyevent HOME; sleep 3
  adb shell dumpsys window | grep mCurrentFocus | grep -q "$PKG/" && break
done
P=$PKG.ProbeTest
[ "$1" = forgetful ] && adb shell settings put global always_finish_activities 1
case $1 in
  suite) cases="$PKG.PicturesTest,$PKG.SupportTest $PKG.LauncherTest#everySettingsPageOpens,$PKG.SupportTest $PKG.PicturesTest,$PKG.SupportTest $PKG.LauncherTest#everySettingsPageOpens,$PKG.SupportTest $PKG.LauncherTest,$PKG.SupportTest";;
  forgetful) cases="$P#homeKeptSettings $P#fromHomeSettings $P#scenarioSettings $P#previewThereAndBack";;
  *) cases="$P#$1 $P#$1 $P#$1 $P#$1";;
esac
n=0
for t in $cases; do n=$((n+1))
  adb logcat -b all -c; f=results/$n
  timeout 400 adb shell am instrument -w -e class $t $PKG.test/androidx.test.runner.AndroidJUnitRunner > $f.txt 2>&1
  adb logcat -b all -d > $f.log
  echo "$t: $(grep -c 'PROBE *: round' $f.log) rounds $(grep -q '^OK (' $f.txt && echo fine || echo CRASHED: $(grep -m1 -A3 'FATAL EXCEPTION: main' $f.log | tail -1 | cut -c1-200))" | tee -a results/summary.txt
  gzip $f.log
done
