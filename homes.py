"""Does a folder keep its badge once the notifications are gone, however they went? homes.py "homes <earlier|mira>"."""
import sys, shutil, common
from common import *
API = int(sh('getprop ro.build.version.sdk') or 0); S = json.load(open('strings.json')); OUT = []; T1 = time.time() + 70 * 60
MSG = 'com.google.android.apps.messaging'
def layout():
    names = LAYOUT(); z = zipfile.ZipFile('walk.mirabackup'); b = json.loads(z.read('mira.json')); z.close()
    f = next(i for i in b['items'] if i['title'] == 'Things'); m = next(i for i in b['items'] if i['target'] and MSG in i['target'])
    # Only folders have it: one on the home screen, one in the drawer.
    b['items'] = [i for i in b['items'] if not (i['target'] and MSG in i['target'])] + [dict(m, id=900, container=f['id'], rank=0, x=0, y=0, screen=0)]
    key = m['target'].removeprefix('app:'); t = next(g for g in b['groups'] if g['title'] == 'Tools'); t['apps'] = [key] + [a for a in t['apps'] if a != key]; t['hideFromAll'] = True
    b['settings'].update(badge_style='COUNT', badge_auto_color=False, drawer_style='HORIZONTAL')
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(b))
    return names
LAYOUT = common.layout; common.layout = layout
def homes(): return re.findall(r'\* Hist\s+#\d+: ActivityRecord\{(\S+) [^}]*?ui\.LauncherActivity', sh('dumpsys activity activities'))
def left(): return len(re.findall(r'NotificationRecord\([^)]*pkg=' + re.escape(MSG), sh('dumpsys notification --noredact')))
N_ = [0]
def post():
    was = left(); N_[0] += 1; adb('emu', 'sms', 'send', '5551234', f'Message {N_[0]}')
    for _ in range(20):
        time.sleep(.7)
        if left() > 0: break
    time.sleep(1.5)
