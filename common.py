import subprocess, time, re, os, sys, json, zipfile, traceback, xml.etree.ElementTree as E
from PIL import Image, ImageChops
import uiautomator2 as u2
N = 'app.miralauncher'; DATA = f'/data/data/{N}'; os.makedirs('out', exist_ok=True)
log = open('out/log.txt', 'w'); T0 = time.time(); LIMIT = 85 * 60
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a, t=60):
    try: return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode(errors='replace')
    except subprocess.TimeoutExpired: say('TOO SLOW', a); return ''
def sh(c, t=60): return adb('shell', c, t=t)

def install():
    say(adb('install', '-r', '-g', 'mira.apk', t=180))
    for f in sorted(os.listdir('packs')): say(f, adb('install', f'packs/{f}', t=180).strip())
    say(adb('root')); time.sleep(4); adb('wait-for-device')
    sh('settings put global hide_error_dialogs 1; svc power stayon true; wm dismiss-keyguard; cmd overlay enable com.android.internal.systemui.navbar.threebutton')
    sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity; cmd notification allow_listener {N}/.service.BadgeService; appwidget grantbind --package {N}')
    # A clock that stands still, so that pictures can be compared.
    sh('settings put global sysui_demo_allowed 1; am broadcast -a com.android.systemui.demo -e command enter; am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1000; am broadcast -a com.android.systemui.demo -e command notifications -e visible false')
    adb('emu', 'sms', 'send', '5551234', 'Hello from the walkthrough'); adb('emu', 'sms', 'send', '5551234', 'And once more')
install()
d = u2.connect(); W, H = d.window_size(); say('screen', W, H)

def layout():
    """A home screen with something of everything."""
    out = sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER')
    apps = {}
    for l in out.splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] != N: apps.setdefault(m[1], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    say(len(apps), 'apps', ' '.join(apps)); order = ['com.google.android.apps.messaging', 'com.android.chrome', 'com.google.android.dialer', 'com.google.android.deskclock', 'com.google.android.calendar', 'com.android.settings', 'com.google.android.contacts', 'com.google.android.gm', 'com.google.android.apps.maps', 'com.google.android.youtube', 'com.google.android.apps.photos', 'com.google.android.documentsui']
    L = [apps[a] for a in order if a in apps] + [c for a, c in apps.items() if a not in order]
    names = {c: re.sub('^android', '', c.split('/')[0].split('.')[-1]).capitalize() or c for c in L}
    items = []; n = [0]
    def item(type='ITEM', target=None, container=-100, screen=0, x=0, y=0, w=1, h=1, rank=0, title='', provider=None):
        n[0] += 1; items.append(dict(id=n[0], type=type, container=container, screen=screen, x=x, y=y, w=w, h=h, rank=rank, title=title, customTitle=type == 'FOLDER', target=f'app:{target}#-1' if target else None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=provider, profile=-1, link=0)); return n[0]
    item('SEARCH_BAR', w=5)
    if 'com.google.android.deskclock' in apps: item('WIDGET', y=1, w=3, h=1, provider='com.google.android.deskclock/com.android.alarmclock.DigitalAppWidgetProvider')
    f = item('FOLDER', y=3, title='Things'); g = item('FOLDER', container=f, rank=9, title='Inside')
    for i, c in enumerate(L[4:9]): item(target=c, container=f, rank=i, title=names[c])
    for i, c in enumerate(L[7:10]): item(target=c, container=g, rank=i, title=names[c])
    for i, c in enumerate(L[:4]): item(target=c, x=1 + i, y=3, title=names[c])
    for i, c in enumerate(L[:4]): item(target=c, container=-101, x=i, title=names[c])
    for i, c in enumerate(L[4:9]): item(target=c, screen=1, x=i % 5, y=1, title=names[c])
    for i, c in enumerate([c for c in L if 'walk.old' in c]): item(target=c, x=i, y=4, title=names[c])
    groups = [dict(id=1, title='Google', type='TAB', order=1, hideFromAll=False, apps=[c + '#-1' for c in L[2:8]], icon=None), dict(id=2, title='Tools', type='FOLDER', order=2, hideFromAll=False, apps=[c + '#-1' for c in L[3:7]], icon=None)]
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(dict(version=1, items=items, groups=groups, hidden=[], overrides=[], settings=dict(onboarded=True, night_mode='OFF'))))
    return names

