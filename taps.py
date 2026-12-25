import sys; sys.argv = ['walk.py', 'none']
exec(open('walk.py').read().split('\nfor p in PAGES')[0])
# Do the buttons and the value of a slider answer to every tap?
for wait in (.6, 2.5):
    for p, t in [('drawer_grid', 'Columns'), ('drawer_grid', 'Columns in landscape'), ('drawer_grid', 'Rows in landscape'), ('home_grid', 'Columns')]:
        try:
            reset({}); G = [g for g in listing(p) if g['title'] == t]; g = G[0]; res = []
            for i in range(6):
                x = reach(p, g); time.sleep(wait); old = prefs(); say('      ', [(m.get('class', '').split('.')[-1], m.get('content-desc'), box(m)) for m in x['node'].iter('node')]) if i == 0 else None; n = [n for n in x['node'].iter('node') if n.get('class', '').endswith('ImageView')][-1]; tap(n); time.sleep(.9); new = prefs()
                ch = {k: new.get(k) for k in {*old, *new} if old.get(k) != new.get(k)}; y = next((y for y in rows(tree()) if y['title'] == t), None)
                r = [list(ch.values()) or 'NOTHING', box(n), y and y['value']]
                if not ch: save(shot(), f'missed {p} {t} {i} {wait}')
                v = next(n for n in x['node'].iter('node') if rid(n) == 'seekbar_value'); tap(v); time.sleep(.9); r.append(any(rid(m) == 'alertTitle' for m in mine(tree())))
                if not r[-1]: save(shot(), f'no dialog {p} {t} {i} {wait}')
                d.press('back'); time.sleep(.4); d.press('back'); time.sleep(.4); res.append(r)
            say(wait, p, t, 'at', g['at']); [say('   ', r) for r in res]
        except Exception: say('FAILED', p, t, traceback.format_exc()[-600:])
say('done')
