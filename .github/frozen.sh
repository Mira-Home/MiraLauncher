#!/bin/bash
# Usage: frozen.sh <package> <folder of Android's stack traces>. Fails if the app itself was stuck.
# Android also says "not responding" when nothing is wrong with the app. Two cases are only a warning:
# - Its main thread is idle, waiting for its next message: Android held the events back.
# - It is waiting for the graphics system to take a frame, and another program stopped responding in the same run too:
#   the emulator, which draws without a graphics chip, stalled for everyone (seen on Android 11). Alone, it counts as a freeze.
who() { grep -m1 '^Cmd line: ' "$1" 2>/dev/null; } # a trace lists every running app; the one that stopped responding comes first
stuck=0; seen=0; others=0
for t in "$2"/*; do w=$(who "$t"); [ -n "$w" ] && [ "$w" != "Cmd line: $1" ] && { others=1; echo "Also not responding: ${w#Cmd line: }"; }; done
for t in "$2"/*; do
  [ "$(who "$t")" = "Cmd line: $1" ] || continue
  main=$(awk -v p="Cmd line: $1" '$0==p{x=1} x&&/^"main"/{y=1} y&&/^$/{exit} y' "$t")
  [ -n "$main" ] || continue
  seen=1; echo "-- $t"; echo "$main"
  at=$(echo "$main" | grep -m1 '^ *at ')
  if [ "$at" = "  at android.os.MessageQueue.nativePollOnce(Native method)" ]; then
    echo "::warning::Android called the app unresponsive while it was idle, waiting for events"
  elif [ "$at" = "  at android.graphics.HardwareRenderer.nSyncAndDrawFrame(Native method)" ] && [ $others = 1 ]; then
    echo "::warning::The emulator's graphics stalled: the app was waiting for them, and another program stopped responding too"
  else
    echo "::error::The app froze: see the trace above"; stuck=1
  fi
done
[ $seen = 1 ] || { echo "::error::The app stopped responding and there is no trace to say why"; stuck=1; }
exit $stuck
