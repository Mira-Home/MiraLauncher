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
sh(f'cmd package set-home-activity {N}/.NovaLauncher'); sh('input keyevent HOME'); time.sleep(12)
# First start: skip the setup.
r = dump(); b = find(r, 'skip setup'); show(r, 'start')
if b is not None: tap(b); time.sleep(6)
r = dump(); show(r, 'home'); shot('home')

def focus():
    m = re.search(r'mCurrentFocus=Window\{\S+ \S+ (.*?)\}', sh('dumpsys window | grep mCurrentFocus')); return m.group(1) if m else ''
def inside(a, b): return a[0] >= b[0] and a[1] >= b[1] and a[2] <= b[2] and a[3] <= b[3]
def rows(r):
    """Things that can be tapped, with every text drawn inside them."""
    T = [(box(n), label(n)) for n in r.iter('node') if label(n)]; out = []
    for n in r.iter('node'):
        if n.get('clickable') != 'true' and n.get('checkable') != 'true': continue
        b = box(n)
        if b[3] - b[1] < 20: continue
        t = [x for bb, x in T if inside(bb, b)]
        ck = [c.get('checked') for c in r.iter('node') if c.get('checkable') == 'true' and inside(box(c), b)]
        if t: out.append((t[0], t[1:], b, ck[0] if ck else None))
    return out
def scroller(r): return next((n for n in r.iter('node') if n.get('scrollable') == 'true'), None)
def scroll(r):
    n = scroller(r)
    if n is None: return False
    b = box(n); x = b[0] + 12; h = b[3] - b[1]
    sh(f'input swipe {x} {b[1] + int(h*.8)} {x} {b[1] + int(h*.25)} 700'); time.sleep(.8); return True
def key(r): return tuple(texts(r))
NEVER = re.compile(r'navigate up|back|search|restart|reset|restore|erase|delete|clear|upgrade|buy|purchase|unlock|more options|help|contact|rate|share|backup', re.I)
seen_pages = {}
def restart(path):
    sh('am force-stop com.android.chrome'); sh(f'am start --activity-clear-task -n {N}/.preferences.SettingsActivity'); time.sleep(2)
    for p in path:
        for _ in range(12):
            r = dump(); hit = next((q for q in rows(r) if q[0] == p), None)
            if hit: tapb(hit[2]); break
            if not scroll(r): return False
        else: return False
    return True
def tapb(b): sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1)
def walk(path, depth):
    name = ' > '.join(path) or 'Settings'
    if time.time() - T0 > 2900: return say('OUT OF TIME at', name)
    shot('p%03d' % len(seen_pages)); say(f'\n##{"#" * depth} {name}   (p{len(seen_pages):03d}, {focus()[-60:]})')
    done = set(); last = None
    for turn in range(14):
        r = dump(); k = key(r)
        if k == last: break
        last = k
        for t in texts(r):
            if ('t', t) not in done: done.add(('t', t)); say('  ' * depth + '  |', repr(t))
        for (t, more, b, ck) in rows(r):
            if (t, tuple(more[:1])) in done or t in done: continue
            done.add((t, tuple(more[:1]))); done.add(t)
            if NEVER.search(t): say('  ' * depth + '  - skipped:', t); continue
            before = dump(); hit = next((q for q in rows(before) if q[0] == t), None)
            if not hit: say('  ' * depth + '  - gone:', t); continue
            tapb(hit[2]); after = dump(); f = focus(); pre = '  ' * depth + '  * ' + t + ' '
            if N not in f and 'PopupWindow' not in f:
                say(pre + '-> opens', f); shot('x_' + re.sub(r'\W+', '_', t)[:40]); restart(path) if path or True else 0; continue
            A, B = texts(before), texts(after)
            if key(after) == key(before):
                h2 = next((q for q in rows(after) if q[0] == t), None)
                if h2 and h2[3] != hit[3]: say(pre + f'switch, was {hit[3]}'); tapb(h2[2])
                else: say(pre + '(nothing visible)')
                continue
            common = len(set(A) & set(B)) / max(1, len(set(A)))
            h2 = next((q for q in rows(after) if q[0] == t), None)
            if h2 and common > .5 and h2[3] != hit[3]:
                say(pre + f'switch, was {hit[3]}; changes: +{[x for x in B if x not in A]} -{[x for x in A if x not in B]}'); tapb(h2[2]); continue
            n = scroller(after); full = max([box(x)[3] - box(x)[1] for x in after.iter('node')] or [0]); top = [box(x) for x in after.iter('node')][:1]
            dialog = top and (top[0][1] > 200 or top[0][3] - top[0][1] < 1700 or top[0][0] > 20)
            if dialog or 'Popup' in f:
                opts = B[:]
                for _ in range(5):
                    if not scroll(after): break
                    after = dump(); new = [x for x in texts(after) if x not in opts]
                    if not new: break
                    opts += new
                say(pre + 'DIALOG', opts, 'checked:', [q[0] for q in rows(after) if q[3] == 'true']); shot('d_' + re.sub(r'\W+', '_', name + '_' + t)[-60:])
                back()
            elif key(after) in seen_pages: say(pre + '-> same page as', seen_pages[key(after)]); back()
            elif depth < 5:
                seen_pages[key(after)] = name + ' > ' + t; walk(path + [t], depth + 1); back()
            else: back()
            now = dump()
            if t not in texts(now) and not (set(texts(now)[:1]) & set(k[:3])):
                restart(path)
                for _ in range(turn): scroll(dump())
        if not scroll(dump()): break
sh(f'am start -n {N}/.preferences.SettingsActivity'); time.sleep(4)
try: walk([], 0)
except Exception:
    import traceback; say(traceback.format_exc()); shot('error')
say('minutes', round((time.time() - T0) / 60, 1), 'pages', len(seen_pages))
