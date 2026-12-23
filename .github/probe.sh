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
for t in scenarioSettings scenarioGroups fromHomeSettings fromHomeGroups previewThereAndBack; do for n in 1 2 3; do
  adb logcat -b all -c; f=results/$t-$n
  timeout 200 adb shell am instrument -w -e class $PKG.ProbeTest#$t $PKG.test/androidx.test.runner.AndroidJUnitRunner > $f.txt 2>&1
  adb logcat -b all -d > $f.log
  echo "$t $n: $(grep -c 'PROBE *: round' $f.log) rounds, $(grep -o 'ended after.*' $f.log | tail -1) $(grep -q '^OK (' $f.txt && echo fine || echo CRASHED: $(grep -m1 -A3 'FATAL EXCEPTION: main' $f.log | tail -1 | cut -c1-200))" | tee -a results/summary.txt
  gzip $f.log
done; done
