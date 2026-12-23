#!/bin/bash
# Is a press of Home lost right after Android has started, and does that need Mira? $1 is "without" or "with".
set -u; mkdir -p out; M=app.miralauncher; L=com.android.launcher3
[ "$1" = with ] && adb install -r -g apk/*.apk
end=$((SECONDS + 1500)); n=0; lost=0
focus(){ adb shell dumpsys window | grep mCurrentFocus; }
came(){ for i in $(seq 12); do focus | grep -q "$1/" && return 0; sleep 1; done; return 1; }
while [ $SECONDS -lt $end ]; do
  n=$((n+1)); want=$L
  [ "$1" = with ] && adb shell cmd package set-home-activity $L/.uioverrides.QuickstepLauncher > /dev/null
  adb reboot; adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep .5; done
  if [ "$1" = with ]; then want=$M; adb shell cmd package set-home-activity $M/.ui.LauncherActivity > /dev/null
  else adb shell am start -W -a android.settings.SETTINGS > /dev/null; focus | grep -q settings || { echo "$n: settings did not open, not counted"; continue; }; fi
  t=$(adb shell date +%H:%M:%S.%3N); adb shell input keyevent HOME
  if came $want; then echo "$n: came, pressed at $t"
  else
    lost=$((lost+1)); echo "$n: LOST, pressed at $t: $(focus)"; adb logcat -b all -d > out/lost-$1-$n.txt
    echo "   asked to open a home app: $(grep -c 'START u0.*category.HOME' out/lost-$1-$n.txt)"
    adb shell input keyevent HOME; came $want && echo "   a second press worked" || echo "   nor did a second press"
  fi
done | tee out/log.txt
