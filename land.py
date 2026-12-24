from common import *
import common, land_tour
D = f'/data/data/{N}'; DB = f'{D}/databases/nova.db'; X = f'{D}/shared_prefs/nova.xml'
common.pic = lambda: (lambda p: p.resize((p.width // 2, p.height // 2)))(d.screenshot().convert('RGB'))
def home():
    """Pressing home while already there opens Nova's drawer, so it is only pressed when needed."""
    for _ in range(5):
        d.press('home'); time.sleep(1.5); r = tree()
        if N in focus() and find('search apps', r) is None and find('everything', r) is not None: return
    say('NOT AT HOME', texts(tree())[:20])
back_to_start(); record('Nova at first')
subprocess.run(['adb', 'root']); time.sleep(4); subprocess.run(['adb', 'wait-for-device'])
def adb_push(text, to): open('t.tmp', 'w').write(text); subprocess.run(['adb', 'push', 't.tmp', to], capture_output=True)
def swap(c): return sh(f'am force-stop {N}; {c}; kill -9 $(pidof {N}) 2>/dev/null; true')
def put(change):
    s = re.sub(r'>\s+<', '><', sh(f'cat {X}'))
    if '</map>' not in s: say('settings not readable', s[:200]); return
    for k, v in change.items():
        s = re.sub(r'<(\w+) name="%s"(?:[^>]*/>|[^>]*>.*?</\1>)' % re.escape(k), '', s)
        t = 'boolean' if isinstance(v, bool) else 'int' if isinstance(v, int) else 'string'
        s = s.replace('</map>', (f'<string name="{k}">{v}</string>' if t == 'string' else f'<{t} name="{k}" value="{str(v).lower()}" />') + '</map>')
    adb_push(s, '/data/local/tmp/n.xml')
    for _ in range(4):
        swap(f'cat /data/local/tmp/n.xml > {X}'); now = sh(f'cat {X}')
        if all(f'name="{k}"' in now for k in change): break
    d.press('home'); time.sleep(5); now = sh(f'cat {X}'); say('stored', {k: (re.search(r'name="%s"[^\n]*' % re.escape(k), now) or [''])[0] for k in change})
DOCKSCREEN = False
def fill():
    apps = {}
    for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] not in (N, 'com.teslacoilsw.launcher.prime'): apps.setdefault(m[1], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    L = list(apps.values()); say(len(L), 'apps', L); say('before', sh(f"sqlite3 {DB} 'select _id,title,container,screen,cellX,cellY,spanX,spanY,itemType from favorites'"))
    q = ['delete from favorites where itemType in (0,1,2) or container=-101;', 'update favorites set cellY=0 where itemType=4;']; n = [1000]
    def row(title, container, x, y, kind=0, c=None, rank=0, screen=0):
        n[0] += 1; i = f"#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;launchFlags=0x10200000;package={c.split('/')[0]};component={c};end" if c else ''
        q.append(f"insert into favorites(_id,title,intent,container,screen,cellX,cellY,spanX,spanY,itemType,rank) values({n[0]},'{title}','{i}',{container},{screen},{x},{y},1,1,{kind},{rank});"); return n[0]
    nice = lambda c: re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize()
    for i in range(5): c = L[i % len(L)]; row(nice(c), -101, i, 0, c=c, rank=i, screen=i if DOCKSCREEN else 0); c = L[(i + 5) % len(L)]; row(nice(c), -100, i, 3, c=c); c = L[(i + 3) % len(L)]; row(nice(c), -100, i, 1, c=c, screen=1)
    b = row('Everything', -100, 0, 4, kind=2); s = row('Few', -100, 4, 4, kind=2); row(nice(L[1]), -100, 2, 4, c=L[1])
    for i in range(30): c = L[i % len(L)]; row(nice(c), b, i % 4, i // 4, c=c, rank=i)
    for i in range(3): c = L[i]; row(nice(c), s, i, 0, c=c, rank=i)
    adb_push('\n'.join(q), '/data/local/tmp/q.sql'); say(swap(f'sqlite3 {DB} < /data/local/tmp/q.sql')); d.press('home'); time.sleep(6)
    say('after', sh(f"sqlite3 {DB} 'select _id,title,container,screen,cellX,cellY,itemType from favorites'"))
put({'screen_orientation': 'UNSPECIFIED'}); fill()
if len([n for n in mine(tree()) if box(n)[1] > H * .7 and n.get('long-clickable') == 'true']) < 5: say('dock not full, trying places as screens'); DOCKSCREEN = True; fill()
home(); record('Nova filled')
V = {'plain': {}, 'force landscape': {'screen_orientation': 'LANDSCAPE'}, 'grid 4x4': {'screen_orientation': 'UNSPECIFIED', 'desktop_grid': '4x4'}, 'grid 7x7': {'desktop_grid': '7x7'}, 'grid 5x5 large icons': {'desktop_grid': '5x5', 'desktop_cellspecs': '1.5:true:13.0:262914:true:sans-serif-condensed:true:false'},
     'names off': {'desktop_cellspecs': '1.0:false:13.0:262914:true:sans-serif-condensed:true:false'}, 'dock names on': {'desktop_cellspecs': '1.0:true:13.0:262914:true:sans-serif-condensed:true:false', 'dock_cellspecs': '1.0:true:13.0:262914:true:sans-serif-condensed:true:false'},
     'dock 7': {'dock_grid_cols': 7}, 'dock off': {'dock_enable': False}, 'drawer 8 wide': {'dock_enable': True, 'drawer_grid_land': '8x4', 'drawer_app_grid_land_cols': 8}}
land_tour.run(N, None, d, say, record, find, tree, mine, label, box, mid, home, None, put, V, 'Everything', 'Few', lambda: sh(f'am start --activity-clear-task -n {N}/.preferences.SettingsActivity'), PART)
d.set_orientation('n'); say('minutes', round((time.time() - T0) / 60, 1))
