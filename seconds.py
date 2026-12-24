from common import *
# Does the seconds hand move on a real screen, and what does it cost?
begin(); T = 30
def pid(): return sh(f'pidof {N}').split()[0]
def used(): f = sh(f'cat /proc/{pid()}/stat').rsplit(')', 1)[1].split(); return int(f[11]) + int(f[12])
for name, prefs_ in [('warm up', {}), ('off', {'icon_clock_seconds': False}), ('on', {'icon_clock_seconds': True}), ('off again', {'icon_clock_seconds': False}), ('on again', {'icon_clock_seconds': True})]:
    try:
        reset(prefs_); home(); time.sleep(8); p = [shot()]
        for _ in range(4): time.sleep(1.3); p.append(shot())
        moves = [round(differ(a, b), 5) for a, b in zip(p, p[1:])]; save(p[-1], 'clock ' + name)
        time.sleep(3); a = used(); time.sleep(T); b = used(); say(name, 'moves', moves, 'cpu ms per second', round((b - a) * 10 / T, 2))
    except Exception: say('FAILED', name, traceback.format_exc()[-800:])
reset({'icon_clock_seconds': True}); home(); SEE['page2'](); time.sleep(6); a = used(); time.sleep(T); say('no clock on this page but the dock', round((used() - a) * 10 / T, 2)); c = crashes(); say('done', c and 'CRASH ' + c)
