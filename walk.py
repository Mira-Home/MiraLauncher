import subprocess, time, re, os, xml.etree.ElementTree as E
os.makedirs('out', exist_ok=True)
N = 'com.teslacoilsw.launcher'
log = open('out/walk.txt', 'w'); T0 = time.time(); shots = 0
def say(*a):
    s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, timeout=60).stdout.decode(errors='replace')
    except subprocess.TimeoutExpired: return ''
def shot(name):
    with open(f'out/{name}.png', 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def dump():
    for _ in range(4):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml')
        x = sh('cat /sdcard/w.xml')
        try: return E.fromstring(x[x.index('<'):])
        except Exception: time.sleep(.7)
    return E.Element('none')
def box(n): return list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
def tap(n):
    b = box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(.9)
def back(): sh('input keyevent BACK'); time.sleep(.8)
def label(n): return n.get('text') or n.get('content-desc') or ''
def texts(n): return [label(x) for x in n.iter('node') if label(x)]
def find(r, t): return next((n for n in r.iter('node') if re.fullmatch(t, label(n), re.I)), None)
def show(r, title):
    say(f'\n=== {title}  [{sh("dumpsys window | grep mCurrentFocus").strip()[-90:]}]')
    for n in r.iter('node'):
        if label(n) or n.get('checkable') == 'true' or n.get('clickable') == 'true':
            say('  ', n.get('class').split('.')[-1], '#' + n.get('resource-id').split('/')[-1], repr(label(n)), ''.join(k[0].upper() for k in ('clickable', 'checkable', 'checked', 'long-clickable') if n.get(k) == 'true'), n.get('bounds'))
sh('settings put global hide_error_dialogs 1; svc power stayon true; wm dismiss-keyguard')
print(subprocess.run(['adb', 'install', '-g', 'nova.apk'], capture_output=True))

sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.NovaLauncher'); sh('input keyevent HOME'); time.sleep(10)
r = dump(); b = find(r, 'skip setup')
if b is not None: tap(b); time.sleep(6)
LIMIT = 2300
def focus():
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window | grep mCurrentFocus')); return m.group(1) if m else ''
def inside(a, b): return a[0] >= b[0] and a[1] >= b[1] and a[2] <= b[2] and a[3] <= b[3]
def rows(r):
    T = [(box(n), label(n)) for n in r.iter('node') if label(n)]; out = []
    for n in r.iter('node'):
        if n.get('clickable') != 'true' and n.get('checkable') != 'true': continue
        b = box(n)
        if b[3] - b[1] < 20: continue
        t = [x for bb, x in T if inside(bb, b)]
        ck = [c.get('checked') for c in r.iter('node') if c.get('checkable') == 'true' and inside(box(c), b)]
        if t: out.append((' / '.join(t), b, ck[0] if ck else None))
    return out
def tapb(b, ms=0):
    x, y = (b[0]+b[2])//2, (b[1]+b[3])//2
    sh(f'input swipe {x} {y} {x} {y} {ms}' if ms else f'input tap {x} {y}'); time.sleep(1)
def title(r):
    t = texts(r); i = [k for k, x in enumerate(t) if x == 'Back']; return t[i[-1] + 1] if i and i[-1] + 1 < len(t) else ('Settings' if 'Nova Launcher' in t[:1] else '?')
def scroll(up=False):
    sh('input swipe 20 700 20 1900 250' if up else 'input swipe 20 1800 20 900 700'); time.sleep(.6)
def scan():
    """Every text and every row of the page on screen, top to bottom."""
    T, R, last = [], [], None
    for k in range(12):
        r = dump(); now = texts(r)
        if now == last: break
        last = now
        for x in now:
            if x not in T: T.append(x)
        for q in rows(r):
            if q[0] not in [z[0] for z in R]: R.append((q[0], k, q[2]))
        scroll()
    return T, R
def go(path):
    sh(f'am force-stop com.android.chrome; am start --activity-clear-task -n {N}/.preferences.SettingsActivity'); time.sleep(1.5)
    for p in path:
        for _ in range(12):
            hit = next((q for q in rows(dump()) if q[0] == p), None)
            if hit: tapb(hit[1]); break
            scroll()
        else: say('  cannot reach', p); return False
    return True
def reach(row, k):
    for _ in range(9): 
        hit = next((q for q in rows(dump()) if q[0] == row), None)
        if hit: return hit
        scroll()
SKIP = re.compile(r'^(decrease|increase|back|ok|cancel|discord|twitter|faq|calculator|clock|messages|settings|.*(reset|restore|erase|contact support|say thanks|discord|select default).*)$', re.I)
say('\n######## HOME AND DRAWER')
W, H = 1080, 2280
def look(name): r = dump(); show(r, name + ' ' + focus()[-60:]); shot('h_' + re.sub(r'\W+', '_', name)); return r
def home(): sh('input keyevent HOME'); time.sleep(1.5)
home(); r = look('home')
sh('input swipe 540 1300 540 1300 900'); time.sleep(1); look('home long press'); back(); home()
ic = [n for n in dump().iter('node') if n.get('class', '').endswith('TextView') and n.get('long-clickable') == 'true' and label(n)]
if ic: tapb(box(ic[0]), 900); look('home icon long press'); back(); home()
sh('input swipe 540 1700 540 600 200'); time.sleep(1.5); r = look('drawer')
ic = [n for n in r.iter('node') if n.get('class', '').endswith('TextView') and n.get('long-clickable') == 'true' and label(n)]
if ic: tapb(box(ic[-1]), 900); look('drawer icon long press'); back(); home(); sh('input swipe 540 1700 540 600 200'); time.sleep(1.5)
sh('input swipe 900 1400 150 1400 150'); time.sleep(1); look('drawer swiped left'); 
for w in ('more options', 'menu'):
    b = find(dump(), w)
    if b is not None: tap(b); look('drawer menu'); back()
home()
queue, seen = [([], 'Settings')], {'Settings'}
while queue and time.time() - T0 < LIMIT:
    path, name = queue.pop(0); go(path); here = title(dump()); shot('p_' + re.sub(r'\W+', '_', name)); T, R = scan()
    say(f'\n######## PAGE {name}   path={path}'); [say('  |', repr(t)) for t in T]
    go(path)
    for (row, k, ck) in R:
        if time.time() - T0 > LIMIT: say('OUT OF TIME'); break
        if SKIP.match(row.split(' / ')[0]) or SKIP.match(row): continue
        hit = reach(row, k)
        if not hit: go(path); hit = reach(row, k)
        if not hit: say('  - not found again:', row); continue
        before = dump(); tapb(hit[1]); after = dump(); f = focus(); t = title(after); A, B = texts(before), texts(after)
        if any('Upgrade to Nova Launcher Prime' in x for x in B): say('  *', row, '=> LOCKED (Prime)'); back()
        elif 'Pop-Up' in f or 'PopupWindow' in f: say('  *', row, '=> MENU', B); back()
        elif N not in f: say('  *', row, '=> OPENS', f[-90:]); go(path)
        elif t not in ('?', here) and 'Back' in B:
            say('  *', row, '=> PAGE', t)
            if t not in seen: seen.add(t); queue.append((path + [row], t))
            back()
        else:
            h2 = next((q for q in rows(after) if q[0].split(' / ')[0] == row.split(' / ')[0]), None)
            if h2 and h2[2] is not None and h2[2] != hit[2]:
                say('  *', row, f'=> SWITCH was {hit[2]}; now shows {[x for x in B if x not in A]}'); tapb(h2[1])
            elif A == B: say('  *', row, '=> nothing visible')
            else:
                shot('d_' + re.sub(r'\W+', '_', name + '_' + row)[:70]); opts = B[:]
                b0 = box(next(after.iter('node')))
                for _ in range(4):
                    sh(f'input swipe {(b0[0]+b0[2])//2} {b0[1]+(b0[3]-b0[1])*7//10} {(b0[0]+b0[2])//2} {b0[1]+(b0[3]-b0[1])*3//10} 500'); time.sleep(.5); m = dump(); new = [x for x in texts(m) if x not in opts]
                    if not new: break
                    opts += new
                say('  *', row, '=> DIALOG', opts, 'checked:', [q[0] for q in rows(after) if q[2] == 'true']); back()
        if title(dump()) != here: go(path)
say('pages left', [q[1] for q in queue], 'minutes', round((time.time() - T0) / 60, 1))
