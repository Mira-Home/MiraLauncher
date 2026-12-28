"""How a large folder opens, picture by picture: opens.py "opens <n>". First as it is, then of glass."""
import sys, common
from common import *
def layout():
    apps = {}
    for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] != N and 'walk' not in m[1]: apps.setdefault(m[1] + m[2], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    clock = next(v for k, v in apps.items() if 'deskclock' in k); L = [v for v in apps.values() if v != clock][:70]; say(len(L), 'apps and', clock); items = []
    def item(c=None, container=-100, x=0, y=0, rank=0, title='', kind='ITEM', screen=0, w=1):
        i = len(items) + 1; items.append(dict(id=i, type=kind, container=container, screen=screen, x=x, y=y, w=w, h=1, rank=rank, title=title or re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize(), customTitle=True, target=f'app:{c}#-1' if c else None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=None, profile=-1, link=0)); return i
    item(kind='SEARCH_BAR', title='Search', w=5)
    for i in range(5): item(L[i % len(L)], -101, i); item(L[(i + 5) % len(L)], x=i, y=2); item(L[(i + 3) % len(L)], x=i, y=1, screen=1)
    for f in range(10):
        at = item(x=f % 5, y=4 if f < 5 else 3, screen=f // 5, title=f'Folder {f + 1}', kind='FOLDER')
        for i in range(58 if f == 0 else 9): item(clock if f == 2 and i == 1 else L[(f * 7 + i) % len(L)], at, rank=i)
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(dict(version=1, items=items, groups=[], hidden=[], overrides=[], settings=dict(onboarded=True, night_mode='OFF'))))
common.layout = layout
begin(); R = {}
def pid(): return next((l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if l.split()[1:] == [N]), '')
def opens(look):
    global seen; home(4); at = mid(box(find('Folder 1'))); os.makedirs('out/opens', exist_ok=True); before = shot()
    for turn in (1, 2, 3):
        t0 = time.time(); d.click(*at); ts = []; last = None; came = still = None
        while time.time() - t0 < (9 if turn < 3 else 5):
            p = shot(); t = round(time.time() - t0, 2); q = p.crop((0, int(H * .1), int(W * .8), int(H * .75))).resize((60, 80)); ts.append(t); small(p).save(f'out/opens/{look}_{turn}_{t:05.2f}.jpg', quality=70)
            if last is not None and max(abs(x - y) for a, b in zip(q.getdata(), last.getdata()) for x, y in zip(a, b)) < 12: still = still or t
            else: still = None
            last = q
        say('OPENS', look, turn, 'pictures at', ts, 'nothing changes from', still); d.press('back'); time.sleep(3)
opens('plain')
S = json.load(open('strings.json')); sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 0'); time.sleep(3)
for k in ('theme_apply', 'go_home'):
    for _ in range(10):
        n = find(re.escape(S[k]))
        if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(4); break
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .4), .4); time.sleep(.8)
    else: say('NO', k, texts(tree()))
home(25); say('glass now?', {k: v for k, v in prefs().items() if 'glass' in k or k in ('icon_style', 'theme_name')})
opens('glass'); crashes(); say('done in', int(time.time() - T0))
