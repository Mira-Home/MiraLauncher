"""Nova 9, setting by setting: change one, see what it did to its page, the home screen, dock, drawer, menu, folder and search, put everything back, change the next.
A setting that only appears once another is on is followed from there."""
import html, hashlib
from common import *
import common
subprocess.run(['adb', 'root']); time.sleep(5); subprocess.run(['adb', 'wait-for-device']); sh('setenforce 0')
D = f'/data/data/{N}'; KEEP = '/data/local/tmp/keep'; LIMIT = 165 * 60
where, share, prep = PART.split('|') + ['0/1', ''][PART.count('|'):]; PATH = [p for p in where.split(' > ') if p]; turn, parts = map(int, share.split('/')); PREP = [p.split('=') for p in prep.split(';') if p]
sh(f'mkdir -p {KEEP}'); states = {}; shown = {}; now_state = None; dirty = True
NOISE = re.compile('timestamp|millis|session|user_tier|^id$|screen_shown|advertisingId|fcm|crash|etag|promo|cacheTS|sendId|backoff|retrack|firebase|^last_'); own = set() # what changes by itself
def prefs():
    out = {}
    for m in re.finditer(r'<(boolean|int|long|float|string|set) name="([^"]+)"(?: value="([^"]*)"\s*/>|\s*/>|>(.*?)</\1>)', sh(f'cat {D}/shared_prefs/*.xml'), re.S):
        out[m[2]] = html.unescape(m[3] if m[3] is not None else m[4] or '')
    return {k: v for k, v in out.items() if not NOISE.search(k) and k not in own} | {'FILE ' + l.split()[1].replace(D, ''): l.split()[0][:8] for l in sh(f'find {D}/files {D}/no_backup -type f -size -200k 2>/dev/null | xargs md5sum').splitlines() if len(l.split()) == 2 and not NOISE.search(l) and 'FILE ' + l.split()[1].replace(D, '') not in own}
def differ_prefs(a, b): return {k: (a.get(k, '-')[:80], b.get(k, '-')[:80]) for k in sorted({*a, *b}) if a.get(k) != b.get(k)}
def save(name):
    d.press('home'); time.sleep(1.5); sh(f'rm -rf {KEEP}/{name}; mkdir {KEEP}/{name}; for x in shared_prefs databases files; do cp -a {D}/$x {KEEP}/{name}/; done'); states[name] = prefs()
def restore(name):
    """Exactly as it was. Android starts a home app again at once, so see whether that one wrote anything in between."""
    global now_state, dirty
    if now_state == name and not dirty: return
    for _ in range(3):
        sh(f'for x in shared_prefs databases files; do rm -rf {D}/new_$x; cp -a {KEEP}/{name}/$x {D}/new_$x; done; am force-stop {N}; for x in shared_prefs databases files; do rm -rf {D}/$x; mv {D}/new_$x {D}/$x; done; am force-stop {N}; sleep 1; am start -a android.intent.action.MAIN -c android.intent.category.HOME')
        time.sleep(3); bad = differ_prefs(states[name], prefs())
        if not bad: break
    else: say('  not quite as it was', bad)
    now_state, dirty = name, False
VALUE = re.compile(r'[-\d.,]+ ?(%|dp|sp|°|x)?')
SKIP = re.compile(r'(?i).*(force landscape|reset|erase|contact support|thanks|discord|twitter|default launcher|purchase|upgrade|sign in|rate |share nova|restart|nova agents|ai widgets|quick actions|manage subscription|help improve|usage reporting|data & privacy|faq|send code).*|back|navigate up|more options|clear query|decrease|increase|search settings|dismiss')
ALSO = re.compile('(?i)themes( / .*)?|settings|style' + ('|icon style( / .*)?' if PATH == ['Look & feel'] else '')); _S = SKIP
class SKIP:
    fullmatch = staticmethod(lambda x: _S.fullmatch(x) or ALSO.fullmatch(x))
def title(r):
    T = texts(r)
    for k in ('Back', 'Navigate up'):
        if k in T[:-1]: return T[T.index(k) + 1]
    return T[0] if T else ''