def tree():
    for _ in range(3):
        try: return E.fromstring(d.dump_hierarchy(compressed=False).encode())
        except Exception: time.sleep(.6)
    return E.Element('none')
def box(n): return list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
def mid(b): return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def rid(n): return n.get('resource-id', '').split('/')[-1]
def mine(r): return [n for n in r.iter('node') if n.get('package') == N]
def label(n): return n.get('text') or n.get('content-desc') or ''
def texts(r): return [label(n) for n in mine(r) if label(n)]
def find(t, r=None, pkg=N):
    for n in (r if r is not None else tree()).iter('node'):
        if (pkg is None or n.get('package') == pkg) and re.fullmatch(t, label(n), re.I) and box(n)[2] > box(n)[0]: return n
def tap(n): d.click(*mid(box(n)))
def fill(what):
    """Into the field that has the cursor, without a keyboard: that of the tool cannot clear every field."""
    f = d(focused=True, className='android.widget.EditText')
    if not f.exists: f = d(className='android.widget.EditText')
    f.set_text(what); time.sleep(.3)
def focus(): m = re.search(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window | grep mCurrentFocus')); return m[1] if m else ''
def shot(): return d.screenshot().convert('RGB')
def small(p): return p.resize((p.width // 3, p.height // 3))
def save(p, name): name = re.sub(r'[^A-Za-z0-9]+', '_', name).strip('_')[:90] + '.jpg'; small(p).save('out/' + name, quality=72); return name
def differ(a, b):
    """The part of the screen that has changed, from 0 to 1."""
    if a.size != b.size: return 1.
    a, b = small(a), small(b); h = ImageChops.difference(a, b).convert('L').point(lambda v: 255 if v > 14 else 0).histogram(); return h[255] / (a.width * a.height)
def crashes():
    s = adb('logcat', '-d', '-b', 'crash'); adb('logcat', '-c', '-b', 'crash'); 
    if N not in s: return ''
    for a in re.findall(r'(\d\d-\d\d \d\d:\d\d:\d\d\.\d+).*FATAL', s): say('crash at', a, 'WHILE ITS FILES WERE SWAPPED' if any(len(x) == 2 and x[0] <= a <= x[1] for x in SWAPS) else 'by itself')
    say(s[:6000]); say(sh('logcat -d -v time | grep -E "SQLite|avc: |am_crash|Too many open" | cut -c1-260 | tail -30'))
    say(sh(f'ls -laZ {DATA} {DATA}/databases {DATA}/shared_prefs; for p in $(pidof {N}); do echo files $(ls /proc/$p/fd | wc -l); done'))
    return s[:3000]

# ---- What Mira has stored -------------------------------------------------------------------------------------------
XML = f'{DATA}/shared_prefs/mira.xml'
def prefs():
    out = {}
    try: r = E.fromstring(sh(f'cat {XML}').encode())
    except E.ParseError: return out
    for n in r: out[n.get('name')] = sorted(x.text or '' for x in n) if n.tag == 'set' else n.text or '' if n.tag == 'string' else n.get('value') == 'true' if n.tag == 'boolean' else int(n.get('value'))
    return out
def swap(c):
    """Changes files of Mira. Android starts the home screen again at once, so whatever has started meanwhile is ended without a chance to write anything, and the next start reads the new files."""
    # Android's own way to end it: a process that is killed before it has reported to Android makes it wait for ten seconds.
    t = "date '+SWAP %m-%d %H:%M:%S.%N'"; o = sh(f'{t}; am force-stop {N}; {c}; am force-stop {N}; {t}')
    SWAPPED[0] = time.time(); SWAPS.append([x[5:23] for x in re.findall(r'SWAP [^\n]*', o)]); return re.sub(r'SWAP [^\n]*\n?', '', o)
SWAPS = []; SWAPPED = [0.0]
def stop(): swap('true')
def keep(): swap(f'rm -rf /data/local/tmp/keep; cp -a {DATA} /data/local/tmp/keep')
# If Mira is just writing, its file has another name for a moment, and this makes a new one that belongs to root: Mira could read that, but never change it.
PUT = f'cat /data/local/tmp/p.xml > {XML}; rm -f {XML}.bak'
def changed(more, base):
    """Stored settings with [more] in them, put where a swap can take them from."""
    r = E.fromstring(sh(f'cat {base}').encode())
    for k, v in more.items():
        for n in [n for n in r if n.get('name') == k]: r.remove(n)
        if isinstance(v, bool): E.SubElement(r, 'boolean', name=k, value=str(v).lower())
        elif isinstance(v, int): E.SubElement(r, 'int', name=k, value=str(v))
        elif isinstance(v, str): E.SubElement(r, 'string', name=k).text = v
        else:
            s = E.SubElement(r, 'set', name=k)
            for x in v: E.SubElement(s, 'string').text = x
    open('p.xml', 'wb').write(E.tostring(r)); adb('push', 'p.xml', '/data/local/tmp/p.xml'); return PUT + f'''; chown $(stat -c %u:%g {DATA}) {XML}; chmod 660 {XML}; chcon "$({label_of(DATA)})" {XML}'''
def wrong(more): p = prefs(); return {k: p.get(k) for k, v in more.items() if p.get(k) != (v if isinstance(v, (bool, int, str)) else sorted(v))}
def inject(more):
    c = changed(more, XML)
    for _ in range(4):
        swap(c)
        if not wrong(more): return
    say('not stored', wrong(more))
# What root makes on Android 8.0 lacks the part of the label that says whose user it is, and an app may only write to what has its own.
def label_of(what): return f"ls -dZ {what} | grep -o 'u:object_r:[^ ]*'"
OWN = f'L=$({label_of(DATA)}); [ -n "$L" ] && for x in shared_prefs databases files cache; do [ -e {DATA}/$x ] && chcon -R "$L" {DATA}/$x; done'
def reset(more=None):
    """Mira as it was at the start, with some settings changed."""
    K = '/data/local/tmp/keep'; c = f'for x in shared_prefs databases files cache; do rm -rf {DATA}/$x.new {DATA}/$x.old; [ -e {K}/$x ] && cp -a {K}/$x {DATA}/$x.new; [ -e {DATA}/$x ] && mv {DATA}/$x {DATA}/$x.old; [ -e {DATA}/$x.new ] && mv {DATA}/$x.new {DATA}/$x; rm -rf {DATA}/$x.old; done; {OWN}'
    if more: c += '; ' + changed(more, f'{K}/shared_prefs/mira.xml')
    for _ in range(4):
        swap(c)
        if not wrong(more or {'onboarded': True}): return
    say('not stored', wrong(more or {'onboarded': True}))

# ---- Places ----------------------------------------------------------------------------------------------------------
def home(wait=1.2):
    d.press('home'); end = time.time() + 12
    while time.time() < end and (f := focus()) is not None and f'{N}/.ui.LauncherActivity' not in f and f'{N}/{N}.ui.LauncherActivity' not in f:
        # Android asks which home app to use after one has crashed, as Mira does if it starts just while its files are swapped.
        if 'ResolverActivity' in f: say('asked for the home app'); d.press('back'); sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity'); time.sleep(1); d.press('home')
        time.sleep(.3)
    # One that has only just started draws its icons and widgets a little later.
    time.sleep(wait + (2.5 if time.time() - SWAPPED[0] < 10 else .5))
def up(): d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(1.1)
def see_home(): home(); return shot()
def see_page2(): home(); d.swipe(int(W * .9), int(H * .62), int(W * .1), int(H * .62), .12); time.sleep(1); p = shot(); home(.3); return p
def see_drawer(): home(.6); up(); p = shot(); home(.2); return p
def see_folder():
    home(.6); n = find('Things')
    if n is not None: tap(n); time.sleep(1.1)
    p = shot(); t0 = time.time()
    # A folder that is not there yet is either late or never comes: only the first of the two is the emulator's.
    if n is not None and find('Inside') is None:
        while find('Inside') is None and time.time() - t0 < 12: time.sleep(.3)
        say('ok ' if find('Inside') is not None else 'NOT', 'folder', f'late by {time.time() - t0:.1f} s'); p = shot()
    home(.2); return p
def see_popup():
    home(.6); L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and box(n)[1] > H * .45 and label(n) and label(n) != 'Things']
    if L: d.long_click(*mid(box(L[0])), .8); time.sleep(1)
    p = shot(); d.press('back'); home(.2); return p
def search_open():
    home(.6); L = [n for n in mine(tree()) if box(n)[3] < H * .2 and n.get('clickable') == 'true']
    if L: tap(L[0]); time.sleep(1.4)
def see_search(): search_open(); d.hide_keyboard() if False else None; p = shot(); d.press('back'); home(.2); return p
def see_searched(): search_open(); d.send_keys('c', clear=True); time.sleep(1.6); p = shot(); d.press('back'); home(.2); return p
def half(y):
    d.touch.down(int(W * .85), y)
    for i in range(1, 11): d.touch.move(int(W * (.85 - .055 * i)), y); time.sleep(.02)
    time.sleep(.3); p = shot(); d.touch.up(int(W * .3), y); time.sleep(.6); return p
def see_swipe(): home(); p = half(int(H * .62)); home(.2); return p
def see_drawerswipe(): home(.6); up(); p = half(int(H * .5)); home(.2); return p
def see_sidehome(): home(.6); d.set_orientation('l'); time.sleep(3); p = shot(); d.set_orientation('n'); time.sleep(1.5); d.freeze_rotation(False); home(.2); return p
def see_settings(): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE home'); time.sleep(1.2); p = shot(); home(.2); return p
def see_drawerpopup():
    home(.6); up(); L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .3 < box(n)[1] < H * .8 and label(n)]
    if L: d.long_click(*mid(box(L[0])), .8); time.sleep(1)
    p = shot(); d.press('back'); home(.2); return p
def see_landscape(): home(.6); up(); d.set_orientation('l'); time.sleep(2.5); p = shot(); d.set_orientation('n'); time.sleep(1.5); d.freeze_rotation(False); home(.2); return p
SEE = {k[4:]: v for k, v in list(globals().items()) if k.startswith('see_')}

def page(name, at=0):
    o = sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE {name} --ei app.miralauncher.AT {at}'); time.sleep(.9)
    if 'Error' in o or 'SettingsActivity' not in focus(): say('page', name, 'did not open', o, focus())

def begin():
    names = layout(); given = os.environ.get('BACKUP') or 'walk.mirabackup'; adb('push', given, '/data/local/tmp/walk.mirabackup') # Mira knows a backup by what is in it, not by its name
    sh(f'mkdir -p {DATA}/files; cp /data/local/tmp/walk.mirabackup {DATA}/files/; chown $(stat -c %u:%g {DATA}) {DATA}/files {DATA}/files/walk.mirabackup; restorecon -R {DATA}/files')
    d.press('home'); time.sleep(4); save(shot(), '00 first start')
    sh(f'am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/walk.mirabackup -t application/octet-stream'); time.sleep(3)
    for _ in range(6):
        save(shot(), '01 import'); r = tree(); b = find('import|continue|ok|yes|allow|create', r)
        say('import', focus(), texts(r)[:20])
        if b is None or find('go home|go to home.*|home', r) is not None: break
        tap(b); time.sleep(3)
    if prefs().get('onboarded') is not True: stop(); inject({'onboarded': True, 'night_mode': 'OFF'})
    d.press('home'); time.sleep(5); save(shot(), '02 home'); say('home', texts(tree())); keep(); crashes()

def gone(kind, e, at):
    # When the phone itself dies, what it wrote about that says whose fault it was.
    sys.__excepthook__(kind, e, at); time.sleep(60)
    for q in ('logcat -b crash -d | tail -60', 'dumpsys dropbox --print | grep -A40 -E "system_server|SYSTEM_|system_app_crash|data_app" | cut -c1-220 | tail -160', 'logcat -b system,events -d | grep -E "Watchdog|am_crash|am_proc_died|am_kill|am_anr|FATAL" | cut -c1-240 | tail -60'):
        try: say('AFTER', q); say(sh(q))
        except BaseException as x: say('could not ask', x)
sys.excepthook = gone
