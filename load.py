"""Nova and Mira with everything on: widgets on four pages, an icon pack, icons of one's own, shapes, colours, tabs and folders.

It is all set up in Nova. Mira then gets it from a backup of Nova, so that both have the same. load.py "load try" only sets both up and takes pictures."""
from hands import *
import common, bench, zipfile, io, random, json
from PIL import Image, ImageDraw
TRY = 'try' in PART; ROUNDS = 24
for f in sorted(os.listdir('packs')): say(f, subprocess.run(['adb', 'install', 'packs/' + f], capture_output=True, text=True).stdout.strip()) if f.endswith('.apk') else None
back_to_start(); record('Nova at first')
subprocess.run(['adb', 'root']); time.sleep(4); subprocess.run(['adb', 'wait-for-device']); say(sh(f'appwidget grantbind --package {N} --user 0'))
def full(c): a, b = c.split('/'); return f'{a}/{a + b if b.startswith(".") else b}'
apps = []
for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
    m = re.match(r'\s*([\w.]+/[\w.$]+)\s*$', l)
    if m and not m[1].startswith('com.teslacoilsw'): apps.append(full(m[1]))
many = [c for c in apps if c.startswith('many.apps/')]; phone = [c for c in apps if c not in many and '/' in c]; say(len(phone), 'apps of the phone,', len(many), 'more')
P = {}
for m in re.finditer(r'ComponentInfo\{([\w.]+)/([\w.$]+)\}', sh('dumpsys appwidget')): P.setdefault(m[1], set()).add(full(f'{m[1]}/{m[2]}'))
WANT = [('deskclock', 'Digital'), ('calendar', 'CalendarApp'), ('calendar', 'month'), ('googlequicksearchbox', 'GoogleSearch'), ('chrome', 'WidgetProviderSearch'), ('youtube.music', r'\.MusicWidget'), ('wellbeing', '.'), ('docs', 'Suggestion'), ('docs', 'Cakemix'), ('youtube.music', 'Freeform'), ('chrome', 'searchwidget'), ('chrome', 'Dino'), ('gm', '.'), ('youtube', '.'), ('messaging', '.')]
W8 = []
for a, b in WANT:
    for k, v in P.items():
        c = next((c for c in sorted(v) if re.search(b, c) and c not in W8), None) if k.endswith('.' + a) else None
        if c: W8.append(c); break
say('widgets there', json.dumps({k: sorted(v) for k, v in P.items()})); say('widgets to choose from', W8)
def held(pkg): return len(re.findall(r'\shost=HostId\{[^}]*pkg:' + re.escape(pkg) + r'\}', sh('dumpsys appwidget')))
def own_icons():
    r = random.Random(3); out = []
    for i in range(24):
        im = Image.new('RGBA', (192, 192)); q = ImageDraw.Draw(im); q.rounded_rectangle((8, 8, 184, 184), 48, fill=tuple(r.randint(40, 230) for _ in range(3)) + (255,))
        for _ in range(4): x, y, z = r.randint(30, 110), r.randint(30, 110), r.randint(16, 60); q.ellipse((x, y, x + z, y + z), fill=tuple(r.randint(120, 255) for _ in range(3)) + (255,))
        b = io.BytesIO(); im.save(b, 'PNG'); out.append(b.getvalue())
    return out
