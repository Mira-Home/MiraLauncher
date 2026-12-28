from common import *
def layout():
    """Two pages, a full dock, a large folder and a small one: the same as other home screen apps are given."""
    apps = {}
    for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] != N and 'walk' not in m[1]: apps.setdefault(m[1], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    L = list(apps.values()); say(len(L), 'apps', L); items = []; nice = lambda c: re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize()
    def item(c=None, container=-100, x=0, y=0, rank=0, title='', kind='ITEM', screen=0, w=1):
        i = len(items) + 1; items.append(dict(id=i, type=kind, container=container, screen=screen, x=x, y=y, w=w, h=1, rank=rank, title=title or nice(c), customTitle=True, target=f'app:{c}#-1' if c else None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=None, profile=-1, link=0)); return i
    item(kind='SEARCH_BAR', title='Search', w=5)
    for i in range(5): item(L[i % len(L)], -101, i); item(L[(i + 5) % len(L)], x=i, y=3); item(L[(i + 3) % len(L)], x=i, y=1, screen=1)
    b = item(y=4, title='Everything', kind='FOLDER'); s = item(x=4, y=4, title='Few', kind='FOLDER'); item(L[1], x=2, y=4)
    for i in range(30): item(L[i % len(L)], b, rank=i)
    for i in range(3): item(L[i], s, rank=i)
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(dict(version=1, items=items, groups=[], hidden=[], overrides=[], settings=dict(onboarded=True, night_mode='OFF'))))
