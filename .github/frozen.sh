#!/bin/bash
# Usage: frozen.sh <package> <folder of Android's stack traces>. Fails if the app itself was stuck.
# Android also says "not responding" when it holds events back from a window that another one covers. The app's main
# thread is then idle, waiting for its next message (seen on Android 11 with thousands of random taps). That is a warning.
stuck=0; seen=0
for t in "$2"/*; do
  # A trace lists every running app; the one that stopped responding comes first.
  [ "$(grep -m1 '^Cmd line: ' "$t" 2>/dev/null)" = "Cmd line: $1" ] || continue
  main=$(awk -v p="Cmd line: $1" '$0==p{x=1} x&&/^"main"/{y=1} y&&/^$/{exit} y' "$t" 2>/dev/null)
  [ -n "$main" ] || continue
  seen=1; echo "-- $t"; echo "$main"
  if [ "$(echo "$main" | grep -m1 '^ *at ')" = "  at android.os.MessageQueue.nativePollOnce(Native method)" ]; then
    echo "::warning::Android called the app unresponsive while it was idle, waiting for events"
  else
    echo "::error::The app froze: see the trace above"; stuck=1
  fi
done
[ $seen = 1 ] || { echo "::error::The app stopped responding and there is no trace to say why"; stuck=1; }
exit $stuck
