"""Some device tests by themselves, twice. some.py "some <n>"."""
import subprocess, sys, time, os, re
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); T0 = time.time()
def adb(*a, t=900): return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
out = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); out.write(s + '\n'); out.flush()
say(adb('install', '-r', '-g', 'mira.apk'), adb('install', '-r', '-g', 'tests.apk')); adb('shell', 'settings put global hide_error_dialogs 1'); adb('shell', f'cmd package set-home-activity {N}/.ui.LauncherActivity'); adb('shell', 'input keyevent HOME'); time.sleep(8)
for i in range(2):
    adb('logcat', '-c'); r = adb('shell', f'am instrument -w -e class {N}.DressPhoneTest,{N}.WallpaperPhoneTest {N}.test/androidx.test.runner.AndroidJUnitRunner'); open(f'out/tests{i}.txt', 'w').write(r)
    say(f'== {i} at {time.time() - T0:.0f}s', 'PASS' if '\nOK (' in r else 'FAIL', re.findall(r'^\d+\) \S+', r, re.M), re.findall(r'(?:AssertionError|Exception)[^\n]*', r)[:4]); open(f'out/logcat{i}.txt', 'w').write(adb('logcat', '-d'))
adb('root'); time.sleep(4); adb('wait-for-device'); subprocess.run(f'adb exec-out tar -c -C /data/data/{N}/files pictures | tar -x -C out', shell=True)
