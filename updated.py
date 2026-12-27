"""Is Mira on the screen again after an update? With the build before the fix and with the one after it, and without the tools the others need."""
import subprocess, re, time, os, sys
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); log = open('out/log.txt', 'w'); T0 = time.time(); ROUNDS = 20; HOME = N + '.ui.LauncherActivity' # not only LauncherActivity, as Pixel's is called NexusLauncherActivity
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a, t=180):
    try: r = subprocess.run(['adb', *a], capture_output=True, timeout=t); return (r.stdout + r.stderr).decode(errors='replace')
    except subprocess.TimeoutExpired: say('TOO SLOW', a); return ''
def sh(c): return adb('shell', c)
def focus(): return next((m for m in re.findall(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window'))), '')
def wait(what, t):
    end = time.time() + t; f = ''
    while time.time() < end:
        f = focus()
        if what in f: return f
        time.sleep(.25)
    return ''
def home(): sh('input keyevent HOME'); return wait(HOME, 12)
def ready(apk):
    o = adb('install', '-r', '-d', '-g', apk).strip()
    if 'INCOMPATIBLE' in o or 'signatures' in o: adb('uninstall', N); o = adb('install', '-g', apk).strip() # signed with another key
    say(apk, o[-60:], sh(f'dumpsys package {N} | grep versionName').strip()); adb('logcat', '-G', '16M'); sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity'); time.sleep(2)
    for _ in range(4): home(); time.sleep(1.5) # the first start shows the setup
    say('in front', focus())
def update(apk, name, front, want, shows):
    ok = miss = 0; slow = []
    for i in range(ROUNDS if want == HOME and name != 'settings' else 8):
        front(); time.sleep(1); f = focus()
        if shows not in f: say('  not ready:', f); continue
        adb('logcat', '-b', 'all', '-c'); o = adb('install', '-r', '-d', '-g', apk); t = time.time()
        time.sleep(1.5 if want != HOME else 0); there = wait(want, 9); t2 = time.time()
        if there and want == HOME: # and does it stay?
            time.sleep(1); there = want in focus() or wait(want, 6)
        if there and want != HOME: time.sleep(3); there = want in focus()
        if there: ok += 1; slow.append(round(t2 - t, 1))
        else:
            miss += 1; say('  MISSED', name, i, 'Success' in o or o[-200:], '| in front:', focus()); say(sh('dumpsys activity activities | grep -E "Stack #|Hist|mResumed|mFocused|TaskRecord|Task id" | cut -c1-180 | head -30')); say(sh('dumpsys package preferred-xml | head -20')); say('  a moment later', (time.sleep(8), focus())[1], '| after Home', home())
        if miss < 4 and not there or there and ok < 3: open(f'out/{os.path.basename(apk)[:-4]}_{name}_{i}{"" if there else "_missed"}.txt', 'w').write('\n'.join(x for x in [y for y in adb('logcat', '-d', '-v', 'time', '-b', 'main,system,events,crash').splitlines() if 'avc:' not in y][:9000] if re.search(r'miralauncher|I/Mira|HOME|am_|wm_|ActivityManager|ActivityTaskManager|Background|FATAL', x) and 'REPLACED, but' not in x)[-120000:])
    say(apk, name, 'there', ok, 'missed', miss, 'seconds', slow)
def settings(): home(); sh(f'am start -n {N}/.settings.SettingsActivity'); time.sleep(1.5)
def other(): home(); sh('am start -a android.settings.SETTINGS'); time.sleep(2)
say('Android', sh('getprop ro.build.version.release').strip())
def able(on): sh(f'settings put secure enabled_accessibility_services {N + "/" + N + ".service.ActionService" if on else chr(34) * 2}; settings put secure accessibility_enabled {int(on)}'); time.sleep(2)
for apk in ('before.apk', 'mira.apk', 'mira.apk'):
    if not os.path.exists(apk): continue
    ready(apk)
    update(apk, 'home', home, HOME, HOME)
    update(apk, 'settings', settings, HOME, 'miralauncher')
    update(apk, 'other', other, 'com.android.settings', 'com.android.settings')
    able(True); update(apk, 'able', home, HOME, HOME); say(re.findall(r'Bound services:.*|Enabled services:.*', sh('dumpsys accessibility'))[:3]); able(False)
c = adb('logcat', '-d', '-b', 'crash'); say('done in', int(time.time() - T0), 's', 'CRASH ' + c[:2000] if N in c else '')