def down(): d.swipe(W//2, int(H*.76), W//2, int(H*.40), .35); time.sleep(.6)
def scan(name=None):
    """Everything on this page, from top to bottom: rows, sliders and words."""
    rows, slides, words, last = [], [], [], None
    for k in range(20):
        r = tree(); t = texts(r)
        for x in row_list(r):
            if x[2][1] > 60 and not VALUE.fullmatch(x[0]) and not SKIP.fullmatch(x[1]) and x[0] not in [y[0] for y in rows]: rows.append(x)
        for n in r.iter('node'):
            if 'SeekBar' in n.get('class', ''):
                b = box(n); near = [label(m) for m in mine(r) if label(m) and box(m)[3] <= b[3] + 10 and box(m)[1] >= b[1] - 220 and not VALUE.fullmatch(label(m)) and label(m) not in ('Decrease', 'Increase')]
                if near and near[-1] not in slides: slides.append(near[-1])
        words += [w for w in t if w not in words]
        if t == last: break
        if name: record(f'{name} screen {k}', wait=0)
        last = t; down()
    return rows, slides, words
def at(path): return bool(go(path))
def seek(name, slide=False):
    old = None
    for _ in range(20):
        r = tree()
        if slide:
            for n in r.iter('node'):
                if 'SeekBar' in n.get('class', '') and box(n)[3] < H - 130:
                    b = box(n)
                    if any(label(m) == name and box(m)[3] <= b[3] + 10 and box(m)[1] >= b[1] - 220 for m in mine(r)): return b
        else:
            b = see(name, r)
            if b: return b
        t = texts(r)
        if t == old: return None if slide else see(name, r, 40)
        old = t; down()
    return None
def folder_at(): return next((mid(box(n)) for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()), None)
VIEWS = ['home', 'home, next page', 'drawer', 'drawer, scrolled', 'drawer, swiped aside', 'menu', 'folder', 'search']
def quiet():
    """The drawer can open with the keyboard, and a swipe across that would type."""
    if 'mInputShown=true' in sh('dumpsys input_method | grep mInputShown'): d.press('back'); time.sleep(.7)
def look():
    out = {}
    home(); out['home'] = pic(); f = folder_at()
    d.swipe(int(W*.85), int(H*.4), int(W*.15), int(H*.4), .1); time.sleep(1); out['home, next page'] = pic()
    drawer(); out['drawer'] = pic(); quiet(); d.swipe(W//2, int(H*.75), W//2, int(H*.4), .3); time.sleep(.9); out['drawer, scrolled'] = pic()
    drawer(); quiet(); d.swipe(int(W*.85), int(H*.5), int(W*.15), int(H*.5), .1); time.sleep(1); out['drawer, swiped aside'] = pic()
    home(); n = next((n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) in ('Phone', 'Messages', 'Chrome', 'Gmail')), None)
    if n is not None: d.long_click(*mid(box(n)), .9); time.sleep(1); out['menu'] = pic()
    home()
    if f: d.click(*f); time.sleep(1.1); out['folder'] = pic(); home()
    if PATH[:1] == ['Search']: sh(f'am start -a android.intent.action.SEARCH_LONG_PRESS'); drawer(); tap('Search apps|Search'); d.send_keys('cal', clear=True); time.sleep(1.5); out['search'] = pic(); d.press('back'); home()
    if PATH[:1] == ['Gestures & inputs']: home(); d.swipe(W//2, int(H*.3), W//2, int(H*.7), .12); time.sleep(1.5); out['swipe down'] = pic(); say('     swipe down leads to', focus(), texts(tree())[:8]); d.press('back'); d.press('home')
    return out
def differ(a, b):
    a = a.crop((0, 34, a.width, a.height)); b = b.crop((0, 34, b.width, b.height))
    if a.size != b.size: return 100.
    h = ImageChops.difference(a, b).convert('L').point(lambda v: 255 if v > 24 else 0).histogram(); return round(100. * h[255] / (a.width * a.height), 1)
bases = {}
def after(name, path, state, words, old):
    """What did that do? To the files, to its page, and to everything else."""
    global dirty; dirty = True
    time.sleep(.5); stored = differ_prefs(old, prefs())
    fresh, w, slides = [], words, []
    if at(path): fresh, slides, w = scan()
    plus = [x for x in w if x not in words]; minus = [x for x in words if x not in w]; say('     page +', plus[:14], '-', minus[:14])
    seen = look(); base = bases[state]; D = {k: differ(base[k], seen[k]) for k in base if k in seen}; D |= {k: 'gone' for k in base if k not in seen} | {k: 'new' for k in seen if k not in base}
    later = differ_prefs(old, prefs()); say('     stored', stored or 'nothing', '' if later == stored else f'and when it was left {later}')
    say('     changed %', {k: v for k, v in D.items() if v == 'gone' or v == 'new' or v > .3} or 'nothing on these screens')
    pairs = [(k, base.get(k), seen.get(k)) for k, v in D.items() if v == 'gone' or v == 'new' or v > .3]
    if pairs:
        common.num += 1; iw, ih = base['home'].size; sheet = Image.new('RGB', (iw * 2 * len(pairs), ih + 24), 'white'); dr = ImageDraw.Draw(sheet)
        for i, (k, a, b) in enumerate(pairs):
            for j, p in enumerate((a, b)):
                if p: sheet.paste(p, ((2 * i + j) * iw, 24))
            dr.text((2 * i * iw + 4, 12), k + ': before | after', fill='black')
        dr.text((4, 0), name, fill='black'); sheet.save(f'out/{common.num:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[-90:]}.jpg', quality=55)
    return fresh, slides
done, lists = set(), {}
def late(what):
    if time.time() - T0 > LIMIT: say('OUT OF TIME before', what); return True
    return False
def page(path, state, trail, only=None, depth=0, split=False):
    """Try each row of this page as it is in [state]. With [only], just those: they appeared with the change before."""
    global dirty
    if late(path): return
    restore(state)
    if state not in bases: bases[state] = look()
    if not at(path): return
    r = tree(); here = title(r); name = ' > '.join(p.split(' / ')[0] for p in path) + (f' [{", ".join(trail)}]' if trail else '')
    rows, slides, words = scan(name if only is None else None)
    say('\n######## PAGE', name, '| title', here); 
    for x in rows: say('  row', repr(x[1][:160]), {'true': 'ON', 'false': 'OFF', None: ''}[x[3]])
    say('  sliders', slides); known = {x[0] for x in rows}; also = {y for x in rows for y in x[1].split(' / ')[1:]} - known; pages = []
    if only is not None: rows = [x for x in rows if x[0] in only[0]]; slides = [s for s in slides if s in only[1]]
    def follow(change, got):
        """Rows that were not there before."""
        new = [x[0] for x in got[0] if x[0] not in known and x[0] not in also]; ns = [s for s in got[1] if s not in slides_all]
        new = [n for n in new if (here, n) not in done]; ns = [s for s in ns if (here, s) not in done]
        if (new or ns) and depth < 3:
            say('     NEW HERE', new, ns); child = 's' + hashlib.md5(' '.join([state, change]).encode()).hexdigest()[:8]; save(child); global_dirty()
            page(path, child, trail + [change], (new, ns), depth + 1)
    def global_dirty():
        global dirty, now_state; now_state = None; dirty = True
    slides_all = list(slides)
    for i, (t, whole, b, ck) in enumerate(rows):
        if split and i % parts != turn or (here, t) in done: continue
        if late((name, t)): return
        done.add((here, t))
        try:
            restore(state)
            if not at(path): continue
            b = seek(whole) or seek(t)
            if not b: say('  *', t, '=> not found again'); continue
            own_words = set(whole.split(' / ')); old = prefs(); d.click(*mid(b)); time.sleep(1.2); r = tree(); f = focus(); T = texts(r)
            if N not in f and 'Pop-Up' not in f: say('  *', t, '=> OPENS', f); record(f'{name}, {t}', wait=0); d.press('back'); dirty = True; continue
            opts = [x for x in row_list(r) if x[0] not in known and x[0] not in also - own_words and not SKIP.fullmatch(x[0]) and not re.fullmatch('(?i)cancel|ok|done|back|close|navigate up|decrease|increase', x[0]) and not VALUE.fullmatch(x[0])]
            me = next((x for x in row_list(r) if x[0] == t), None)
            if me and ck is not None and me[3] not in (None, ck):
                say('  *', t, '=> SWITCH, was', ck); got = after(f'{name} - {t} = {me[3]}', path, state, words, old); follow(f'{t}={me[3]}', got); continue
            if title(r) != here and 'Pop-Up' not in f and N in f:
                key = tuple(x[0] for x in row_list(r)); say('  *', t, '=> PAGE', title(r))
                if key in lists: say('     the same list as for', lists[key]); continue
                lists[key] = t; pages.append((path + [whole], state)); continue
            if not opts:
                ch = differ_prefs(old, prefs()); say('  *', t, '=> no choices;', 'stored ' + str(ch) if ch else 'nothing changed', [x for x in T if x not in words][:10]); record(f'{name}, {t}', wait=0)
                if ch: follow(t, after(f'{name} - {t}', path, state, words, old))
                continue
            record(f'{name}, {t}', wait=0); a = None; more = list(opts)
            for _ in range(6): # a longer list than fits
                d.swipe(W//2, int(H*.62), W//2, int(H*.42), .3); time.sleep(.5); q = tree(); c = texts(q)
                if c == a: break
                a = c; more += [x for x in row_list(q) if x[0] not in known and x[0] not in also - own_words and not SKIP.fullmatch(x[0]) and x[0] not in [y[0] for y in more] and not re.fullmatch('(?i)cancel|ok|done|back|close|navigate up|decrease|increase', x[0]) and not VALUE.fullmatch(x[0])]
            was = next((x[0] for x in more if x[3] == 'true'), None); say('  *', t, '=> CHOICES', [x[0] for x in more], 'was', was)
            for o in more[:16]:
                if o[0] == was: continue
                if late((name, t, o[0])): return
                restore(state)
                if not at(path): break
                b = seek(whole) or seek(t)
                if not b: break
                old = prefs(); d.click(*mid(b)); time.sleep(1.1); q = None
                for _ in range(6):
                    q = see(o[1], tree(), loose=True)
                    if q: break
                    d.swipe(W//2, int(H*.62), W//2, int(H*.42), .3); time.sleep(.5)
                if not q: say('     ', o[0], 'not found'); dirty = True; continue
                d.click(*mid(q)); time.sleep(.8); f = focus()
                if N not in f and 'Pop-Up' not in f: say('     ', o[0], '=> OPENS', f); d.press('back'); dirty = True; continue
                for ok in ('OK', 'Done', 'Apply', 'Select'):
                    if find(ok) is not None: tap(ok); time.sleep(.6); break
                say('   =', t, '=', o[0]); follow(f'{t}={o[0]}', after(f'{name} - {t} = {o[0]}', path, state, words, old))
        except Exception: say('FAILED', name, t, traceback.format_exc()[-600:]); dirty = True
    for i, s in enumerate(slides):
        if split and i % parts != turn or (here, s) in done: continue
        done.add((here, s))
        for side in ('least', 'most'):
            if late((name, s, side)): return
            try:
                restore(state)
                if not at(path): break
                b = seek(s, True)
                if not b: say('  slider lost', s); break
                old = prefs(); y = mid(b)[1]; x = b[0] + 6 if side == 'least' else b[2] - 6; d.swipe(mid(b)[0], y, x, y, .5); d.click(x, y); time.sleep(.6)
                say('  *', s, side); follow(f'{s} {side}', after(f'{name} - {s} {side}', path, state, words, old))
            except Exception: say('FAILED', name, s, traceback.format_exc()[-600:]); dirty = True
    for p, st in pages: page(p, st, trail, depth=depth)
def begin():
    """Nova past its first questions, with a folder at home and one more page, so that every setting has something to act on."""
    back_to_start(); home()
    L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
    if len(L) > 1 and not folder_at():
        L.sort(key=lambda n: box(n)[1]); drag(mid(box(L[0])), mid(box(L[1])), pause=1.2)
    home(); record('At home'); say('folder at home', folder_at()); drawer(); record('The drawer'); n = find('Calendar|Clock|Camera')
    if n is not None: d.touch.down(*mid(box(n))); time.sleep(1.2); d.touch.move(W//2, int(H*.4)); time.sleep(1.4); d.touch.move(W - 4, int(H*.4)); time.sleep(2.2); d.touch.move(W//2, int(H*.45)); time.sleep(.8); d.touch.up(W//2, int(H*.45)); time.sleep(1)
    home()
    if 'badges' in where: sh('pm grant ' + N + ' android.permission.POST_NOTIFICATIONS'); sh(f'cmd notification allow_listener {N}/com.teslacoilsw.launcher.NotificationListener')
begin(); save('start')
for _ in range(2): # what is written although nothing was changed
    was = prefs(); restore('start'); at(PATH[:1]); look(); own |= set(differ_prefs(was, prefs())); dirty = True
say('changes by itself', sorted(own)); save('start'); restore('start')
for t, o in PREP: # what has to be set for the rows of this part to be there
    if at(PATH[:1]):
        b = seek(t); old = prefs(); b and d.click(*mid(b)); time.sleep(1.2)
        if o and tap(re.escape(o)) and find('OK') is not None: tap('OK')
        time.sleep(1); say('PREPARED', t, o, differ_prefs(old, prefs()))
if PREP: save('prepared')
if PATH == ['top']: page([], 'start', [], split=True)
else: page(PATH, 'prepared' if PREP else 'start', [], split=parts > 1)
say('at last', prefs()); say('minutes', round((time.time() - T0) / 60, 1))