def red(p, n):
    """How much red there is at the upper right of an icon, where its badge goes."""
    if n is None: return -1
    x0, y0, x1, y1 = box(n); q = p.crop((max(x0, 0), max(y0 - 8, 0), min(x1 + 8, p.width), min(y0 + (y1 - y0) * 2 // 3, p.height)))
    return sum(c for c, (r, g, b) in (q.getcolors(1 << 24) or []) if r > 200 and g < 70 and b < 60)
def at(name, t):
    n = find(t); p = shot(); save(p, name); return red(p, n)
def drawer():
    home(.5); up(); time.sleep(.5)
    for _ in range(4):
        if find('Tools') is not None: return True
        d.swipe(int(W * .85), int(H * .5), int(W * .2), int(H * .5), .1); time.sleep(.9)
    return False
def look(name):
    home(1); r = [at(name + ' home', 'Things')]; drawer(); r.append(at(name + ' drawer', 'Tools')); n = find('Tools')
    if n is not None: tap(n); time.sleep(1.2); r.append(at(name + ' inside', 'Messages'))
    home(.3); d.press('home'); return r
def swept():
    sh('cmd statusbar expand-notifications'); time.sleep(1.5)
    for _ in range(3):
        n = find('clear all.*|clear', pkg=None)
        if n is not None: tap(n); break
        d.swipe(W // 2, int(H * .7), W // 2, int(H * .35), .2); time.sleep(.6)
    time.sleep(1.5); sh('cmd statusbar collapse'); time.sleep(1)
def gone(): sh(f'am force-stop {MSG}')
def settings(p='home'): sh(f'am start -W -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE {p}'); time.sleep(1.2)
def press(t, wait=1.5, down=0):
    for _ in range(down + 1):
        n = find(t)
        if n is not None: tap(n); time.sleep(wait); return True
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .42), .3); time.sleep(.5)
    say('not found', t, texts(tree())[:25]); return False
def other(): sh('am start -W -a android.settings.SETTINGS'); time.sleep(1.2)
def at_home(): home(1); swept()
def in_drawer(): drawer(); swept()
def in_folder():
    drawer(); n = find('Tools'); tap(n) if n is not None else None; time.sleep(1); swept(); d.press('back'); time.sleep(.8)
def elsewhere(): other(); gone(); time.sleep(1)
def asleep(): home(1); sh('svc power stayon false; input keyevent SLEEP'); time.sleep(6); gone(); time.sleep(4); sh('input keyevent WAKEUP; wm dismiss-keyguard; svc power stayon true'); time.sleep(2)
def deep(): home(1); sh('svc power stayon false; input keyevent SLEEP; dumpsys battery unplug; dumpsys deviceidle force-idle deep'); time.sleep(6); gone(); time.sleep(20); sh('dumpsys deviceidle unforce; dumpsys battery reset; input keyevent WAKEUP; wm dismiss-keyguard; svc power stayon true'); time.sleep(2)
def frozen(): other(); time.sleep(1); say('freeze', sh(f'am freeze --sticky {N}').strip()); time.sleep(1); gone(); time.sleep(5); say('unfreeze', sh(f'am unfreeze --sticky {N}').strip()); time.sleep(1)
def night():
    home(1); sh('cmd uimode night yes'); time.sleep(3); swept(); time.sleep(1); sh('cmd uimode night no'); time.sleep(3)
def night_away(): other(); sh('cmd uimode night yes'); time.sleep(2); gone(); time.sleep(1); sh('cmd uimode night no'); time.sleep(2)
def dawn(): drawer(); sh('cmd uimode night yes'); time.sleep(4); d.press('home'); time.sleep(1); drawer(); swept(); sh('cmd uimode night no'); time.sleep(3)
def update(): home(1); say(adb('install', '-r', '-g', 'mira.apk', t=180).strip()); time.sleep(6); swept()
def preview(): settings(); press(re.escape(S['full_preview']), 3); swept(); press(re.escape(S['back_to_settings']), 1.5)
def tried(): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 3'); time.sleep(1.5); press(re.escape(S['theme_try']), 3, 6); swept(); press(re.escape(S['back_to_settings']), 1.5)
def ended(): other(); sh(f'kill -9 $(pidof {N})'); time.sleep(3); gone(); time.sleep(1)
def app_new(): other(); adb('install', '-r', 'packs/com.mookie.circo_23.apk', t=120); gone(); time.sleep(2)
def turned(): drawer(); d.set_orientation('l'); time.sleep(2.5); gone(); time.sleep(1); d.set_orientation('n'); time.sleep(2); d.freeze_rotation(False)
def listener(): home(1); sh(f'cmd notification disallow_listener {N}/.service.BadgeService'); time.sleep(2); gone(); time.sleep(1); sh(f'cmd notification allow_listener {N}/.service.BadgeService'); time.sleep(2)
def many():
    for _ in range(4): post()
    drawer(); gone(); time.sleep(1)
def check(name, act):
    gone(); time.sleep(1); none = look(name + ' 0'); post(); n1 = left(); one = look(name + ' 1')
    try: act()
    except Exception as e: say(name, 'went wrong', repr(e))
    if left(): gone(); time.sleep(1); say(name, 'some were left')
    n2 = left(); end = look(name + ' 2'); where = ['home folder', 'drawer folder', 'inside']
    bad = [w for w, a, b, c in zip(where, none, one, end) if c > a + 25]; seen = [w for w, a, b in zip(where, none, one) if b > a + 25]
    r = ('STUCK ' + ', '.join(bad)) if bad and n2 == 0 else 'fine' if len(seen) == 3 else f'SEEN ONLY {seen}'
    say(f'{name}: {r}; before {none}, there {one} ({n1}), after {end} ({n2}); {len(homes())} home'); OUT.append(f'{name}: {r}'); crashes()
if sys.argv[1].split()[1] == 'earlier': shutil.copy('earlier.apk', 'mira.apk'); sh(f'pm uninstall {N}'); common.install()
begin(); home(3); say('homes', homes())
for f in (at_home, in_drawer, in_folder, elsewhere, asleep, deep, frozen, night, night_away, dawn, turned, app_new, listener, many, preview, tried, ended, update, at_home, in_drawer):
    if time.time() > T1: say('no time left'); break
    check(f.__name__, f)
say('RESULT', sys.argv[1], API, ' | '.join(OUT))
