import subprocess, time, re, os, sys, traceback, xml.etree.ElementTree as E
from PIL import Image, ImageChops, ImageDraw
import uiautomator2 as u2
PART = sys.argv[1] if len(sys.argv) > 1 else 'packs'; os.makedirs('out', exist_ok=True); N = 'com.teslacoilsw.launcher'
log = open('out/walk.txt', 'w'); T0 = time.time(); LIMIT = 68 * 60; num = 0
def say(*a):
    s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, timeout=40).stdout.decode(errors='replace')
    except subprocess.TimeoutExpired: return ''
subprocess.run(['adb', 'install', '-g', 'nova.apk'])
prime = os.path.join(os.environ.get('RUNNER_TEMP', '/none'), 'prime.apk')
if os.path.exists(prime): subprocess.run(['adb', 'install', prime])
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
def mine(r): return [n for n in r.iter('node') if n.get('package') not in ('com.google.android.inputmethod.latin', 'com.android.systemui', 'com.google.android.apps.nexuslauncher', 'com.android.launcher3')] # the last two draw the navigation keys
def texts(r): return [label(n) for n in mine(r) if label(n)]
def find(t, r=None, last=False):
    m = [n for n in mine(r if r is not None else tree()) if re.fullmatch(t, label(n), re.I) and box(n)[2] > box(n)[0]]
    return (m[-1] if last else m[0]) if m else None
def pic(): return d.screenshot().convert('RGB').resize((W // 3, H // 3))
def focus(): 
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window | grep mCurrentFocus')); return m.group(1) if m else ''
def home():
    """Pressing Home at home opens Nova's search, so press once and leave whatever has a field to type in."""
    d.press('home'); time.sleep(1.1)
    for _ in range(4):
        if not any('EditText' in n.get('class', '') for n in mine(tree())): return
        d.press('back'); time.sleep(.8)
    say('  NOT AT HOME', focus())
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
def back_to_start():
    """Nova as it is right after installing, past its first questions."""
    sh(f'am force-stop {N}; pm clear {N}'); time.sleep(1); d.press('home'); calm = 0
    for _ in range(45):
        time.sleep(1.5); r = tree(); f = focus(); b = find('skip setup|skip', r) or find('go home|get started|next|done|ok|not now|allow|continue|apply', r)
        if b is not None and (N in f or 'permission' in f): d.click(*mid(box(b))); calm = 0; continue
        if N in f and 'onboarding' not in f and len(texts(r)) > 2:
            calm += 1
            if calm == 3: break
        elif N not in f: d.press('home')
    else: say('NOT AT HOME', focus(), texts(tree()))
    home()
def row_list(r):
    """Everything on a settings page that can be tapped: (label, all its text, place, checked)."""
    ns = mine(r); T = [(box(n), label(n)) for n in ns if label(n)]; out = []
    for n in ns:
        if n.get('clickable') != 'true' and n.get('checkable') != 'true': continue
        if 'EditText' in n.get('class', ''): continue # the field that searches the settings has the name of a page
        b = box(n)
        if b[3] - b[1] < 30: continue
        t = [x for bb, x in T if bb[0] >= b[0] and bb[1] >= b[1] and bb[2] <= b[2] and bb[3] <= b[3]]
        c = [m.get('checked') for m in ns if m.get('checkable') == 'true' and box(m)[1] >= b[1] and box(m)[3] <= b[3]]
        if t: out.append((t[0], ' / '.join(t), b, c[0] if c else None))
    # A gear within a row leads to more about that row. There are several on a page, so each is named after its own.
    for i, x in enumerate(out):
        if x[1] == 'Settings' and x[2][2] - x[2][0] < W // 3:
            y = (x[2][1] + x[2][3]) // 2; of = next((z for z in out if z[0] != 'Settings' and z[2][1] <= y <= z[2][3] and z[2][2] - z[2][0] > W // 2), None)
            if of: out[i] = ('GEAR ' + of[0], 'GEAR ' + of[0], x[2], x[3])
    return out
def see(p, r, low=150, loose=False):
    """The row p on this screen: by all of its text, else by its name alone."""
    L = [x for x in row_list(r) if x[2][3] <= H - low and x[2][1] > 60] # above the navigation keys
    for f in (lambda x: x[1] == p, lambda x: x[0] == p, lambda x: x[0] == p.split(' / ')[0]):
        m = [x for x in L if f(x)]
        if m: return m[0][2]
    if not loose: return None # the preview at the top has apps that are called like some settings
    n = find(re.escape(p.split(' / ')[0]), r); return box(n) if n is not None and box(n)[3] < H - low else None
def go(path):
    sh(f'am start --activity-clear-task -n {N}/.preferences.SettingsActivity'); time.sleep(1.5)
    for p in path:
        old = None
        if p.startswith('TAB '): # at the lower end of the settings
            n = [n for n in mine(tree()) if label(n) == p[4:] and box(n)[3] > H * .88]
            if not n: say('  cannot reach', p); return False
            d.click(*mid(box(n[-1]))); time.sleep(1.2); continue
        for _ in range(16):
            r = tree(); b = see(p, r)
            if b: d.click(*mid(b)); time.sleep(1.1); break
            t = texts(r)
            if t == old:
                b = see(p, r, 40)
                if b: d.click(b[0] + 90, b[1] + 30); time.sleep(1.1); break
                say('  cannot reach', p); return False
            old = t; d.swipe(W//2, int(H*.75), W//2, int(H*.42), .3); time.sleep(.5)
        else: say('  cannot reach', p); return False
    return True
