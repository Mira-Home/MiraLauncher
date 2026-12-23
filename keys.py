"""Which stored setting belongs to which switch: Nova's settings are read from its own files, before and after each tap."""
from common import *
import html
D = f'/data/data/{N}'
subprocess.run(['adb', 'root']); time.sleep(4); d.click  # the connection comes back by itself
def prefs():
    time.sleep(.7); out = {}
    for m in re.finditer(r'<(boolean|int|long|float|string|set) name="([^"]+)"(?: value="([^"]*)"\s*/>|\s*/>|>(.*?)</\1>)', sh(f'cat {D}/shared_prefs/*.xml'), re.S):
        out[m[2]] = html.unescape(m[3] if m[3] is not None else m[4] or '')
    return out
NOISE = re.compile('last_|_count$|timestamp|millis|analytics|session')
def diff(what, a):
    b = prefs(); c = {k: (a.get(k, '(not there)'), b.get(k, '(gone)')) for k in {*a, *b} if a.get(k) != b.get(k) and not NOISE.search(k)}
    say('KEY', what, '=>', c if c else 'nothing stored'); return b
SKIP = re.compile(r'(?i)back|navigate up|more options|clear query|.*(reset|erase|contact support|thanks|discord|default launcher|purchase|upgrade|sign in|rate |share nova|restart).*')
def quiet(r): return [x for x in row_list(r) if not SKIP.fullmatch(x[1])]
def crawl(path, depth=0):
    if not go(path): return
    rows, last = [], None
    for _ in range(16):
        r = tree(); t = texts(r)
        if t == last: break
        for x in quiet(r):
            if x[1] not in [s[1] for s in rows] and x[2][1] > 60 and x[0] not in ('Decrease', 'Increase', 'Settings', 'Style') and x[1] not in path: rows.append(x)
        last = t; d.swipe(W//2, int(H*.75), W//2, int(H*.42), .4); time.sleep(.6)
    say('\nPAGE', path, [x[1] for x in rows]); known = {x[1] for x in rows}; names = {x[0] for x in rows}; pages = []
    for name, whole, _, ck in rows:
        if time.time() - T0 > LIMIT: say('OUT OF TIME before', whole); continue
        try:
            a = prefs()
            if not go(path + [whole]): continue
            r = tree()
            if N not in focus(): say('OPENS', whole, focus()); d.press('back'); continue
            if ck is not None: b = diff(f'{path} {whole} was {ck}', a); go(path + [whole]); continue
            new = [x for x in quiet(r) if x[0] not in names]
            if not new: diff(f'{path} {whole}', a); continue
            if len([x for x in new if x[3] is not None]) == 0 and find('Back|Navigate up', r) is not None and len(new) > 1: pages.append(path + [whole]); say('PAGE BELOW', whole); continue
            say('CHOICES', whole, [x[1] for x in new])
            for o in new[:9]:
                if re.fullmatch('(?i)cancel|ok|done', o[0]): continue
                a = prefs()
                if not go(path + [whole, o[1]]): continue
                for ok in ('OK', 'Done', 'Apply', 'Select'):
                    if find(ok) is not None: tap(ok); time.sleep(.5)
                diff(f'{path} {whole} = {o[1]}', a)
        except Exception: say('FAILED', whole, traceback.format_exc()[-400:])
    if depth < 1:
        for p in pages: crawl(p, depth + 1)
back_to_start(); say('at first', prefs()); say('files', sh(f'find {D} -type f | grep -v -i cache | head -60'))
crawl(PART.split(' > ')); say('at last', prefs()); say('minutes', round((time.time() - T0) / 60, 1))
