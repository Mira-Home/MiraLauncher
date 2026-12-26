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
# Whether Mira crashed since these tests last restarted Android, if they did. $1 is where to keep the log.
crashed() {
  adb logcat -d > "$1" || true
  from=$(grep -n "$RESTART" "$1" | tail -1 | cut -d: -f1)
  if tail -n "+$((${from:-0} + 1))" "$1" | grep -A30 'FATAL EXCEPTION' | grep -q "Process: $PKG"; then
    echo "::error::Mira crashed"; tail -n "+$((${from:-0} + 1))" "$1" | grep -A30 'FATAL EXCEPTION' | head -60; failed=1
  fi
}
RESTART="These tests have stopped Android"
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

if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 26 ]; then
  # This emulator has buttons below its screen and no navigation bar. There, System UI of Android 8.0 crashes as soon as an app asks for a
  # permission, and again whenever it starts anew, so that nobody can answer. It does so for other apps too. With the bar, all is well.
  # That takes a restart of Android, in which every app that runs sees the system go and says so in the log. So what is there is looked at before.
  crashed results/log-tests.txt
  adb root; sleep 3; adb wait-for-device; adb shell setprop qemu.hw.mainkeys 0; adb shell setprop sys.boot_completed 0; adb shell stop; sleep 2; adb shell "log -t MiraTests '$RESTART'"; adb shell start
  for i in $(seq 90); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 1; done
  adb unroot; sleep 3; adb wait-for-device; sleep 10; adb shell input keyevent HOME
fi
echo "== Breezy Weather"
# The newest one there is, as how it shares the weather can change. It is installed after Mira, whose permission for it has to work even so.
version=$(curl -fsS --retry 3 -m 30 https://f-droid.org/api/v1/packages/org.breezyweather | grep -o '"suggestedVersionCode":[0-9]*' | grep -o '[0-9]*$')
if [ -n "$version" ] && curl -fsSL --retry 3 -m 120 -o results/breezy.apk "https://f-droid.org/repo/org.breezyweather_$version.apk" && adb install -r -g results/breezy.apk; then
  echo "Breezy Weather $version"
  adb shell settings put secure location_mode 3
  ( for i in $(seq 40); do adb emu geo fix 13.405 52.52 > /dev/null 2>&1; sleep 3; done ) & place=$!
  adb shell am instrument -w -e class $PKG.RealBreezyTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee results/breezy.txt
  kill $place 2> /dev/null
  grep -q '^OK (' results/breezy.txt || { echo "::error::Mira cannot read the weather from Breezy Weather $version"; failed=1; adb exec-out screencap -p > results/breezy.png; }
  adb logcat -d | grep -q "Breezy Weather had no weather to read" && echo "::notice::Breezy Weather $version had no weather to share here"
  adb uninstall org.breezyweather
else echo "::warning::Breezy Weather could not be fetched, so the weather from it is not tested"; fi
rm -f results/breezy.apk

echo "== Random taps and swipes"
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null
# The same seed every time, so that a failure can be repeated. If something stops responding it carries on, to find the rest too; Mira may not be what does. System keys are left out: they lead out of the app.
# It carries on after a crash as well: the keyboard of the Android 8.0 emulator crashes in every app whose user touches its key for symbols, where one
# of its own layouts has a key without anything on it, and that used to be the end after 913 of them. Those of Mira are looked for below.
# These take about a minute, or a few more if something stops responding for a while. If Mira never comes back, neither does this command.
# Only on Android 11, trackball movements are left out. Its first versions, which all of its emulators have, forget those that arrive just before a
# window gains or loses focus (NativeInputEventReceiver::consumeEvents returns after a focus event), then call the app frozen. Google fixed it
# in a later update of Android 11, and no app can ask for the movements itself. Android's own notification shade freezes in the same way.
trackball=; [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 30 ] && trackball="--pct-trackball 0"
timeout 480 adb shell monkey -p $PKG -s 42 --throttle 40 --pct-syskeys 0 --pct-appswitch 5 $trackball --ignore-security-exceptions --ignore-crashes --ignore-timeouts 4000 > results/monkey.txt 2>&1
if [ $? = 124 ]; then echo "::error::The random input never came to an end"; failed=1; adb shell pkill -f monkey; fi
if grep -E '^// CRASH' results/monkey.txt | grep "$PKG "; then echo "::error::Random input crashed the app"; failed=1; fi
if grep -E '^// NOT RESPONDING' results/monkey.txt | grep "$PKG "; then
  echo "::error::Mira stopped responding"; failed=1
  adb root > /dev/null; sleep 3; adb wait-for-device; adb pull /data/anr results/ > /dev/null || true
  bash "$(dirname "$0")/frozen.sh" $PKG results/anr
fi
tail -3 results/monkey.txt

crashed results/log.txt
exit $failed
