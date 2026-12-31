"""Rows under a fast finger, in the build before and in the new one, and themes whose wallpaper moves in the new one. fast.py "fast"."""
import subprocess, time, os, re
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); T0 = time.time()
def adb(*a, t=600): return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
out = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); out.write(s + '\n'); out.flush()
def run(name, apk, test):
    say(adb('install', '-r', '-d', '-g', apk).strip()); adb('shell', f'cmd package set-home-activity {N}/.ui.LauncherActivity'); adb('shell', 'input keyevent HOME'); time.sleep(8); adb('logcat', '-c')
    r = adb('shell', f'am instrument -w -e class {N}.{test} {N}.test/androidx.test.runner.AndroidJUnitRunner'); open(f'out/{name}.txt', 'w').write(r); open(f'out/{name}-logcat.txt', 'w').write(adb('logcat', '-d'))
    say(f'== {name} at {time.time() - T0:.0f}s', 'PASS' if '\nOK (' in r else 'FAIL', re.findall(r'(?:AssertionError|Exception|Error)[^\n]*', r)[:2])
say(adb('install', '-r', '-g', 'mira.apk'), adb('install', '-r', '-g', 'tests.apk')); adb('shell', 'settings put global hide_error_dialogs 1')
run('fast-before', 'earlier.apk', 'LauncherTest#aFastFingerTakesTheRowAlong')
for i in (1, 2): run(f'fast-now-{i}', 'mira.apk', 'LauncherTest#aFastFingerTakesTheRowAlong')
for i in (1, 2): run(f'theme-{i}', 'mira.apk', 'WallpaperPhoneTest#aThemeBringsItsWallpaperMoving')
adb('root'); time.sleep(4); adb('wait-for-device'); open('out/p.tar', 'wb').write(subprocess.run(['adb', 'exec-out', f'tar -c -C /data/data/{N}/files pictures'], capture_output=True).stdout); subprocess.run('tar -xf out/p.tar -C out; rm out/p.tar', shell=True)