NAMES = {}
def intent(c): return f"#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;launchFlags=0x10200000;package={c.split('/')[0]};component={c};end"
def fill(restored):
    say('columns', sh(f"sqlite3 {DB} 'select componentName,flags from allapps limit 4; select _id,groupType,tabOrder from drawer_groups; select count(*) from allapps'"))
    q = ['delete from favorites;', 'delete from drawer_groups where _id>1;', 'delete from appgroups where groupId>1;', 'delete from customIcons;']; n = [1000]; R = random.Random(1); pool = many[:]; R.shuffle(pool); at = [0]
    def next_app(): at[0] += 1; return pool[at[0] % len(pool)] if at[0] % 5 else phone[at[0] // 5 % len(phone)]
    def row(title, container, x, y, kind=0, c=None, rank=0, screen=0, w=1, h=1, provider=None):
        n[0] += 1; q.append(f"insert into favorites(_id,title,intent,container,screen,cellX,cellY,spanX,spanY,itemType,rank,appWidgetId,appWidgetProvider,restored) values({n[0]},'{title}',{repr(intent(c)) if c else 'null'},{container},{screen},{x},{y},{w},{h},{kind},{rank},-1,{repr(provider) if provider else 'null'},{restored if provider else 0});"); return n[0]
    nice = lambda c: 'App ' + c.split('.A')[-1] if c in many else re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize()
    def app(container, x, y, **k): c = next_app(); row(nice(c), container, x, y, c=c, **k)
    def folder(title, x, y, screen, count):
        f = row(title, -100, x, y, kind=2, screen=screen)
        for i in range(count): app(f, i % 4, i // 4, rank=i)
    for i in range(5): app(-101, i, 0, rank=i)
    row('', -100, 0, 0, kind=4, w=5, h=2, provider=W8[0])
    for i in range(5): app(-100, i, 2)
    for i in range(5): app(-100, i, 3)
    folder('Everything', 0, 4, 0, 30); folder('Play', 1, 4, 0, 12); folder('Tools', 2, 4, 0, 9); folder('Work', 3, 4, 0, 16); folder('Few', 4, 4, 0, 3)
    for i, (screen, y) in enumerate(((1, 0), (1, 2), (2, 0), (2, 2), (3, 0), (3, 2), (3, 3))):
        if i + 1 < len(W8): row('', -100, 0, y, kind=4, screen=screen, w=5, h=1 if screen == 3 and y > 1 else 2, provider=W8[i + 1])
    for screen in (1, 2, 3):
        for i in range(4): app(-100, i, 4, screen=screen)
        folder(f'More {screen}', 4, 4, screen, 9)
    if TRY:
        # Folders with few and with many apps, to see how each draws them, and icons whose stored name is not the app's.
        for k, count in enumerate((1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 13, 17)): folder(f'F{count}', k % 5, k // 5, 4, count)
        for k, (c, title, flags) in enumerate(((many[1], 'Stale', 0), (many[2], 'Stale too', 0), (many[3], 'Marked', 2))): i = row(title, -100, k, 3, c=c, screen=4); q.append(f'update favorites set novaFlags={flags} where _id={i};')
        q.append(f"delete from allapps where componentName like '%.A2'; insert into allapps(componentName,profileId,title,flags) values('many.apps/.A2',-1,'Chosen in the drawer',0);")
    pics = own_icons(); mine_ = [c for i, c in enumerate(many) if i % 14 == 0][:24]
    for i, (c, b) in enumerate(zip(mine_, pics)):
        src = f'icontheme_content_table://com.teslacoilsw.launcher.settings/customIcons/{i + 1}'; short = c.replace('many.apps/many.apps.', 'many.apps/.')
        q.append(f"insert into customIcons(_id,source,icon,flags) values({i + 1},'android.resource://many.apps/drawable/f{i}',X'{b.hex()}',0);")
        q.append(f"delete from allapps where componentName in ('{c}','{short}'); insert into allapps(componentName,profileId,customIconSource,flags) values('{short}',-1,'{src}',32);")
    for g, (kind, title, count, order) in enumerate((('TAB_APP_GROUP', 'Games', 40, 2), ('TAB_APP_GROUP', 'Reading', 25, 3), ('FOLDER_APP_GROUP', 'Old ones', 12, 4), ('FOLDER_APP_GROUP', 'Travel', 9, 5), ('FOLDER_APP_GROUP', 'Bank', 6, 6))):
        q.append(f"insert into drawer_groups(_id,title,groupType,tabOrder,hideApps) values({500 + g},'{title}','{kind}',{order},0);")
        for i in range(count):
            c = next_app(); q.append(f"insert into appgroups(groupId,component) values({500 + g},'{c}#-1');")
            if 'FOLDER' in kind: row(nice(c), -700 - g, i % 4, i // 4, c=c, rank=i)
    adb_push('\n'.join(q), '/data/local/tmp/q.sql'); say(swap(f'sqlite3 {DB} < /data/local/tmp/q.sql')); d.press('home'); time.sleep(12); say('Nova holds', held(N), 'widgets with', restored)
put({'screen_orientation': 'UNSPECIFIED', 'workspace_screen_count': 5 if TRY else 4, 'theme_icon_pack': 'Loaded pack:GO:loaded.pack:false', 'adaptive_icon_shape': '{SHAPE:{4:SQUIRCLE}:{4:SQUIRCLE}:{4:SQUIRCLE}:{4:SQUIRCLE}:true:{0.0:0.0:0.0:0.0:0.0:0.0:0.0:0.0}}', 'adaptive_icon_reshape': 'AUTO',
     'night_mode': 'ALWAYS', 'folder_icon_config': 'CIRCLE:RADIAL_9:true:#40302:255:true:false', 'drawer_background_color': -1710091758, 'drawer_transparency': 128, 'drawer_tab_style': 'CLASSIC'})
def rows(what): return sh(f'sqlite3 {DB} "{what}"').split()
# All of them once, to see which ones Nova can show without questions. Then only those, and the clock, which is set up as it is.
full_list = W8[:]; W8 = full_list[:8]; fill(1); fine = rows('select appWidgetProvider from favorites where itemType=4 and restored=0 and appWidgetId>0')
if len(full_list) > 8: W8 = [full_list[0]] + full_list[8:]; fill(1); fine += rows('select appWidgetProvider from favorites where itemType=4 and restored=0 and appWidgetId>0')
W8 = [full_list[0]] + [c for c in dict.fromkeys(fine) if c != full_list[0]][:7]; say('widgets chosen', W8); fill(1)
adb_push('update favorites set restored=0 where itemType=4 and appWidgetId>0;', '/data/local/tmp/q.sql'); swap(f'sqlite3 {DB} < /data/local/tmp/q.sql'); d.press('home'); time.sleep(8)
def look(tag):
    """A picture of each page."""
    home(); time.sleep(2)
    for i in range(5 if TRY else 4): record(f'{tag}, page {i + 1}', wait=2); d.swipe(int(W * .9), int(H * .72), int(W * .1), int(H * .72), .12); time.sleep(1.5)
    home()
look('Nova loaded')
def drawer_open():
    """Swiping up opens the drawer only if the swipe is right, so try until it does."""
    count = lambda: len(texts(tree())); was = count()
    for a, b, t in ((.72, .25, .15), (.7, .3, .12), (.62, .15, .12), (.72, .2, .3)):
        d.swipe(W // 2, int(H * a), W // 2, int(H * b), t); time.sleep(1.6)
        if count() > was + 8 or find('search apps') is not None: return say('the drawer opens by', a, b, t)
        home()
    d.press('home'); time.sleep(2); say('the drawer opens by pressing home', find('search apps') is not None)
drawer_open(); record('Nova loaded, drawer')
if TRY:
    d.swipe(W // 2, int(H * .4), W // 2, int(H * .15), .3); record('Nova loaded, drawer further down'); os.makedirs('out/folders', exist_ok=True)
    def big(name): home(); [(d.swipe(int(W * .9), int(H * .72), int(W * .1), int(H * .72), .12), time.sleep(1.5)) for _ in range(4)]; time.sleep(1); d.screenshot().convert('RGB').save(f'out/folders/{name}.png'); home()
    big('as set')
    for a in ('CIRCLE:RADIAL_9:true:#40302:255:false:false', 'CIRCLE:RADIAL_9:true:#40302:120:true:false', 'CIRCLE:RADIAL_5:true:#40302:255:true:false', 'CIRCLE:GRID_9:true:#40302:255:true:false', 'CIRCLE:GRID:true:#40302:255:true:false', 'CIRCLE:LINE:true:#40302:255:true:false', 'CIRCLE:RADIAL_9:true:#40302:255:true:false'): put({'folder_icon_config': a}); big(a.replace(':', '_'))
home(); say(sh(f"sqlite3 {DB} 'select count(*) from customIcons; select count(*) from allapps where customIconSource is not null; select _id,groupType,title,tabOrder from drawer_groups; select _id,appWidgetId,restored,appWidgetProvider from favorites where itemType=4'"))
if not TRY: bench.run(N, d, say, sh, home, find, box, mid, W, H, 'Nova loaded on 36', rounds=ROUNDS, far=3)
if not TRY and sys.argv[1].endswith('1'):
    # Do widgets follow the phone or Nova when only the phone is dark?
    sh('cmd uimode night yes'); put({'night_mode': 'NEVER'}); home(); time.sleep(4)
    for i in range(2): record(f'Only the phone is dark, page {i + 1}', wait=2); d.swipe(int(W * .9), int(H * .72), int(W * .1), int(H * .72), .12); time.sleep(1.5)
    sh('cmd uimode night no'); put({'night_mode': 'ALWAYS'}); home(); time.sleep(4)
# What Nova would put into a backup. It stays on this machine and is not among the results.
swap(f"sqlite3 {DB} 'pragma wal_checkpoint(truncate)'"); [subprocess.run(['adb', 'pull', a, b], capture_output=True) for a, b in ((DB, 'nova.db'), (X, 'nova.xml'))]
with zipfile.ZipFile('mira/loaded.novabackup', 'w', zipfile.ZIP_DEFLATED) as z: z.write('nova.xml'); z.write('nova.db')
sh(f'am force-stop {N}'); say('Nova is done after', int(time.time() - T0)); common.log.flush()
for kind in ('loaded', 'loadedglass'):
    sh('pm clear app.miralauncher') # nothing is left of the run before, such as its widgets
    subprocess.run([sys.executable, 'memory.py', f'memory {kind} beside'], cwd='mira', env=dict(os.environ, ROUNDS=str(ROUNDS), BACKUP='loaded.novabackup', TRY='1' if TRY else '')); subprocess.run(f'mkdir -p out/{kind}; cp -r mira/out/. out/{kind}/; rm -rf mira/out', shell=True)
