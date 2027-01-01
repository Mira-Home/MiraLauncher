"""What the walk could not tell apart or find again: switches with the same words on one page, and buttons without a name.
Each is tapped where it is seen, a number of steps down from the top of its page, so nothing has to be looked up by name."""
import re
src = open('nine.py').read().split("\nbegin(); save('start')")[0]; exec(src)
ev = open('every.py').read(); MANY = 4; exec(ev[ev.index("_rows = common.row_list"):ev.index("_at = at")]) # gears named after what they belong to
PATH = ['Cards']; LIMIT = common.LIMIT = 100 * 60
PAGES = {'2': [['Cards', 'GEAR Media controls']], '0': [['Cards', 'GEAR Media controls'], ['Home screen', 'Dock'], ['Folders', 'Folder icon appearance'], ['Folders'], ['Integrations']],
         '1': [['Home screen'], ['Home screen', 'GEAR Search bar placement'], ['Search'], ['App drawer']]}[PART.split(':')[1]]
def spots(r):
    """Buttons with no words in them, and rows whose words are there more than once. Named after what stands above."""
    ns = mine(r); T = [(box(n), label(n)) for n in ns if label(n) and box(n)[3] > box(n)[1]]; out = []; L = []
    for n in ns:
        if n.get('clickable') != 'true' and n.get('checkable') != 'true': continue
        b = box(n)
        if b[1] < 280 or b[3] > H - 150 or b[3] - b[1] < 30 or b[3] - b[1] > H * .6 or 'EditText' in n.get('class', '') or any(x[0] == b for x in L): continue
        inside = [t for t, in [(t,) for c, t in T if c[0] >= b[0] and c[1] >= b[1] and c[2] <= b[2] and c[3] <= b[3]]]
        beside = [t for c, t in T if c[1] - 30 <= (b[1] + b[3]) // 2 <= c[3] + 30 and not (c[0] >= b[0] and c[2] <= b[2])]
        above = [t for c, t in sorted(T) if c[3] <= b[1] + 5]; above = [t for c, t in sorted(T, key=lambda z: z[0][3]) if c[3] <= b[1] + 5][-2:]
        L.append((b, inside, beside, above))
    names = [x[1][0] for x in L if x[1]]
    for b, inside, beside, above in L:
        if not inside or names.count(inside[0]) > 1: out.append((b, f'{(inside or ["no words"])[0]!r} beside {beside[:2]} below {above}'))
    return out
begin(); save('start')
for _ in range(2):
    was = prefs(); restore('start'); at(PATH[:1]); own |= set(differ_prefs(was, prefs())); dirty = True
save('start')
for path in PAGES:
    restore('start'); tried = set()
    if not at(path): continue
    say('\n######## PAGE', ' > '.join(path)); last = None
    for step_ in range(14):
        restore('start')
        if not at(path): break
        for _ in range(step_): down()
        r = tree(); t = texts(r)
        if t == last: break
        last = t; record(f'{" > ".join(path)} at {step_}', wait=0); here = title(r)
        for b, name in spots(r):
            key = (re.sub(r'below .*', '', name) if 'no words' not in name else name, b[0], name.split('below')[-1])
            if key in tried: continue
            tried.add(key)
            try:
                restore('start')
                if not at(path): continue
                for _ in range(step_): down()
                old = prefs(); d.click(*mid(b)); time.sleep(1.5); q = tree(); f = focus(); dirty = True
                say('  *', name, b[:2], '=>', 'OPENS ' + f if N not in f and 'Pop-Up' not in f else 'PAGE ' + title(q) if title(q) != here else 'here', 'new words', [x for x in texts(q) if x not in t][:14], 'stored', differ_prefs(old, prefs()))
                record(f'{" > ".join(path)} {step_} {name[:40]}', wait=0)
            except Exception: say('FAILED', name, traceback.format_exc()[-400:]); dirty = True
def themes():
    """Each theme that comes with Nova: what it offers, what it changes, and what holding it brings up."""
    for t in ('Midnight', 'Linen', 'Glass', 'Bloom', 'Mono', 'Paper'):
        def one():
            global dirty
            restore('start'); dirty = True
            if not at(['Themes']): return
            b = seek(t)
            if not b: say('  no theme', t); return
            d.long_click(*mid(b), .9); time.sleep(1.2); record(f'{t} held'); d.press('back'); time.sleep(.8)
            at(['Themes']); b = seek(t); d.click(*mid(b)); time.sleep(2.5); r = record(f'{t} opened', wait=0); say('THEME', t, [(x[1][:90], x[3]) for x in row_list(r)][:9])
            if find('Theme details') is not None: tap('Theme details'); time.sleep(1.2); record(f'{t} details'); d.press('back'); time.sleep(1)
            if find('Apply theme') is None: at(['Themes']); d.click(*mid(seek(t))); time.sleep(2.5)
            old = prefs(); tap('Apply theme'); time.sleep(6); record(f'{t} applied, at once', wait=0); say('  changed', differ_prefs(old, prefs()))
            home(); record(f'{t} home'); drawer(); record(f'{t} drawer'); at(['Themes']); record(f'{t} themes page afterwards')
            b = seek(t)
            if b: d.long_click(*mid(b), .9); time.sleep(1.2); record(f'{t} held once in use'); d.press('back')
        step(one)
if PART.endswith(':2'): themes()
say('minutes', round((time.time() - T0) / 60, 1))
