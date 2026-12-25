from common import *
# After the screen was turned under a home screen that stays upright, no tap did anything any more. Whose fault is it?
begin(); keep(); END = time.time() + 40 * 60; bad = 0
def opens(how):
    """Does a tap on "Label color" open its dialog?"""
    page('drawer_names'); time.sleep(.6); n = find('Label color')
    if n is None: return 'no row: ' + focus()
    how(*mid(box(n))); time.sleep(1.3); r = any(rid(n) == 'button1' for n in mine(tree())); d.press('back'); time.sleep(.4); return r
def tool(x, y): d.click(x, y)
def android(x, y): sh(f'input tap {x} {y}')
def dump(i):
    for name, c in dict(input='dumpsys input', windows='dumpsys window windows', displays='dumpsys window displays', activities='dumpsys activity activities').items(): open(f'out/{name}_{i}.txt', 'w').write(sh(c, t=60))
    open(f'out/log_{i}.txt', 'w').write('\n'.join(x for x in adb('logcat', '-d', '-v', 'time', t=90).splitlines() if re.search(r'[Ii]nput|[Rr]otat|WindowManager|miralauncher|[Oo]rientation|FATAL|ANR', x))[-400000:])
say('before', opens(tool), opens(android))
def turned(first):
    if first: SEE['landscape']()
    stop(); SEE['landscape']()
def turned_upright_app(first): SEE['landscape'](); time.sleep(1)
def turned_side(first): reset({'orientation': 'SENSOR'}); SEE['sidehome'](); stop(); SEE['sidehome']()
for i in range(40):
    if time.time() > END or bad >= 4: break
    f = (turned, turned, turned_upright_app, turned_side)[i % 4]
    try:
        sh('logcat -c'); reset({'drawer_cols_landscape': 8}); f(True); save(shot(), f'after {i}'); rot = sh('dumpsys window displays | grep -m3 -E "mRotation=|mCurrentRotation|mUserRotation"').replace('\n', ' ')[:200]; a, b = opens(tool), opens(android); say(i, f.__name__, 'tool', a, 'android', b, rot)
        if a is not True or b is not True:
            bad += 1; save(shot(), f'stuck {i}'); dump(i)
            for name, c in (('home and back', lambda: home()), ('screen off and on', lambda: (sh('input keyevent 223'), time.sleep(2), sh('input keyevent 224; wm dismiss-keyguard'), time.sleep(2))), ('tool started anew', lambda: (d.stop_uiautomator(), time.sleep(2), d.start_uiautomator(), time.sleep(3)))):
                c(); a, b = opens(tool), opens(android); say('   after', name, 'tool', a, 'android', b)
                if a is True and b is True: break
    except Exception: say('FAILED', i, traceback.format_exc()[-600:])
c = crashes(); say('done', c and 'CRASH ' + c)
