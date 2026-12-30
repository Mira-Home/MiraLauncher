"""Does the live wallpaper move in its test? alive.py "alive <new|old>"."""
import subprocess, sys, time, os, re
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); T0 = time.time()
def adb(*a, t=900): return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
out = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); out.write(s + '\n'); out.flush()
say(adb('install', '-r', '-g', 'mira.apk'), adb('install', '-r', '-g', 'tests.apk')); adb('shell', 'settings put global hide_error_dialogs 1'); adb('shell', f'cmd package set-home-activity {N}/.ui.LauncherActivity'); adb('shell', 'input keyevent HOME'); time.sleep(8)
W = f'{N}.WallpaperPhoneTest'; M = f'{W}#mirasOwnWallpaperMoves'
for i, what in enumerate([M, M, M, W, W, f'{N}.DressPhoneTest,{W}', M]):
    adb('logcat', '-c'); r = adb('shell', f'am instrument -w -e class {what} {N}.test/androidx.test.runner.AndroidJUnitRunner'); say(f'== {i} {what} at {time.time() - T0:.0f}s', 'PASS' if '\nOK (' in r else 'FAIL', re.findall(r'(?:AssertionError|Exception)[^\n]*', r)[:3])
    l = adb('logcat', '-d'); open(f'out/logcat{i}.txt', 'w').write(l); say('\n'.join(x[:230] for x in l.splitlines() if 'MiraProbe' in x)[:9000])
