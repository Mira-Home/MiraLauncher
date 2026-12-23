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
# "Started" is only half the truth: Android goes on setting itself up for a while, and presses of the home button get lost meanwhile.
for i in $(seq 20); do
  adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null; adb shell input keyevent HOME; sleep 3
  adb shell dumpsys window | grep mCurrentFocus | grep -q "$PKG/" && break
  echo "The home screen is not there yet ($i)"
done
adb logcat -c || true
failed=0

echo "== Tests"
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee results/tests.txt
grep -q '^OK (' results/tests.txt || { echo "::error::Device tests failed"; failed=1; }
# The app is not debuggable, so only root may read its files.
adb root > /dev/null || true; sleep 3; adb wait-for-device
adb exec-out tar -c -C /data/data/$PKG/files pictures | tar -x -C results || true
adb exec-out screencap -p > results/after-tests.png || true

echo "== Random taps and swipes"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null
# The same seed every time, so that a failure can be repeated. A slow emulator's own programs may stall: carry on. System keys are left out: they lead out of the app.
# No random keys: phones lack most of them, and the screenshot key crashes apps inside Android's own long-screenshot code
# (ScrollCaptureConnection, seen on Android 13 and 15) if the screen changes meanwhile.
adb shell monkey -p $PKG -s 42 --throttle 40 --pct-syskeys 0 --pct-anyevent 0 --pct-appswitch 5 --ignore-security-exceptions --ignore-timeouts 4000 > results/monkey.txt 2>&1 || true
if grep -E '^// CRASH' results/monkey.txt | grep "$PKG "; then echo "::error::Random input crashed the app"; failed=1; fi
if grep -E '^// NOT RESPONDING' results/monkey.txt | grep $PKG; then
  adb root > /dev/null; sleep 3; adb wait-for-device; adb pull /data/anr results/ > /dev/null || true
  bash "$(dirname "$0")/frozen.sh" $PKG results/anr || failed=1
fi
tail -3 results/monkey.txt

adb logcat -d > results/log.txt || true
# The comma matters: the test helper is a program of its own, $PKG.test, and Android 13 can crash it by itself.
if grep -A30 'FATAL EXCEPTION' results/log.txt | grep -q "Process: $PKG,"; then
  echo "::error::Mira crashed"; grep -A30 'FATAL EXCEPTION' results/log.txt | head -60; failed=1
fi
exit $failed
