"""Every settings page on its side, and everything that opens from it."""
from common import *
import re as R
PAGES = json.loads(R.search(r"'all': (\[.*?\])", open('walk.py').read(), R.S)[1].replace("'", '"'))
K, M = map(int, sys.argv[1].split(' ')[1].split('/')); LIMIT = 80 * 60; begin()
# What makes the most rows show.
reset({'badge_style': 'COUNT', 'badge_auto_color': False, 'dock_label': True, 'drawer_cards': True, 'landscape_grid': True, 'landscape_rows': 4, 'landscape_cols': 7, 'icon_shape': 'CUSTOM', 'orientation': 'SENSOR'})
def turn(): d.set_orientation('l'); time.sleep(1.5)
def rows(r):
    L = next((n for n in mine(r) if rid(n) == 'recycler_view'), None); out = []
    if L is None: return out
    for n in L:
        t = next((x.get('text') for x in n.iter('node') if rid(x) == 'title'), ''); k = any(x.get('checkable') == 'true' or rid(x) == 'seekbar' for x in n.iter('node'))
        if t and not k and any(x.get('clickable') == 'true' for x in n.iter('node')): out.append((t, box(n)))
    return out
def cut(r, w, h):
    """Words that reach out of the screen."""
    return [(label(n)[:40], box(n)) for n in mine(r) if n.get('text') and (box(n)[0] < 0 or box(n)[2] > w or box(n)[3] > h) and box(n)[2] > box(n)[0]]
turn(); say('the screen', d.window_size())
for i, p in enumerate(PAGES):
    if i % M != K - 1: continue
    if time.time() - T0 > LIMIT: say('OUT OF TIME at', p); break
    try:
        at = 0; old = None; done = set()
        for q in range(30):
            page(p, at); w, h = d.window_size()
            if w < h: turn(); page(p, at); w, h = d.window_size()
            x = shot(); r = tree()
            if old is not None and differ(old, x) < .001: break
            old = x; save(x, f'side {p} {q:02d}'); c = cut(r, w, h)
            if c: say(p, q, 'cut off', c)
            L = rows(r); say(p, q, w, h, [t for t, _ in L])
            for t, b in L:
                if t in done or b[3] > h * .97 or b[3] - b[1] < 40 or R.search('restart|uninstall|reset|create backup|copy|save report|test notif', t, R.I): continue
                done.add(t); page(p, at); d.click(*mid(b)); time.sleep(1.2); y = shot(); r2 = tree(); f = focus()
                if 'SettingsActivity' in f and not [n for n in mine(r2) if rid(n) in ('button1', 'button2', 'select_dialog_listview')]: continue # another page, which has its turn
                save(y, f'side {p} opens {t}'); c = cut(r2, *d.window_size())
                if c: say(p, t, 'cut off', c)
                ok = [n for n in mine(r2) if rid(n) in ('button1', 'button2')]
                say('  ', t, f.split('/')[-1], [(label(n), box(n)) for n in ok])
                d.press('back'); time.sleep(.4)
            at += max(1, len([n for n in L if n[1][3] < h * .97]) or 1)
    except Exception: say('FAILED', p, traceback.format_exc()[-700:])
    c = crashes()
    if c: say(p, 'CRASH', c)
d.set_orientation('n'); say('minutes', round((time.time() - T0) / 60, 1))
