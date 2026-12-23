#!/bin/bash
# Usage: frozen.sh <package> <folder of Android's stack traces>. Shows where the app was stuck, for the log, and which others were.
# Android takes the trace some time after it gave up waiting, so an app that has just got going again looks idle in it.
who() { grep -m1 '^Cmd line: ' "$1" 2>/dev/null; } # a trace lists every running app; the one that stopped responding comes first
seen=0
for t in "$2"/*; do w=$(who "$t"); [ -n "$w" ] && [ "$w" != "Cmd line: $1" ] && echo "Also not responding: ${w#Cmd line: }"; done
for t in "$2"/*; do
  [ "$(who "$t")" = "Cmd line: $1" ] || continue
  seen=1; echo "-- $t"; grep -m3 -E '^(Subject|CPU usage|Load):?' "$t"
  awk -v p="Cmd line: $1" '$0==p{x=1} x&&/^"/{y=($0 ~ /^"(main|RenderThread)"/)} x&&y' "$t"
done
[ $seen = 1 ] || echo "There is no trace to say why"
