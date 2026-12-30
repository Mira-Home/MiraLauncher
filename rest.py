"""Does Android find Mira's window after the way of looking has changed: A a page has just closed, B the same but waited for, C at rest, D the app is busy, E busy but waited for."""
import subprocess, sys, time, os, re
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); T0 = time.time()
def adb(*a, t=300): return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
out = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); out.write(s + '\n'); out.flush()
say(adb('install', '-r', '-g', 'mira.apk'), adb('install', '-r', '-g', 'tests.apk')); adb('shell', 'settings put global hide_error_dialogs 1'); adb('shell', 'settings put global hidden_api_policy_pre_p_apps 1; settings put global hidden_api_policy_p_apps 1; settings put global hidden_api_policy 1')
adb('shell', f'cmd package set-home-activity {N}/.ui.LauncherActivity'); adb('shell', 'input keyevent HOME'); time.sleep(8)
M = f'{N}.WallpaperPhoneTest#glassSeesAWallpaperThatMiraDoesNotKnow'; done = {k: [] for k in 'DF'}
for i in range(0 if 'class' in sys.argv[1] else 300):
    if time.time() - T0 > 660: break
    v = (sys.argv[1].split()[-1])[i % len(sys.argv[1].split()[-1])]; adb('shell', f'settings put global mira_probe {v}'); adb('logcat', '-c')
    r = adb('shell', f'am instrument -w -e class {M} {N}.test/androidx.test.runner.AndroidJUnitRunner'); l = adb('logcat', '-d'); x = [y for y in l.splitlines() if 'MiraProbe' in y]
    if not x: say('nothing said', r[:700]); open(f'out/logcat{i}.txt', 'w').write(l); continue
    done[v].append('good=true' in x[0]); say(f'== {i} at {time.time() - T0:.0f}s', *[y.split('MiraProbe')[-1] for y in x])
say('RESULT', {k: f'{sum(x)} of {len(x)} found' for k, x in done.items()})
adb('shell', 'settings put global mira_probe N'); r = adb('shell', f'am instrument -w -e class {N}.WallpaperPhoneTest {N}.test/androidx.test.runner.AndroidJUnitRunner', t=900); say('CLASS', r[-1500:])
