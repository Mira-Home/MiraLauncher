# Runs on the device: when an event has waited for more than two seconds, writes down what both sides know about it.
rm -f /data/local/tmp/stop; n=0
while [ ! -f /data/local/tmp/stop ]; do
  dumpsys input > /data/local/tmp/in.txt
  if grep -qE 'wait=[2-4][0-9][0-9][0-9]ms' /data/local/tmp/in.txt && [ $n -lt 4 ]; then
    n=$((n + 1)); echo "######## stuck, $(date)"; sed -n '/Input Dispatcher State/,$p' /data/local/tmp/in.txt | grep -vE 'touchableRegion|Monitors' | head -400
    echo "######## $1"; dumpsys activity $1 | grep -vE '^ *(androidx?|app|com)\.[A-Za-z.$]+\{' | head -500
    sleep 0.3; echo "######## a moment later"; dumpsys input | grep -B3 -A3 'wait=' | head -80
    logcat -d -t 400 | grep -E 'InputDisp|InputMethod|InputEvent|ViewRoot|wm_' | tail -120
  fi
  sleep 0.3
done
