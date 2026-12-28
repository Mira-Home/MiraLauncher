"""Can there be two home screens, and does the one that is seen then hear of notifications? homes.py "homes <earlier|mira>"."""
import sys, shutil, common
from common import *
API = int(sh('getprop ro.build.version.sdk') or 0); S = json.load(open('strings.json')); OUT = []
SHELL = 'com.android.shell'
def layout():
    names = LAYOUT(); z = zipfile.ZipFile('walk.mirabackup'); b = json.loads(z.read('mira.json')); z.close()
    f = next(i for i in b['items'] if i['title'] == 'Things')
    b['items'].append(dict(f, id=900, type='ITEM', container=f['id'], rank=0, x=0, y=0, title='Shell', customTitle=True, target=f'app:{SHELL}/{SHELL}.X#-1'))
    b['settings'].update(badge_style='COUNT', badge_auto_color=False)
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(b))
    return names
LAYOUT = common.layout; common.layout = layout
def homes():
    """Every home screen that Android knows of, with the kind of task it is in."""
    s = sh('dumpsys activity activities'); found = {}
    for m in re.finditer(r'\* Hist\s+#\d+: ActivityRecord\{(\S+) [^}]*?/(?:app\.miralauncher)?\.ui\.LauncherActivity[^}]*\}(.*?)(?=\* Hist|\Z)', s, re.S):
        g = lambda q: (re.search(q, m[2]) or [None, '?'])[1]
        found[m[1]] = f"{g(r'mActivityType=(\w+)')} {g(r'(?:mState|state)=(\w+)')} {'process' if 'app=ProcessRecord' in m[2] else 'no process'}"
    return found
def post(n): return sh(f'cmd notification post -t T{n} t{n} text{n}')
def cancel():
    # The user swipes them away.
    sh('cmd statusbar expand-notifications'); time.sleep(1.5); n = find('clear all.*|clear', pkg=None)
    if n is not None: tap(n)
    time.sleep(1.5); sh('cmd statusbar collapse'); time.sleep(1.5)
def left(): return len(re.findall(r'NotificationRecord\([^)]*pkg=com\.android\.shell', sh('dumpsys notification --noredact')))
def red(p):
    """How much of the picture is the red of a badge."""
    q = p.convert('RGB').resize((p.width // 2, p.height // 2)); return sum(c for c, (r, g, b) in (q.getcolors(1 << 24) or []) if r > 190 and g < 90 and b < 90)
def see(name):
    home(1.5); p = shot(); save(p, name); return red(p)
def check(name, act):
    sh('logcat -c'); home(1); before = homes()
    try: act()
    except Exception as e: say(name, 'went wrong', repr(e))
    home(2); after = homes(); none = see(name + ' 0'); post(1); time.sleep(2); one = see(name + ' 1'); cancel(); time.sleep(1); n = left(); gone_ = see(name + ' 2')
    r = 'STUCK' if one > none + 20 and gone_ > none + 20 and n == 0 else 'NOT HEARD' if one <= none + 20 and n == 0 else 'fine'
    say(f'{name}: {r}; red {none}/{one}/{gone_}, {n} notifications left; before {before}; after {after}'); OUT.append((name, r, len(after))); crashes()
def settings(p='home'): sh(f'am start -W -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE {p}'); time.sleep(1.2)
def press(t, wait=1.5, down=0):
    for _ in range(down + 1):
        n = find(t)
        if n is not None: tap(n); time.sleep(wait); return True
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .42), .3); time.sleep(.5)
    say('not found', t, texts(tree())[:25]); return False
def preview(): settings(); press(re.escape(S['full_preview']), 3); save(shot(), 'preview')
def ended(): settings(); sh(f'kill -9 $(pidof {N})'); time.sleep(3); preview()
def plain(): sh(f'am start -W -n {N}/.ui.LauncherActivity'); time.sleep(2)
def another():
    """Mira is looked at while another app is the home screen, and only then becomes the home screen."""
    other = next((x for x in re.findall(r'(\S+)/\S+', sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME')) if x != N and 'settings' not in x.lower()), None)
    say('another', other); comp = re.search(re.escape(other) + r'/\S+', sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME'))[0]
    sh(f'cmd role add-role-holder android.app.role.HOME {other}; cmd package set-home-activity {comp}'); time.sleep(2); sh(f'am force-stop {N}'); d.press('home'); time.sleep(3); say('now', focus())
    preview(); say('looked at', focus(), homes()); sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity'); time.sleep(2); d.press('home'); time.sleep(3); say('back', focus(), homes())
def night(): settings(); sh('cmd uimode night yes'); time.sleep(3); d.press('home'); time.sleep(2); sh('cmd uimode night no'); time.sleep(3)
def update(): home(1); say(adb('install', '-r', '-g', 'mira.apk', t=180).strip()); time.sleep(6)
def tried(): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 3'); time.sleep(1.5); press(re.escape(S['theme_try']), 3, 6); d.press('home'); time.sleep(1.5); press(re.escape(S['back_to_settings']), 1.5)
def both(): another(); preview(); say('previewed', homes())
if sys.argv[1].split()[1] == 'earlier': shutil.copy('earlier.apk', 'mira.apk'); sh(f'pm uninstall {N}'); common.install()
begin(); home(3); say('homes', homes())
for name, act in dict(nothing=lambda: None, preview=preview, ended=ended, plain=plain, night=night, update=update, tried=tried, another=another, preview_after=preview, both=both, update_after=update).items(): check(name, act)
say('RESULT', sys.argv[1], API, ' | '.join(f'{a}: {b}, {c} home' for a, b, c in OUT))
