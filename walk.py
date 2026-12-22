import subprocess, time, re, os, sys, traceback, xml.etree.ElementTree as E
from PIL import Image, ImageChops, ImageDraw
import uiautomator2 as u2
PART = sys.argv[1]; os.makedirs('out', exist_ok=True); N = 'com.teslacoilsw.launcher'
log = open('out/walk.txt', 'w'); T0 = time.time(); LIMIT = 33 * 60; num = 0
def say(*a):
    s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, timeout=40).stdout.decode(errors='replace')
    except subprocess.TimeoutExpired: return ''
subprocess.run(['adb', 'install', '-g', 'nova.apk'])
sh(f'settings put global hide_error_dialogs 1; svc power stayon true; wm dismiss-keyguard; cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.NovaLauncher; cmd overlay enable com.android.internal.systemui.navbar.threebutton')
d = u2.connect(); W, H = d.window_size(); say('screen', W, H)
def tree():
    for _ in range(3):
        try: return E.fromstring(d.dump_hierarchy(compressed=False).encode())
        except Exception as e: time.sleep(.7)
    return E.Element('none')
def box(n): return list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
def mid(b): return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def label(n): return n.get('text') or n.get('content-desc') or ''
def mine(r): return [n for n in r.iter('node') if n.get('package') != 'com.android.systemui']
def texts(r): return [label(n) for n in mine(r) if label(n)]
def find(t, r=None, last=False):
    m = [n for n in mine(r if r is not None else tree()) if re.fullmatch(t, label(n), re.I) and box(n)[2] > box(n)[0]]
    return (m[-1] if last else m[0]) if m else None
