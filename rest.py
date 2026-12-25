"""Every switch and box on every page, tapped where it is, with what Nova's own files then hold. Quicker than keys.py, and it misses none further down."""
import html
from common import *
D = f'/data/data/{N}'; subprocess.run(['adb', 'root']); time.sleep(5)
part, parts = map(int, PART.split('/')); LIMIT = 50 * 60
def prefs():
    time.sleep(.8); out = {}
    for m in re.finditer(r'<(boolean|int|long|float|string|set) name="([^"]+)"(?: value="([^"]*)"\s*/>|\s*/>|>(.*?)</\1>)', sh(f'cat {D}/shared_prefs/{N}_preferences.xml'), re.S):
        out[m[2]] = html.unescape(m[3] if m[3] is not None else m[4] or '')
    return out
NOISE = re.compile('last|_count$|timestamp|millis|session|_time$|agent|user_tier|^id$|screen_shown|advertisingId')
SKIP = re.compile(r'(?i).*(reset|erase|contact support|thanks|discord|default launcher|purchase|upgrade|sign in|rate |share nova|restart|system settings|accessibility|connect ).*')
def diff(what, a):
    b = prefs(); c = {k: (a.get(k, '-'), b.get(k, '-')) for k in {*a, *b} if a.get(k) != b.get(k) and not NOISE.search(k)}
    say('KEY', what, '=>', c or 'nothing stored'); return b
def boxes(r):
    """Each thing that can be on or off, with the words of its row and, in a table, of its column."""
    ns = mine(r); T = [(box(n), label(n)) for n in ns if label(n)]; out = []
    for n in ns:
        if n.get('checkable') != 'true': continue
        b = box(n)
        if b[3] <= b[1] or b[1] < 120 or b[3] > H - 60: continue
        own = label(n); y = (b[1] + b[3]) / 2; row = [t for bb, t in T if bb[1] - 20 <= y <= bb[3] + 20 and t != own]
        up = max([bb for bb, t in T if bb[3] <= b[1]], key=lambda q: q[3], default=None); near = [t for bb, t in T if up and bb == up]
        out.append((own or ' / '.join(row[:2]) or ' / '.join(near), b, n.get('checked')))
    return out
def title(r): return tuple(label(n) for n in mine(r) if label(n))[:2]
def page(path, depth):
    if time.time() - T0 > LIMIT: return say('OUT OF TIME before', path)
    if not go(path): return
    record(' > '.join(path) or 'settings', wait=.3); done, below, last = set(), [], None; a = prefs()
    for _ in range(18):
        r = tree(); t = texts(r)
        if t == last: break
        for name, b, on in boxes(r):
            if name in done or SKIP.fullmatch(name): continue
            done.add(name); head = title(r); d.click(*mid(b)); time.sleep(.5)
            a = diff(f'{path} {name} was {on}', a)
            now = tree()
            if title(now) != head:
                record(f'after {name}', now, wait=0)
                for ok in ('OK', 'Allow', 'Continue', 'Cancel', 'Not now'):
                    if find(ok, now) is not None: tap(ok); break
                if title(tree()) != head: d.press('back'); time.sleep(.8)
                a = diff(f'{path} {name}, answered', a)
        for x in row_list(tree()):
            if x[3] is None and x[1] not in below and x[2][1] > 120 and x[0] not in ('Decrease', 'Increase', 'Back', 'Navigate up', 'Settings', 'Style', 'More options') and not SKIP.fullmatch(x[1]) and not re.fullmatch(r'[\d.]+(%|dp|°)?', x[0]): below.append(x[1])
        last = t; d.swipe(W//2, int(H*.75), W//2, int(H*.45), .4); time.sleep(.7)
    say('PAGE', path, sorted(done), 'BELOW', below)
    for x in below if depth < 2 else []:
        if time.time() - T0 > LIMIT: return say('OUT OF TIME before', path, x)
        try:
            if not go(path + [x]) or N not in focus(): continue
            if boxes(tree()) and x not in path: page(path + [x], depth + 1)
        except Exception: say('FAILED', path, x, traceback.format_exc()[-300:])
back_to_start()
sh(f'am start --activity-clear-task -n {N}/.preferences.SettingsActivity'); time.sleep(2)
P = [['Home screen'], ['Home screen', 'Dock'], ['App drawer'], ['Folders'], ['Look & feel'], ['Look & feel', 'Popup menu'], ['Night mode'], ['Gestures & inputs'], ['Search'], ['Notification badges']]
for i, p in enumerate(P):
    if i % parts == part: page(p, 0 if len(p) == 1 and p != ['Look & feel'] else 1)
say('at last', prefs()); say('minutes', round((time.time() - T0) / 60, 1))
