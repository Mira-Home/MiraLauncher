"""The same tour for Nova and Mira, upright and on the side. The script that starts it brings the launcher's own ways: see TOUR."""
import time, re
def run(K, sizes, d, say, record, find, tree, mine, label, box, mid, home, restart, put, VARIANTS, big, small_folder, settings, PART):
    def wh(): return d.window_size()
    def turn(side):
        d.set_orientation('l' if side else 'n'); time.sleep(3); w, h = wh(); say('turned', side, 'screen is', w, h, 'WIDE' if w > h else 'TALL'); return (w > h) == side
    def swipe(x0, y0, x1, y1, t=.12): w, h = wh(); d.swipe(int(w * x0), int(h * y0), int(w * x1), int(h * y1), t); time.sleep(1.2)
    def up(): home(); swipe(.5, .62, .5, .15)
    def icons(r): return [n for n in mine(r) if n.get('long-clickable') == 'true' and label(n) and n.get('class', '').split('.')[-1] in ('TextView', 'View', 'FrameLayout', 'ViewGroup')]
    def named(t): home(); return find(re.escape(t))
    def safe(name, f):
        try: f()
        except Exception as e: say('FAILED', name, repr(e)[:300])
    def look(tag, full=True):
        def a(): home(); record(tag + ' home', wait=1.2)
        def b(): home(); swipe(.7, .4, .1, .4); record(tag + ' page 2'); home(); swipe(.9, .4, .1, .4); record(tag + ' page 2 from the edge')
        def c(): up(); record(tag + ' drawer')
        def e(): up(); swipe(.5, .8, .5, .25, .3); record(tag + ' drawer scrolled')
        def f():
            n = named(big); d.click(*mid(box(n))) if n is not None else say('no folder'); record(tag + ' big folder', wait=1.5); swipe(.5, .6, .5, .3, .3); record(tag + ' big folder scrolled')
        def g(): n = named(small_folder); d.click(*mid(box(n))) if n is not None else say('no folder'); record(tag + ' small folder', wait=1.5)
        for n, x in (('home', a), ('page 2', b), ('drawer', c), ('scrolled', e), ('big', f), ('small', g)): safe(tag + n, x)
        if not full: return
        def h():
            home(); L = icons(tree()); say('at home', [(label(n), n.get('bounds')) for n in L])
            for i, n in enumerate((L[0], L[-1], L[len(L) // 2])): home(); d.long_click(*mid(box(n)), .9); record(f'{tag} hold {label(n)}', wait=1.2); d.press('back')
        def i():
            up(); L = [n for n in icons(tree()) if box(n)[1] > wh()[1] * .2]
            if L: d.long_click(*mid(box(L[0])), .9); record(tag + ' drawer, hold an app', wait=1.2); d.press('back')
        def j(): home(); w, h = wh(); d.long_click(int(w * .5), int(h * .66), .9); record(tag + ' hold an empty spot', wait=2)
        def k(): home(); d(packageName=K, className='android.widget.FrameLayout').pinch_in(80, 30); record(tag + ' pinch in', wait=2)
        def l(): up(); n = find('search.*'); d.click(*mid(box(n))) if n is not None else None; time.sleep(1.5); d.shell('input text c'); record(tag + ' search c', wait=2); d.press('back'); record(tag + ' search c, keyboard away'); d.press('back')
        def m():
            home(); L = icons(tree()); w, h = wh(); a = mid(box(L[1])); b = (int(w * .5), int(h * .66)); d.touch.down(*a); time.sleep(.9)
            for q in range(1, 13): d.touch.move(a[0] + (b[0] - a[0]) * q // 12, a[1] + (b[1] - a[1]) * q // 12); time.sleep(.05)
            time.sleep(.8); record(tag + ' dragging', wait=0); d.touch.up(*a); time.sleep(1)
        def o(): home(); turned = wh(); swipe(.5, .2, .5, .7); record(tag + ' swipe down')
        def p(): settings(); record(tag + ' settings', wait=2.5); swipe(.5, .8, .5, .3, .3); record(tag + ' settings scrolled')
        def u(): n = named(big); d.click(*mid(box(n))); time.sleep(1); turn(tag == 'upright'); record(tag + ' big folder open, then turned', wait=1.5); turn(tag != 'upright')
        def v(): up(); turn(tag == 'upright'); record(tag + ' drawer open, then turned', wait=1.5); turn(tag != 'upright')
        for n, x in (('hold', h), ('drawer hold', i), ('empty', j), ('pinch', k), ('search', l), ('drag', m), ('down', o), ('settings', p), ('folder turned', u), ('drawer turned', v)): safe(tag + n, x); d.press('back') if n in ('search', 'settings') else None
    if PART == 'tour':
        turn(False); look('upright'); turn(True); look('side')
    else:
        for name, change in VARIANTS.items():
            safe(name, lambda: put(change)); turn(True); look(name, full=False); turn(False); home(); record(name + ' upright home')
