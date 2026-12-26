#!/bin/bash
# Runs the device tests on the emulator or phone that adb sees. It replaces Mira's layout there: do not use your own phone.
# Usage: device-tests.sh, with the app in apk/ and the tests in apk-tests/. Results go to results/.
set -u
mkdir -p results
PKG=app.miralauncher
adb wait-for-device
adb shell getprop ro.build.version.release
adb shell settings put global hide_error_dialogs 1
adb install -r -g apk/*.apk && adb install -r -g apk-tests/*.apk || exit 1
failed=0
adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null; adb shell input keyevent HOME; sleep 5
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 26 ]; then
  echo "== another app asks, without a navigation bar"
  curl -fsSL --retry 3 -m 120 -o results/b.apk https://f-droid.org/repo/org.breezyweather_60203.apk && adb install -r results/b.apk
  adb shell getprop qemu.hw.mainkeys; adb logcat -c
  adb shell am instrument -w -e class $PKG.OtherAppAsks $PKG.test/androidx.test.runner.AndroidJUnitRunner
  adb logcat -d | grep -E "MiraTest|FATAL|Process: |onKeyguardOccludedChanged"; adb logcat -d > results/other.txt; adb exec-out screencap -p > results/other.png
  adb uninstall org.breezyweather; rm results/b.apk
  echo "== with a navigation bar"
  adb root; sleep 3; adb wait-for-device; adb shell setprop qemu.hw.mainkeys 0; adb shell setprop sys.boot_completed 0; adb shell stop; sleep 2; adb shell start
  for i in $(seq 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 1; done; echo "started after $i s"; sleep 10
  adb exec-out screencap -p > results/bar.png; adb logcat -c; adb shell input keyevent HOME; sleep 3
fi
for round in 1 2 3 4 5 6 7 8; do echo "== round $round"
version=$(curl -fsS --retry 3 -m 30 https://f-droid.org/api/v1/packages/org.breezyweather | grep -o '"suggestedVersionCode":[0-9]*' | grep -o '[0-9]*$')
if [ -n "$version" ] && curl -fsSL --retry 3 -m 120 -o results/breezy.apk "https://f-droid.org/repo/org.breezyweather_$version.apk" && adb install -r -g results/breezy.apk; then
  echo "Breezy Weather $version"
  adb shell settings put secure location_mode 3
  ( for i in $(seq 40); do adb emu geo fix 13.405 52.52 > /dev/null 2>&1; sleep 3; done ) & place=$!
  adb shell am instrument -w -e class $PKG.RealBreezyTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee results/breezy.txt
  kill $place 2> /dev/null
  grep -q '^OK (' results/breezy.txt || { echo "::error::Mira cannot read the weather from Breezy Weather $version"; failed=1; adb exec-out screencap -p > results/breezy.png; }
  adb logcat -d | grep -q "has not found out where it is" && echo "::notice::Breezy Weather $version had no weather to share here"
  adb uninstall org.breezyweather
else echo "::warning::Breezy Weather could not be fetched, so the weather from it is not tested"; fi

done
adb logcat -d > results/log.txt
exit $failed
