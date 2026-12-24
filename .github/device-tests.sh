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
# One press of the home button must do. It may take a while, as Android is still busy starting.
# In its first moments Android itself can ignore the button: it did so in 102 of 104 starts without Mira installed. Then it asks no home
# app to open, and only then may the button be pressed again. If Android did ask, it is up to Mira.
adb shell cmd package set-home-activity $PKG/.ui.LauncherActivity > /dev/null
came=
for press in 1 2 3; do
  adb shell input keyevent HOME
  for i in $(seq 60); do
    adb shell dumpsys window | grep mCurrentFocus | grep -q "$PKG/" && { came=1; break 2; }
    [ $i = 15 ] && ! adb logcat -b all -d | grep -q "START u0.*category.HOME.*$PKG/" && { echo "::notice::Android ignored press $press of the home button"; continue 2; }
    sleep 1
  done
  break
done
if [ -z "$came" ]; then
  echo "::error::Pressing home did not bring up the home screen"; failed=1
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'; adb logcat -b all -d > results/home-log.txt
fi
adb logcat -c || true

echo "== Tests"
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee results/tests.txt
grep -q '^OK (' results/tests.txt || { echo "::error::Device tests failed"; failed=1; }
# The app is not debuggable, so only root may read its files.
adb root > /dev/null || true; sleep 3; adb wait-for-device
adb exec-out tar -c -C /data/data/$PKG/files pictures | tar -x -C results || true
adb exec-out screencap -p > results/after-tests.png || true

echo "== Random taps and swipes"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null
# The same seed every time, so that a failure can be repeated. If something stops responding it carries on, to find the rest too; Mira may not be what does. System keys are left out: they lead out of the app.
# These take about a minute, or a few more if something stops responding for a while. If Mira never comes back, neither does this command.
# Only on Android 11, trackball movements are left out. Its first versions, which all of its emulators have, forget those that arrive just before a
# window gains or loses focus (NativeInputEventReceiver::consumeEvents returns after a focus event), then call the app frozen. Google fixed it
# in a later update of Android 11, and no app can ask for the movements itself. Android's own notification shade freezes in the same way.
trackball=; [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 30 ] && trackball="--pct-trackball 0"
timeout 480 adb shell monkey -p $PKG -s 42 --throttle 40 --pct-syskeys 0 --pct-appswitch 5 $trackball --ignore-security-exceptions --ignore-timeouts 4000 > results/monkey.txt 2>&1
if [ $? = 124 ]; then echo "::error::The random input never came to an end"; failed=1; adb shell pkill -f monkey; fi
if grep -E '^// CRASH' results/monkey.txt | grep "$PKG "; then echo "::error::Random input crashed the app"; failed=1; fi
if grep -E '^// NOT RESPONDING' results/monkey.txt | grep "$PKG "; then
  echo "::error::Mira stopped responding"; failed=1
  adb root > /dev/null; sleep 3; adb wait-for-device; adb pull /data/anr results/ > /dev/null || true
  bash "$(dirname "$0")/frozen.sh" $PKG results/anr
fi
tail -3 results/monkey.txt

adb logcat -d > results/log.txt || true
if grep -A30 'FATAL EXCEPTION' results/log.txt | grep -q "Process: $PKG"; then
  echo "::error::Mira crashed"; grep -A30 'FATAL EXCEPTION' results/log.txt | head -60; failed=1
fi
exit $failed
