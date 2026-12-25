from common import *
# Is Mira always there after it was stopped, killed or updated? Whenever another launcher shows instead, the system's own log says why.
begin(); END = time.time() + 60 * 60; count = {}
def why(name, i):
    s = adb('logcat', '-d', '-v', 'time', '-b', 'main,system,events,crash', t=90).splitlines()
    s = [x for x in s if re.search(r'miralauncher|nexuslauncher|HOME|am_|wm_|ActivityManager|ActivityTaskManager|RoleC|PackageManager|died|FATAL', x) and not re.search(r'am_pss|am_cpu|broadcast', x)]
    open(f'out/{name}_{i}.txt', 'w').write('\n'.join(s[-400:]))
def swapped(i): reset({}); return sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE home'), 'SettingsActivity', 1.5
def forced(i): home(.5); sh(f'am force-stop {N}'); return '', 'ui.LauncherActivity', 6
def killed(i): home(.5); sh(f'kill -9 $(pidof {N})'); return '', 'ui.LauncherActivity', 6
def twice(i): home(.5); sh(f'kill -9 $(pidof {N}); sleep .4; kill -9 $(pidof {N})'); return '', 'ui.LauncherActivity', 6
def updated(i): home(.5); return adb('install', '-r', '-g', 'mira.apk', t=180), 'ui.LauncherActivity', 6
def updated_away(i): home(.5); sh('am start -n com.android.settings/.Settings'); time.sleep(2); o = adb('install', '-r', '-g', 'mira.apk', t=180); time.sleep(3); d.press('home'); return o, 'ui.LauncherActivity', 6
for rounds in range(6):
    for f, n in ((swapped, 20), (forced, 8), (killed, 8), (twice, 8), (updated, 4), (updated_away, 4)):
        for i in range(n):
            if time.time() > END: break
            try:
                sh('logcat -b all -c'); o, want, wait = f(i); end = time.time() + wait + 6; time.sleep(min(wait, 1.5))
                while time.time() < end and want not in focus(): time.sleep(.5)
                k = count.setdefault(f.__name__, [0, 0]); k[0] += 1
                if want not in focus():
                    k[1] += 1; t = focus(); why(f.__name__, f'{rounds}_{i}'); save(shot(), f'{f.__name__} {rounds} {i}'); home(1); say('MISSED', f.__name__, rounds, i, o.replace('\n', ' ')[:300], '| in front:', t, '| after Home:', focus())
            except Exception: say('FAILED', f.__name__, traceback.format_exc()[-500:])
    say('so far', count)
c = crashes(); say('done', count, c and 'CRASH ' + c)
