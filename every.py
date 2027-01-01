"""Everything that the walk through Nova's settings left out: buttons without a name, rows that were skipped, and pages that could not be reached.
What was tried before is in tried.json."""
import json
src = open('nine.py').read().split("\nbegin(); save('start')"); head, tail = src[0], "begin(); save('start')" + src[1]
OPEN_ONLY = r"(?i).*(erase|contact support|thanks|discord|twitter|purchase|upgrade|sign.in|rate |share nova|nova agents|ai widgets|describe |manage subscription|faq|send code|nova plus|create|build a widget|more options|search settings|default launcher|restart).*"
# Rows that lead to somebody else, or that would buy, send or make something, are only opened and looked at.
mark = "            opts = [x for x in row_list(r)"; assert head.count(mark) == 1
head = head.replace(mark, """            if OPENS.fullmatch(t) or OPENS.fullmatch(whole):
                say('  *', t, '=> ONLY OPENED', title(r)); scan(f'{name}, {t}, opened'); d.press('back'); dirty = True; continue
""" + mark)
exec(head)
OPENS = re.compile(OPEN_ONLY, re.S); done |= {tuple(x) for x in json.load(open('tried.json'))}
class SKIP:
    fullmatch = staticmethod(lambda x: re.fullmatch('(?i)back|navigate up|clear query|decrease|increase', x) or (PATH[:1] != ['TAB Style'] and re.fullmatch('(?i)themes( / .*)?|settings|style', x)))
_rows = common.row_list; MANY = 4
def row_list(r):
    """As before, and what has no name of its own is called after what stands above it or beside it."""
    out = []; ns = mine(r); T = [(box(n), label(n)) for n in ns if label(n) and label(n) != 'Settings' and box(n)[3] > box(n)[1]]; count = {}
    for x in _rows(r):
        if x[0] == 'Settings':
            y = (x[2][1] + x[2][3]) // 2; near = [t for b, t in T if b[1] - 20 <= y <= b[3] + 20 and b[2] <= x[2][0] + 20]
            if near: x = ('GEAR ' + near[0], 'GEAR ' + near[0], x[2], x[3])
        out.append(x)
    for n in ns:
        if n.get('clickable') != 'true' or 'EditText' in n.get('class', ''): continue
        b = box(n)
        if b[3] - b[1] < 30 or b[2] - b[0] < 30 or b[1] < 280 or b[3] - b[1] > H * .6: continue
        if any(t[0] >= b[0] and t[1] >= b[1] and t[2] <= b[2] and t[3] <= b[3] for t, _ in T) or any(x[2] == b for x in out): continue
        near = [(t, w) for t, w in T if 0 <= b[1] - t[3] < 110 and t[1] > 280] or [(t, w) for t, w in T if t[1] - 30 <= (b[1] + b[3]) // 2 <= t[3] + 30]
        if not near: continue
        w = near[-1][1][:40]; count[w] = count.get(w, 0) + 1; name = f'UNNAMED {count[w]} by {w}'
        if count[w] <= MANY: out.append((name, name, b, n.get('checked') if n.get('checkable') == 'true' else None))
    return out
common.row_list = row_list; _at = at
def at(path):
    """Nova's settings sometimes stay where they were. Then from the start."""
    if _at(path): return True
    sh(f'am force-stop {N}'); d.press('home'); time.sleep(3); return _at(path)
_look = look
def look():
    out = _look()
    if PATH[:1] in (['Cards'], ['Feed page']):
        home(); d.swipe(int(W*.1), int(H*.42), int(W*.9), int(H*.42), .12); time.sleep(2.5); out['feed'] = pic(); d.swipe(W//2, int(H*.75), W//2, int(H*.35), .3); time.sleep(1); out['feed, scrolled'] = pic(); d.press('home')
    return out
_page = page
def page(path, *a, **k):
    if path and re.match('Nova Search|to go|Paste', path[-1]): return # what somebody searched for
    return _page(path, *a, **k)
exec(tail)