def pic(): return d.screenshot().convert('RGB').resize((W // 3, H // 3))
def focus(): 
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window | grep mCurrentFocus')); return m.group(1) if m else ''
def home(): d.press('home'); time.sleep(.8); d.press('home'); time.sleep(.8)
def drawer(): home(); d.swipe(W // 2, int(H * .72), W // 2, int(H * .25), .15); time.sleep(1.2)
def record(name, r=None, wait=1.0):
    """Write down everything on screen, and keep a picture."""
    global num; time.sleep(wait); num += 1; r = tree()
    pic().save(f'out/{num:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[:60]}.jpg', quality=70)
    say(f'\n=== {num:03d} {name}   [{focus()}]')
    for n in mine(r):
        flags = ''.join(k[0].upper() for k in ('clickable', 'checkable', 'checked', 'long-clickable') if n.get(k) == 'true')
        if label(n) or 'C' in flags: say('  ', n.get('class').split('.')[-1], '#' + n.get('resource-id').split('/')[-1], repr(label(n)[:90]), flags, n.get('bounds'))
    return r
def step(f):
    if time.time() - T0 > LIMIT: say('OUT OF TIME before', f.__name__); return
    try: f()
    except Exception: say('FAILED', f.__name__, traceback.format_exc()[-600:])
def tap(t, **k):
    n = find(t, **k)
    if n is None: say('  no', t, 'here'); return False
    d.click(*mid(box(n))); return True
def hold(t, **k):
    n = find(t, **k)
    if n is None: say('  no', t, 'here'); return False
    d.long_click(*mid(box(n)), .9); return True
def drag(a, b, pause=.8, shots=None):
    """Hold, move, and look at the screen before letting go."""
    d.touch.down(*a); time.sleep(.9)
    for i in range(1, 13): d.touch.move(a[0] + (b[0]-a[0]) * i // 12, a[1] + (b[1]-a[1]) * i // 12); time.sleep(.04)
    time.sleep(pause)
    if shots: record(shots + ' (still held)', wait=0)
    d.touch.up(*b); time.sleep(1)
d.press('home'); time.sleep(9)
r = tree(); say('first screen', texts(r))
for _ in range(4):
    b = find('skip setup|skip|get started|next|done|ok|not now|allow') 
    if b is None: break
    d.click(*mid(box(b))); time.sleep(4)
home()

def touch():
    empty = (W // 2, int(H * .3))
    def first(): record('home at first')
    def empty_tap(): home(); d.click(*empty); record('home, tap an empty spot')
    def empty_hold(): home(); d.long_click(*empty, .9); record('home, hold an empty spot')
    def from_hold():
        for t in ('widgets', 'wallpapers?|wallpaper & style', 'settings|nova settings'):
            home(); d.long_click(*empty, .9); time.sleep(1.2)
            if tap(t): record(f'home, hold, then {t}', wait=2.5)
    def widget_open():
        home(); d.long_click(*empty, .9); time.sleep(1.2)
        if not tap('widgets'): return
        time.sleep(1.5)
        for t in ('Clock', 'Nova Launcher'):
            if tap(t): record(f'widgets, tap {t}', wait=2); d.swipe(W // 2, int(H * .8), W // 2, int(H * .4), .4); record(f'widgets of {t}, scrolled')
    def widget_place():
        n = next((n for n in mine(tree()) if re.search('widget_preview|widget_image|preview', n.get('resource-id'))), None)
        if n is None: say('no widget preview to drag'); return
        drag(mid(box(n)), (W // 2, int(H * .35)), shots='dragging a widget'); record('a widget was dropped', wait=2)
    def widget_hold():
        home(); d.long_click(W // 2, int(H * .35), .9); record('hold the widget')
    def gestures():
        for name, f in {'swipe down': lambda: d.swipe(W//2, int(H*.3), W//2, int(H*.7), .12), 'swipe up': lambda: d.swipe(W//2, int(H*.7), W//2, int(H*.3), .12),
                        'slow swipe up, stopped half way': None, 'swipe left': lambda: d.swipe(int(W*.9), int(H*.3), int(W*.1), int(H*.3), .1), 'swipe right': lambda: d.swipe(int(W*.1), int(H*.3), int(W*.9), int(H*.3), .1),
                        'double tap': lambda: d.double_click(*empty, .1), 'pinch in': lambda: d(packageName=N, className='android.widget.FrameLayout').pinch_in(80, 20), 'pinch out': lambda: d(packageName=N, className='android.widget.FrameLayout').pinch_out(80, 20),
                        'home button while at home': lambda: d.press('home')}.items():
            home()
            if f: f(); record('home, ' + name)
            else:
                d.touch.down(W//2, int(H*.75))
                for i in range(20): d.touch.move(W//2, int(H*.75) - i * H // 60); time.sleep(.03)
                record('home, ' + name, wait=0); d.touch.up(W//2, int(H*.4)); time.sleep(1)
    def icons():
        home(); names = [label(n) for n in mine(tree()) if 'TextView' in n.get('class') and 'L' in ''.join(k[0].upper() for k in ('long-clickable',) if n.get(k) == 'true') and label(n)]
        say('icons at home', names)
        for t in names[:2] + names[-1:]:
            home(); hold(re.escape(t)); r = record(f'home, hold {t}')
            for m in ('edit', 'widgets', 'app info'):
                if find(m, r) is not None and t == names[0]: tap(m); record(f'home, hold {t}, {m}', wait=1.5); d.press('back'); time.sleep(.6); home(); hold(re.escape(t)); time.sleep(1)
    def move_icon():
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
        if not names: return
        drag(mid(box(names[0])), (W // 2, int(H * .45)), shots='dragging an icon at home'); record('icon dropped on an empty spot')
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
        drag(mid(box(names[0])), mid(box(names[1])), shots='dragging an icon onto another'); record('icon dropped on another')
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n)]
        if names: drag(mid(box(names[0])), (W - 4, H // 2), pause=2.2, shots='dragging an icon to the right edge'); record('icon dropped on the next page')
    def folder():
        home(); n = next((n for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()), None)
        if n is None: say('no folder at home'); return
        p = mid(box(n)); d.click(*p); r = record('home folder, tapped')
        kids = [k for k in mine(r) if k.get('long-clickable') == 'true' and 'TextView' in k.get('class') and label(k)]
        if kids: d.long_click(*mid(box(kids[0])), .9); record('home folder, hold an app in it'); d.press('back')
        home(); d.long_click(*p, .9); r = record('home folder, held')
        if find('edit', r) is not None: tap('edit'); record('home folder, edit', wait=1.5); d.press('back')
        home(); d.swipe(p[0], p[1], p[0], p[1] - H // 6, .1); record('swipe up on a home folder')
    def in_drawer():
        drawer(); r = record('drawer'); L = [n for n in mine(r) if n.get('long-clickable') == 'true' and 'TextView' in n.get('class') and label(n)]
        d.swipe(W//2, int(H*.8), W//2, int(H*.3), .3); record('drawer, scrolled')
        d.swipe(W//2, int(H*.35), W//2, int(H*.9), .1); time.sleep(.6); d.swipe(W//2, int(H*.35), W//2, int(H*.9), .1); record('drawer, swiped down from the top')
        drawer(); d.swipe(int(W*.9), H//2, int(W*.1), H//2, .1); record('drawer, swipe left')
        for t in ('Calendar', 'Settings'):
            drawer(); hold(t); r = record(f'drawer, hold {t}')
            if t == 'Calendar' and find('edit', r) is not None: tap('edit'); record('drawer, hold Calendar, edit', wait=1.5); d.press('back')
        drawer()
        for n in mine(tree()):
            if 'ImageView' in n.get('class') and n.get('clickable') == 'true': 
                b = box(n); d.click(*mid(b)); record(f'drawer, tap picture button {label(n)} {b}'); d.press('back'); drawer()
        n = find('Calendar')
        if n is not None: drag(mid(box(n)), (W // 2, int(H * .5)), pause=1.2, shots='dragging an app out of the drawer'); record('app dropped from the drawer')
    def search():
        drawer(); tap('Search apps'); record('drawer search, empty', wait=1.5); d.send_keys('set', clear=True); record('drawer search, set', wait=1.5)
        for q in ('5 km', '12*8', 'example.com', 'zzzz'): d.send_keys(q, clear=True); record(f'drawer search, {q}', wait=1.5)
        d.send_keys('cal', clear=True); time.sleep(1.2); hold('Calendar'); record('drawer search, hold a result'); d.press('back'); d.press('back')
    def previews():
        home(); d(packageName=N, className='android.widget.FrameLayout').pinch_in(80, 20); r = record('page previews')
        for n in mine(r):
            if n.get('clickable') == 'true' and 'Image' in n.get('class'): say('  button', label(n), n.get('bounds'))
        d.long_click(W // 4, H // 3, .9); record('page previews, hold a page'); d.press('back')
    def rotate():
        home(); d.set_orientation('l'); record('home, turned sideways', wait=2); d.swipe(H//2, int(W*.7), H//2, int(W*.2), .12); record('drawer, turned sideways', wait=1.5); d.set_orientation('n'); time.sleep(1.5)
    def badge():
        home(); sh("cmd notification post -S bigtext -t 'Hello' tag 'A test'"); record('after a notification', wait=2)
    for f in (first, empty_tap, empty_hold, from_hold, widget_open, widget_place, widget_hold, gestures, icons, move_icon, folder, in_drawer, search, previews, rotate, badge): step(f)
    step(lambda: (home(), d.press('recent'), record('recent apps')))

def settings():
    """Change every free setting, one at a time, and compare what the launcher looks like with how it was."""
    def go(path):
        sh(f'am start --activity-clear-task -n {N}/.preferences.SettingsActivity'); time.sleep(1.2)
        for p in path:
            for k in range(8):
                n = find(p)
                if n is not None and box(n)[3] < H - 60: d.click(*mid(box(n))); time.sleep(.8); break
                d.swipe(W//2, int(H*.75), W//2, int(H*.4), .3); time.sleep(.4)
            else: say('  cannot reach', p); return False
        return True
    def rows(r):
        T = [(box(n), label(n)) for n in mine(r) if label(n)]; out = []
        for n in mine(r):
            if n.get('clickable') != 'true' and n.get('checkable') != 'true': continue
            b = box(n)
            if b[3] - b[1] < 30: continue
            t = [x for bb, x in T if bb[0] >= b[0] and bb[1] >= b[1] and bb[2] <= b[2] and bb[3] <= b[3]]
            c = [m.get('checked') for m in mine(r) if m.get('checkable') == 'true' and box(m)[1] >= b[1] and box(m)[3] <= b[3]]
            if t: out.append((t[0], ' / '.join(t), b, c[0] if c else None))
        return out
    def look():
        """Home, an open drawer, and the menu of an icon."""
        out = []
        home(); out.append(pic())
        drawer(); out.append(pic())
        home(); hold('Phone|Messages|Chrome|Gmail'); time.sleep(.9); out.append(pic()); home()
        return out
    def differ(a, b):
        a = a.crop((0, 30, a.width, a.height)); b = b.crop((0, 30, b.width, b.height)) if b.size[0] else b
        if a.size != b.size: return 100.
        h = ImageChops.difference(a, b).convert('L').point(lambda v: 255 if v > 24 else 0).histogram(); return 100. * h[255] / (a.width * a.height)
    def compare(name, base):
        global num
        now = look(); D = [round(differ(x, y), 1) for x, y in zip(base, now)]; say('    ', name, '-> changed %: home, drawer, menu =', D)
        if max(D) > .3:
            num += 1; sheet = Image.new('RGB', (base[0].width * 2 * len(base), base[0].height + 20), 'white')
            for i, (x, y) in enumerate(zip(base, now)): sheet.paste(x, (2 * i * x.width, 20)); sheet.paste(y, ((2 * i + 1) * x.width, 20))
            ImageDraw.Draw(sheet).text((5, 4), f'{name}   before | after, for home, drawer, menu   {D}', fill='black'); sheet.save(f'out/{num:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[:70]}.jpg', quality=65)
    base = look(); say('settling', [round(differ(x, y), 1) for x, y in zip(base, look())])
    SKIP = re.compile(r'(?i)back|search|.*(reset|restore|erase|contact support|thanks|discord|default launcher|hidden apps|navigate up|more options|info).*')
    PAGES = [['App drawer'], ['Home screen'], ['Home screen', 'Dock'], ['Folders'], ['Look & feel'], ['Look & feel', 'Icon style'], ['Look & feel', 'Popup menu'], ['Folders', 'Folder icon appearance'], ['Search'], ['Gestures & inputs']]
    for path in PAGES:
        if time.time() - T0 > LIMIT: say('OUT OF TIME before', path); continue
        if not go(path): continue
        say('\n######## PAGE', path); seen = []; last = None
        for k in range(8):
            r = tree()
            for x in rows(r):
                if x[0] not in [s[0] for s in seen]: seen.append(x)
            t = texts(r)
            if t == last: break
            last = t; d.swipe(W//2, int(H*.75), W//2, int(H*.4), .4); time.sleep(.5)
        for t, whole, b, ck in seen: say('  row', repr(whole), 'checked' if ck == 'true' else 'off' if ck else '')
        for t, whole, b, ck in seen:
            if SKIP.fullmatch(t) or time.time() - T0 > LIMIT: continue
            try:
                if not go(path + [re.escape(t)]): continue
                r = tree(); T = texts(r); f = focus()
                if any('Upgrade to Nova Launcher Prime' in x or 'Get Prime' in x for x in T): say('  *', t, '=> LOCKED (Prime)'); continue
                if N not in f: say('  *', t, '=> OPENS', f); continue
                now = next((x for x in rows(r) if x[0] == t), None)
                if now and now[3] is not None and ck is not None and now[3] != ck: 
                    say('  *', t, '=> SWITCH, now', now[3]); compare(f'{path[-1]} - {t} = {now[3]}', base); go(path + [re.escape(t)]); continue
                opts = [x for x in rows(r) if x[3] is not None and x[0] != t]
                if T and T[0] == last_title(path, T): pass
                same = len(set(T) & set(x[1].split(' / ')[0] for x in seen)) > 3 
                if same or not opts or len(opts) > 14: say('  *', t, '=> OPENS PAGE OR DIALOG', T[:30]); continue
                was = next((x[0] for x in opts if x[3] == 'true'), None); say('  *', t, '=> CHOICES', [x[0] for x in opts], 'was', was)
                for o in opts:
                    if o[0] == was or time.time() - T0 > LIMIT: continue
                    if go(path + [re.escape(t), re.escape(o[0])]): 
                        for ok in ('OK', 'Done'): 
                            if find(ok) is not None: tap(ok); time.sleep(.5)
                        compare(f'{path[-1]} - {t} = {o[0]}', base)
                if was: go(path + [re.escape(t), re.escape(was)])
            except Exception: say('FAILED', t, traceback.format_exc()[-400:])
def last_title(path, T): return path[-1]
(touch if PART == 'touch' else settings)()
say('minutes', round((time.time() - T0) / 60, 1))
