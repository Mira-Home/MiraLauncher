"""Does the live wallpaper move in its test, and if not, who waits for whom? alive.py "alive <name>"."""
import subprocess, sys, time, os, re, threading
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); T0 = time.time()
def adb(*a, t=300): return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
out = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); out.write(s + '\n'); out.flush()
say(adb('install', '-r', '-g', 'mira.apk'), adb('install', '-r', '-g', 'tests.apk')); adb('shell', 'settings put global hide_error_dialogs 1'); adb('shell', f'cmd package set-home-activity {N}/.ui.LauncherActivity'); adb('shell', 'input keyevent HOME'); time.sleep(8); adb('root'); time.sleep(4); adb('wait-for-device')
M = f'{N}.WallpaperPhoneTest#mirasOwnWallpaperMoves'; done = {'A': [], 'B': []}
def look(i, stop):
    while not stop.is_set():
        if 'MiraProbe: STUCK' in adb('logcat', '-d', '-s', 'MiraProbe'):
            pid = adb('shell', f'pidof {N}').split(); say('stuck, pid', pid)
            for p in pid: open(f'out/stack{i}.txt', 'a').write(adb('shell', f'debuggerd -b {p}'))
            for k in (1, 2): open(f'out/flinger{i}-{k}.txt', 'w').write(adb('shell', 'dumpsys SurfaceFlinger')); time.sleep(1.5)
            open(f'out/window{i}.txt', 'w').write(adb('shell', 'dumpsys window; dumpsys wallpaper')); return
        time.sleep(1)
for i in range(16):
    if time.time() - T0 > 900: break
    v = 'AB'[i % 2]; adb('shell', f'settings put global mira_probe {v}'); adb('logcat', '-c'); stop = threading.Event(); th = threading.Thread(target=look, args=(i, stop)); th.start()
    r = adb('shell', f'am instrument -w -e class {M} {N}.test/androidx.test.runner.AndroidJUnitRunner'); stop.set(); th.join(); ok = '\nOK (' in r; done[v].append(ok); say(f'== {i} {v} at {time.time() - T0:.0f}s', 'PASS' if ok else 'FAIL', re.findall(r'(?:AssertionError|Exception)[^\n]*', r)[:1])
    l = adb('logcat', '-d'); open(f'out/logcat{i}.txt', 'w').write(l); say('\n'.join(x[6:200] for x in l.splitlines() if 'MiraProbe' in x)[:5000])
say('RESULT', {k: f'{sum(x)} of {len(x)}' for k, x in done.items()})
