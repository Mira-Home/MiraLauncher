import sys; PART = sys.argv[1].replace('land ', '')
import common
from common import *
import land_tour
num = 0
def layout():
    apps = {}
    for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] != N and 'walk' not in m[1]: apps.setdefault(m[1], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    L = list(apps.values()); items = []; nice = lambda c: re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize()
    def item(c=None, container=-100, x=0, y=0, rank=0, title='', kind='ITEM', screen=0, w=1):
        i = len(items) + 1; items.append(dict(id=i, type=kind, container=container, screen=screen, x=x, y=y, w=w, h=1, rank=rank, title=title or nice(c), customTitle=True, target=f'app:{c}#-1' if c else None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=None, profile=-1, link=0)); return i
    item(kind='SEARCH_BAR', title='Search', w=5)
    for i in range(5): item(L[i % len(L)], -101, i); item(L[(i + 5) % len(L)], x=i, y=3); item(L[(i + 3) % len(L)], x=i, y=1, screen=1)
    b = item(y=4, title='Everything', kind='FOLDER'); s = item(x=4, y=4, title='Few', kind='FOLDER'); item(L[1], x=2, y=4)
    for i in range(30): item(L[i % len(L)], b, rank=i)
    for i in range(3): item(L[i], s, rank=i)
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(dict(version=1, items=items, groups=[], hidden=[], overrides=[], settings=dict(onboarded=True, night_mode='OFF', orientation='SENSOR'))))
common.layout = layout
def record(name, r=None, wait=1.0):
    global num; time.sleep(wait); num += 1; r = tree(); p = shot(); p.resize((p.width // 2, p.height // 2)).save(f'out/{num:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[:60]}.jpg', quality=72)
    say(f'\n=== {num:03d} {name}   [{focus()}]')
    for n in mine(r):
        if label(n): say('  ', n.get('class').split('.')[-1], '#' + rid(n), repr(label(n)[:90]), n.get('bounds'))
    return r
def put(change):
    if change: inject(change)
    d.press('home'); time.sleep(4); say('stored', {k: prefs().get(k) for k in change})
begin(); inject({'orientation': 'SENSOR'}); d.press('home'); time.sleep(4); record('Mira filled')
V = {'plain': {}, 'force landscape': {'orientation': 'LANDSCAPE'}, 'grid 4x4': {'orientation': 'SENSOR', 'desktop_rows': 4, 'desktop_cols': 4}, 'own grid': {'landscape_grid': True, 'landscape_rows': 4, 'landscape_cols': 7, 'desktop_rows': 5, 'desktop_cols': 5}, 'grid 7x7': {'landscape_grid': False, 'desktop_rows': 7, 'desktop_cols': 7}, 'dock bar': {'desktop_rows': 5, 'desktop_cols': 5, 'search_bar_placement': 'DOCK_BELOW'}, 'dock slides': {'search_bar_placement': 'NONE', 'dock_overlay': True}, 'dock 7': {'dock_overlay': False, 'desktop_rows': 5, 'desktop_cols': 5, 'dock_cols': 7}, 'drawer 8 wide': {'dock_cols': 5, 'drawer_cols_landscape': 8}}
land_tour.run(N, None, d, say, record, find, tree, mine, label, box, mid, home, None, put, V, 'Everything', 'Few', lambda: page('home'), PART)
if PART == 'variants':
    # The weather and the map from the real servers, as if the user had agreed.
    swap(f'mkdir -p {DATA}/no_backup; printf "WEATHER\nMAP" > {DATA}/no_backup/online; chown -R $(stat -c %u:%g {DATA}/files) {DATA}/no_backup; chmod 700 {DATA}/no_backup; restorecon -R {DATA}/no_backup')
    d.set_orientation('n'); at = '52.5200,13.4100,Berlin, Germany'
    put({'search_bar_placement': 'TOP', 'search_bar_buttons': {'WEATHER', 'DATE'}, 'weather_place': at, 'map_place': at, 'card_places': {'DRAWER'}, 'desktop_rows': 5, 'desktop_cols': 5})
    say('agreed', sh(f'cat {DATA}/no_backup/online')); time.sleep(12); record('online home')
    d.swipe(.5, .8, .5, .2, .2); time.sleep(12); record('online drawer'); say('kept', sh(f'ls -laR {DATA}/cache/online'))
d.set_orientation('n'); say('crashes', crashes()); say('minutes', round((time.time() - T0) / 60, 1))
