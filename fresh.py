"""What came with 0.5.0 and is more than a setting: themes, wallpapers, widgets in the look of the theme, glass, and updating from 0.4.0."""
import sys, common
from common import *
part, _, share = sys.argv[1].replace('new ', '').partition(' '); K, M = map(int, share.split('/')) if share else (1, 1)
S = json.load(open('strings.json')); R = []; num = [0]; API = int(sh('getprop ro.build.version.sdk') or 0)
def w(k): return re.escape(S[k])
def record(name, wait=.8, r=None):
    time.sleep(wait); num[0] += 1; p = shot(); f = f'{num[0]:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[:70]}.jpg'; p.resize((p.width // 2, p.height // 2)).save('out/' + f, quality=76)
    r = tree() if r is None else r; say(f'== {num[0]:03d} {name} [{focus().split("/")[-1]}]', [label(n)[:60] for n in r.iter('node') if label(n) and n.get('package') != 'com.android.systemui'][:40]); return r
def note(name, ok, about=''): R.append(dict(name=name, ok=bool(ok), about=str(about)[:900])); say('ok ' if ok else 'NOT', name, str(about)[:500]); json.dump(R, open('out/fresh.json', 'w'), indent=1)
def seen(pattern, pkg=N, r=None):
    for n in (tree() if r is None else r).iter('node'):
        if (pkg is None or n.get('package') == pkg) and re.fullmatch(pattern, label(n), re.I | re.S):
            b = box(n)
            if b[2] > b[0] and b[3] > b[1] and b[1] < H * .97: return n
def pull(a, b):
    """Scrolls as far as the finger goes and no further: what flies on can fly past what is looked for."""
    t = d.touch; t.down(W // 2, int(H * a))
    for i in range(1, 9): t.move(W // 2, int(H * (a + (b - a) * i / 8))); time.sleep(.015)
    time.sleep(.25); t.up(W // 2, int(H * b)); time.sleep(.5)
def press(pattern, down=16, pkg=N, wait=1.2, up_first=False):
    """Taps what is called that, scrolling for it if it has to."""
    last = None
    for _ in range(down + 1):
        r = tree(); n = seen(pattern, pkg, r)
        if n is not None and box(n)[3] - box(n)[1] > 20: tap(n); time.sleep(wait); return True
        x = shot()
        if last is not None and differ(x, last) < .001: break
        last = x; pull(.76, .34)
    num[0] += 1; say('  no', pattern, focus(), [label(n) for n in mine(tree())][:12], save(shot(), f'{num[0]:03d} missed ' + pattern)); return False
def idle(rid_, r=None): return next((n for n in mine(tree() if r is None else r) if rid(n) == rid_), None)
def crash(where):
    c = crashes()
    if c: note(where + ' CRASH', False, c)
def guard(name, f):
    if time.time() - T0 > LIMIT: return say('OUT OF TIME', name)
    try: f()
    except Exception: note(name, False, 'script: ' + traceback.format_exc()[-700:]); save(shot(), 'failed ' + name)
    crash(name)
def night(on):
    if API >= 29: sh(f'cmd uimode night {"yes" if on else "no"}'); time.sleep(2.5)
def scenes(tag, which=('home', 'page2', 'drawer', 'folder', 'popup', 'search', 'searched', 'drawerpopup')):
    for s in which:
        p = SEE[s](); num[0] += 1; p.resize((p.width // 2, p.height // 2)).save(f'out/{num[0]:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", tag + " " + s)}.jpg', quality=76)
def theme(i, look=0): o = sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme {i} --ei theme_look {look}'); time.sleep(1.5); return o
def paper(): return re.findall(r'mWallpaperId[^\n]*|id=\d+', sh('dumpsys wallpaper'))[:4]
NAMES = ['Glass', 'Ink', 'Chalk', 'Mira', 'Aurora', 'Dune', 'Forest', 'Blossom', 'Lagoon', 'Neon', 'Blueprint', 'Retro']; LOOKS = [(i, 0) for i in range(12)] + [(9, 1), (9, 2), (9, 3)]
def apply(i, look=0, keep_paper=False, widgets=True):
    theme(i, look)
    if keep_paper: press(w('theme_wallpaper'))
    if not widgets: press(w('theme_widgets'))
    ok = press(w('theme_apply')) and press(w('go_home')); time.sleep(4); return ok

USUAL = {'night_targets': ['DRAWER', 'DRAWER_ICON', 'FOLDER', 'POPUP', 'SEARCH', 'SEARCH_BAR'], 'colors_from_wallpaper': False, 'surface_glass': False, 'settings_colors': 'THEME', 'night_pure_black': False}
def themes():
    page('themes'); record('page themes')
    for at in (2, 4, 6): page('themes', at); record(f'page themes {at}')
    for q, (i, look) in enumerate(LOOKS):
        if q % M != K - 1: continue
        def one():
            tag = f'{NAMES[i]} {look}'; reset({'night_mode': 'SYSTEM'}); night(False); before = prefs(); was = paper(); theme(i, look); record(tag + ' page')
            for k in ('theme_night', 'theme_day'):
                n = idle(k)
                if n is not None: tap(n); record(f'{tag} {k}', 1.5)
            d.swipe(W // 2, int(H * .8), W // 2, int(H * .25), .4); record(tag + ' page below')
            theme(i, look); press(w('theme_try')); r = record(tag + ' tried on', 3); up(); record(tag + ' tried on, drawer'); d.press('back'); time.sleep(1)
            back = press(w('back_to_settings'), 0); record(tag + ' and back', 2); note(tag + ': back to its page', back and 'ImportActivity' in focus(), focus())
            note(tag + ': nothing kept while trying', {k: v for k, v in prefs().items() if before.get(k) != v} == {}, {k: (before.get(k), v) for k, v in prefs().items() if before.get(k) != v})
            theme(i, look); a = press(w('theme_apply')); record(tag + ' in use'); b = press(w('go_home')); time.sleep(4); note(tag + ' applied', a and b and prefs() != before, [k for k, v in prefs().items() if before.get(k) != v])
            note(tag + ': the wallpaper is another', paper() != was, (was, paper())); scenes(tag)
            if API >= 29: night(True); scenes(tag + ' at night', ('home', 'drawer', 'folder', 'popup', 'search')); night(False)
            stop(); d.press('home'); time.sleep(3); record(tag + ' after a restart'); page('themes'); record(tag + ' worn'); u = press(w('undo_theme')); time.sleep(1); now = prefs()
            diff = {k: (before.get(k), now.get(k)) for k in {*before, *now} if before.get(k) != now.get(k) and not (k not in before and now[k] == USUAL.get(k))}; note(tag + ': undone', u and not diff, diff)
        guard(f'theme {NAMES[i]} {look}', one)

def papers():
    im = Image.new('RGB', (3000, 2000)); px = im.load()
    for x in range(0, 3000, 4):
        for y in range(0, 2000, 4):
            c = (x * 255 // 3000, y * 255 // 2000, 160 if (x // 200 + y // 200) % 2 else 60)
            for a in range(4):
                for b in range(4): px[x + a, y + b] = c
    im.save('walk.jpg'); sh('mkdir -p /sdcard/Pictures'); adb('push', 'walk.jpg', '/sdcard/Pictures/walk.jpg'); sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/walk.jpg; content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(3)
    say('wallpaper apps', sh('cmd package query-activities --brief -a android.intent.action.SET_WALLPAPER'), sh('cmd package query-activities --brief -a android.service.wallpaper.LIVE_WALLPAPER_CHOOSER'))
    for at in (0, 1, 2, 3, 5): page('wallpaper', at); record(f'page wallpaper {at}')
    for name, where in (('Aurora', S['page_home']), ('Dune', S['wallpaper_lock']), ('Glass', S['wallpaper_both'])):
        def one():
            page('wallpaper'); was = paper(); a = press(re.escape(name)); record(name + ' behind the icons', 3); d.swipe(int(W * .9), int(H * .62), int(W * .1), int(H * .62), .12); record(name + ' behind page 2'); b = press(w('wallpaper_set'), 0); record(name + ' where')
            c = press(re.escape(where), 0); record(name + ' at once', .3); time.sleep(5); note(f'wallpaper {name} for {where}', a and b and c and paper() != was, (was, paper())); scenes(name, ('home', 'page2', 'drawer', 'folder'))
        guard('paper ' + name, one)
    def photo():
        page('wallpaper'); press(w('wallpaper_photo')); record('choose a photo', 3); ok = press(r'walk(\.jpg)?|.*walk\.jpg.*|Photo taken .*', 3, None)
        if not ok:
            for n in tree().iter('node'):
                if n.get('package', '').endswith('documentsui') and n.get('clickable') == 'true' and box(n)[1] > H * .25: tap(n); time.sleep(2); break
        record('photo behind the icons', 3); d.swipe(int(W * .7), int(H * .5), int(W * .3), int(H * .5), .4); record('photo moved'); f = d(className='android.widget.FrameLayout', packageName=N); f.gesture((W // 2 - 90, H // 2), (W // 2 + 90, H // 2), (W // 2 - 330, H // 2), (W // 2 + 330, H // 2), steps=30); record('photo larger')
        was = paper(); press(w('wallpaper_set'), 0); press(w('wallpaper_both'), 0); time.sleep(5); note('photo for both', paper() != was, (was, paper())); scenes('photo', ('home', 'page2'))
    guard('photo', photo)
    def away():
        page('wallpaper'); press('Lagoon'); time.sleep(2); d.press('home'); time.sleep(2); record('home while looking at a wallpaper'); note('home ends looking at a wallpaper', seen(w('wallpaper_set')) is None); page('wallpaper'); press('Lagoon'); time.sleep(2); d.press('back'); time.sleep(2); record('back while looking at a wallpaper'); note('back leads to the settings', 'SettingsActivity' in focus() or 'SettingsScreen' in focus(), focus())
        home(); d.long_click(W // 2, int(H * .52), .9); time.sleep(1.5); record('hold an empty spot'); press(w('page_wallpaper') if 'page_wallpaper' in S else 'Wallpaper', 0); record('wallpaper from there', 2)
    guard('away', away)

def providers():
    out = {}
    for m in re.finditer(r'ComponentInfo\{([\w.]+)/([\w.$]+)\}', sh('dumpsys appwidget')): out.setdefault(m[1], []).append(m[2] if not m[2].startswith('.') else m[1] + m[2])
    return {k: sorted(set(v)) for k, v in out.items()}
def with_widgets():
    P = providers(); say('widgets', json.dumps(P)); want = [('deskclock', 'Digital'), ('deskclock', 'Analog'), ('calendar', 'Agenda|Schedule|AppWidget'), ('messaging', '.'), ('chrome', 'Search|Quick'), ('googlequicksearchbox', 'Search'), ('gm', '.'), ('youtube', '.'), ('photos', '.'), ('maps', '.'), ('contacts', '.'), ('dialer', '.')]; got = []
    for a, b in want:
        for k, v in P.items():
            if k.split('.')[-1] == a or a in k:
                for c in v:
                    if re.search(b, c) and (k, c) not in got: got.append((k, c)); break
    say('chosen', got); subprocess.run(['cp', 'walk.mirabackup', 'plain.mirabackup']); z = zipfile.ZipFile('plain.mirabackup'); o = json.loads(z.read('mira.json')); base = [i for i in o['items'] if i['container'] == -101]
    for q, (k, c) in enumerate(got[:9]): base.append(dict(id=900 + q, type='WIDGET', container=-100, screen=q // 3, x=0, y=(q % 3) * 2, w=5, h=2, rank=0, title='', customTitle=False, target=None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=f'{k}/{c}', profile=-1, link=0))
    o['items'] = base; o['settings'].update(desktop_rows=6, desktop_cols=5)
    with zipfile.ZipFile('widgets.mirabackup', 'w') as f: f.writestr('mira.json', json.dumps(o))
    adb('push', 'widgets.mirabackup', '/data/local/tmp/w.mirabackup'); sh(f'cp /data/local/tmp/w.mirabackup {DATA}/files/; chown $(stat -c %u:%g {DATA}) {DATA}/files/w.mirabackup; restorecon -R {DATA}/files'); sh(f'am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/w.mirabackup -t application/octet-stream'); time.sleep(3); record('import widgets'); press(w('import_button')); time.sleep(3); press(w('go_home')); time.sleep(5); return got
def moans(tag):
    """What Android has written about widgets that it could not show."""
    o = adb('logcat', '-d', '-v', 'time'); adb('logcat', '-c'); L = o.split('\n')
    at = [i for i, x in enumerate(L) if re.search(r'/(AppWidgetHostView|RemoteViews|AppWidgetServiceI\w*|AppWidgetHost)\b', x)]
    if at: say('MOANS', tag, len(at)); say('\n'.join('   ' + L[i][:300] for i in at[:60]))
def widgets():
    got = with_widgets()
    def three(tag):
        home(2)
        for q in range(3): record(f'{tag} page {q + 1}', 1.5); d.swipe(int(W * .92), int(H * .84), int(W * .08), int(H * .84), .12); time.sleep(1)
    def connect():
        """Each has to be tapped once: Android gives a widget only to the launcher that asks for it. Some have questions, which are answered."""
        home(2); known = re.compile(re.escape(S['tap_to_connect']).replace(re.escape('%1$s'), '.*').replace('\\\n', '\\s'), re.S)
        for q in range(3):
            tried = set()
            for _ in range(5):
                n = next((x for x in mine(tree()) if known.fullmatch(label(x)) and label(x) not in tried), None)
                if n is None: break
                what = label(n); tried.add(what); tap(n); time.sleep(3); say('connected', repr(what), focus())
                for step in range(5):
                    if 'LauncherActivity' in focus(): break
                    record('settings of ' + what); a = None
                    for word in ('Solid', 'Save', 'SAVE', 'Done', 'Add widget', 'SKIP', 'TAKE ME TO GMAIL', 'Allow', 'OK', 'Got it', 'Choose .*account.*'):
                        a = seen(word, None)
                        if a is not None: say('answer', word); tap(a); time.sleep(2.5); break
                    if a is None: d.press('back'); time.sleep(1.5)
                if 'LauncherActivity' not in focus():
                    home(1)
                    for _ in range(q): d.swipe(int(W * .92), int(H * .84), int(W * .08), int(H * .84), .12); time.sleep(1)
            d.swipe(int(W * .92), int(H * .84), int(W * .08), int(H * .84), .12); time.sleep(1)
    adb('logcat', '-c'); connect(); time.sleep(8); three('own'); moans('own')
    def again():
        # Nothing has changed but that Mira was ended and has started again.
        stop(); d.press('home'); time.sleep(5); three('own again'); moans('own again'); say(sh('dumpsys appwidget | grep -A14 -i "googlequicksearchbox" | head -120'))
    guard('own again', again)
    for i in (0, 2, 11, 3, 4): guard(f'widgets with {NAMES[i]}', lambda: (apply(i), three(NAMES[i]), moans(NAMES[i])))
    if API >= 29: guard('widgets at night', lambda: (apply(0), inject({'night_mode': 'ALWAYS'}), d.press('home'), time.sleep(4), three('Glass at night')))
    for style in ('THEME', 'GLASS', 'GLASS_COLOR', 'OWN'): guard('all ' + style, lambda: (inject({'widget_style': style}), d.press('home'), time.sleep(4), three('Glass, ' + style)))
    def alone():
        home(1.5); d.swipe(int(W * .92), int(H * .84), int(W * .08), int(H * .84), .12); time.sleep(1.2); d.long_click(W // 2, int(H * .13), .9); r = record('hold a widget', 1.2); a = press(w('look'), 0); record('its look'); b = press(w('icon_style_glass_color'), 0); record('only this one of glass', 2); note('one widget alone', a and b); d.press('back'); home(); record('and home again')
    guard('alone', alone)
    def other():
        h = next((x for x in sh('pm list packages').split() if re.search('nexuslauncher|launcher3', x)), ''); h = h.replace('package:', '')
        for q in range(2): sh(f'am force-stop {h}'); adb('logcat', '-c'); sh(f'am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -p {h}'); time.sleep(6); record(f'the other home {q}'); moans(f'other home {q}')
    guard('the other home', other)

def glass():
    def around(tag):
        home(1.5); record(tag + ' home'); L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n)]; say('can be held', [(label(n), n.get('bounds')) for n in L]); done = set()
        for n in L:
            b = box(n); k = (b[0] // (W // 5), b[1] // (H // 8))
            if k in done: continue
            done.add(k); home(.5); d.long_click(*mid(b), .9); record(f'{tag} hold {label(n)} {k}', 1.1); d.press('back'); time.sleep(.4)
        home(.5); there = {(label(n), tuple(box(n))) for n in mine(tree())}; f = seen('Things'); tap(f) if f is not None else None; record(tag + ' folder', 1.4); L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and label(n) != 'Inside' and (label(n), tuple(box(n))) not in there][:6]
        for n in (L[:1] + L[-1:]): d.long_click(*mid(box(n)), .9); record(f'{tag} folder, hold {label(n)}', 1.1); d.press('back'); time.sleep(.6)
        n = seen('Inside'); tap(n) if n is not None else None; record(tag + ' folder in a folder', 1.4); d.press('back'); d.press('back')
        home(.5); up(); L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and box(n)[1] > H * .15]; record(tag + ' drawer')
        for n in [L[0], L[4 % len(L)], L[len(L) // 2], L[-1]] if L else []: d.long_click(*mid(box(n)), .9); record(f'{tag} drawer, hold {label(n)}', 1.1); d.press('back'); time.sleep(.6)
    apply(0); guard('glass by day', lambda: around('day'))
    guard('glass at night', lambda: (night(True), inject({'night_mode': 'ALWAYS'}), d.press('home'), time.sleep(4), around('night'), night(False)))
    guard('glass on Chalk', lambda: (reset(), apply(2), inject({'surface_glass': True, 'folder_background': 0x59FFFFFF, 'popup_color': 0x59FFFFFF}), d.press('home'), time.sleep(4), around('chalk')))
    def side(): reset({'orientation': 'SENSOR'}); apply(0); inject({'orientation': 'SENSOR'}); d.press('home'); time.sleep(3); d.set_orientation('l'); time.sleep(3); global W, H; W, H = d.window_size(); common.W, common.H = W, H; around('side'); d.set_orientation('n')
    guard('glass on its side', side)

def files():
    def keep_look(kind, name):
        page('themes'); a = press(w('save_this_look')); record('save as ' + kind); 
        if kind != 'new': a = press(re.escape(S['save_as_' + kind].replace('%1$s', 'Walk')), 0) and a
        if name: fill(name)
        record('save as ' + kind + ', filled'); b = press(w('save'), 0); time.sleep(1.5); record('kept as ' + kind); return a and b
    def own():
        reset({'desktop_label_color': 0xFFFFE9A8 - 2**32, 'icon_shape': 'HEXAGON'}); note('a theme of its own', keep_look('new', 'Walk')); inject({'icon_shape': 'CIRCLE', 'drawer_background': 0xFF203040 - 2**32}); note('a variant', keep_look('variant', 'Two')); inject({'drawer_background': 0xFF000000 - 2**32, 'icon_style': 'GLYPH'}); note('its dark half', keep_look('dark', None))
        page('themes'); record('with its own theme'); press('Walk.*', 4); record('its page'); 
        for k in ('theme_night', 'theme_day'):
            n = idle(k)
            if n is not None: tap(n); record('own ' + k, 1.2)
        m = next((n for n in mine(tree()) if n.get('content-desc') == 'More options'), None); note('it has a menu', m is not None)
        for item in ('theme_details', 'variant_rename', 'theme_copy', 'share', 'theme_export'):
            def one():
                page('themes'); press('Walk.*', 4); m = next((n for n in mine(tree()) if n.get('content-desc') == 'More options'), None); tap(m); time.sleep(.8); record('menu'); a = press(w(item), 0); record(item, 1.5)
                if item == 'theme_details': fill('Walk on'); b = press(w('save'), 0); record('details kept'); a = a and b
                if item == 'variant_rename': d.press('back')
                if item == 'theme_export': b = press('save', 0, None); record('saved', 2); f = sh('ls /sdcard/Download'); a = a and b and 'miratheme' in f; say('files', f)
                note(item, a); d.press('back')
            guard(item, one)
    guard('own', own)
    adb('pull', '/sdcard/Download/' + next((x for x in sh('ls /sdcard/Download').split('\n') if x.strip().endswith('miratheme')), 'none').strip(), 'own.miratheme')
    def bring(path, tag):
        n = tag.replace(' ', '_'); adb('push', path, f'/data/local/tmp/{n}.miratheme'); sh(f'mkdir -p {DATA}/files; cp /data/local/tmp/{n}.miratheme {DATA}/files/; chown $(stat -c %u:%g {DATA}) {DATA}/files/{n}.miratheme; restorecon -R {DATA}/files; am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/{n}.miratheme -t application/octet-stream'); time.sleep(2); return record(tag)
    def later():
        with zipfile.ZipFile('own.miratheme') as z: parts = {n: z.read(n) for n in z.namelist()}
        say(list(parts), parts['theme.json'][:3000].decode()); o = json.loads(parts['theme.json']); o['version'] = '9.1'; o['about'] = {'en': 'A newer one', 'de': 'Eine neuere'}; parts['theme.json'] = json.dumps(o).encode()
        with zipfile.ZipFile('newer.miratheme', 'w') as z: [z.writestr(n, b) for n, b in parts.items()]
        bring('own.miratheme', 'the same again'); bring('newer.miratheme', 'a newer one'); d.swipe(W // 2, int(H * .8), W // 2, int(H * .2), .4); record('a newer one, below'); note('update mine', press(w('theme_update'))); page('themes'); record('after the update')
    guard('later', later)
    BROKEN = {'nothing': '', 'no json': 'hello', 'comma': '{"format":2,"name":"X",\n"look":{"drawer" {}}}', 'list': '[]', 'future': '{"format":99,"name":"X","look":{}}', 'colour': '{"format":2,"name":"X","look":{"drawer":{"color":"#12"},"icons":{"shape":"banana"}}}', 'unknown words': '{"format":2,"name":"X","look":{"drawer":{"colr":"#112233"},"dockk":{}}}', 'only a name': '{"format":2,"name":"X"}', 'numbers': '{"format":2,"name":"X","look":{"home":{"columns":999,"rows":-4}}}', 'variants': '{"format":2,"name":"X","look":{},"variants":[{"name":"A","look":{}},{"name":"A","look":{"icons":{"style":"glyph"}}}]}'}
    for k, v in BROKEN.items():
        def one():
            if k in ('comma', 'nothing', 'no json', 'list'): open('b.miratheme', 'w').write(v)
            else:
                with zipfile.ZipFile('b.miratheme', 'w') as z: z.writestr('theme.json', v)
            bring('b.miratheme', 'broken ' + k)
        guard('broken ' + k, one)

def update_2(): update()
def update():
    """From 0.4.0 as it was released to a build of 0.5.0 with the same signature."""
    before = {}; sh('logcat -G 16M')
    def set_up():
        reset({'night_mode': 'OFF', 'desktop_label_color': 0xFFFFE9A8 - 2**32, 'icon_shape': 'HEXAGON', 'badge_style': 'COUNT', 'drawer_cards': True, 'search_bar_placement': 'TOP', 'gesture_swipe_down': 'action:EXPAND_NOTIFICATIONS', 'popup_radius': 24, 'folder_icon_shape': 'SQUIRCLE'}); page('themes', 2); record('themes in 0.4.0')
        a = press(w('save_look') + '|' + w('save_this_look')); record('save it in 0.4.0'); fill('From before'); time.sleep(2); record('named in 0.4.0'); b = press(w('save'), 0); time.sleep(1.5); record('kept in 0.4.0'); note('a theme kept in 0.4.0', a and b and '.miratheme' in sh(f'ls -R {DATA}/files'), sh(f'ls -R {DATA}/files | head -20')); before.update(prefs()); scenes('0.4.0')
        page('backup'); record('backup in 0.4.0'); press(w('back_up')); record('where', 2); press(w('save'), 0); time.sleep(2); record('where to'); press('save', 0, None); time.sleep(3); record('saved'); say(sh('ls -la /sdcard/Download'))
    guard('0.4.0', set_up); n1 = sh(f'ls -laR {DATA}/files {DATA}/databases'); say(adb('install', '-r', 'new.apk', t=180)); time.sleep(5); d.press('home'); time.sleep(5); say(sh(f'dumpsys package {N} | grep versionName')); now = prefs(); lost = {k: (v, now.get(k)) for k, v in before.items() if now.get(k) != v}
    note('every setting is still there', not lost, lost); scenes('0.5.0'); page('themes', 2); record('themes in 0.5.0, below'); page('themes'); record('themes in 0.5.0'); note('its theme is still there', seen('From before.*') is not None); press('From before.*', 4); record('the theme from before'); a = press(w('theme_apply')); note('and can be used', a); press(w('go_home')); time.sleep(3); scenes('its own theme', ('home', 'drawer')); say(n1)
    def stored(q, f):
        # What is on the disk after an import, not only what the pictures show.
        SEE = f'ls -laZ {DATA} {DATA}/shared_prefs; ps -A -Z | grep {N}; date +%H:%M:%S'; say('before', sh(SEE)); adb('logcat', '-c'); reset({'icon_shape': 'CIRCLE'}); say('after the reset', sh(SEE)); sh(f'cp /sdcard/Download/{f} {DATA}/files/old.mirabackup; chown $(stat -c %u:%g {DATA}) {DATA}/files/old.mirabackup; restorecon -R {DATA}/files; am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/old.mirabackup -t application/octet-stream'); time.sleep(3); t = time.time(); press(w('import_button')); L = []
        for k in range(8):
            now = prefs(); L.append((round(time.time() - t, 1), len(now), sum(now.get(k) != v for k, v in before.items())))
            if k == 3: press(w('go_home'), 0)
            time.sleep(1.5)
        note(f'stored {q}', L[-1][2] == 0, L)
        say('after the import', sh(SEE)); say(sh('logcat -d | grep -i "SharedPref\\|avc\\|Couldn.t\\|AndroidRuntime\\|Killing\\|Start proc.*mira\\|Force stop\\|/Mira" | grep -v "gms\\|google" | tail -60'))
    def back():
        f = next((x.strip() for x in sh('ls /sdcard/Download').split('\n') if 'mirabackup' in x), None); note('a backup from 0.4.0', f)
        reset({'icon_shape': 'CIRCLE'}); sh(f'cp /sdcard/Download/{f} {DATA}/files/old.mirabackup; chown $(stat -c %u:%g {DATA}) {DATA}/files/old.mirabackup; restorecon -R {DATA}/files; am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/old.mirabackup -t application/octet-stream'); time.sleep(3); record('that backup'); press(w('import_button')); time.sleep(3); record('brought back'); press(w('go_home')); time.sleep(4)
        now = prefs(); lost = {k: (v, now.get(k)) for k, v in before.items() if now.get(k) != v}; note('all of it is back', not lost, lost)
        if lost: say('it says', now, sh(f'ls -laZ {DATA}/shared_prefs; date; ps -A -Z | grep {N}'), sh("logcat -v threadtime -d | grep -v 'gms\\|chatty\\|EGL\\|OpenGL' | grep -i 'mira\\|SharedPref\\|avc\\|Couldn.t\\|AndroidRuntime\\|Killing\\|Start proc\\|Force stop' | tail -120"))
        scenes('from the backup', ('home', 'page2', 'drawer', 'folder')); page('themes', 2); record('themes from the backup')
    guard('back', back)
    def chain(q):
        # The same steps as above, as closely one after the other as there.
        page('themes'); press('From before.*', 4); a = press(w('theme_apply')); press(w('go_home')); time.sleep(3); scenes(f'chain {q}', ('home', 'drawer')); f = next((x.strip() for x in sh('ls /sdcard/Download').split('\n') if 'mirabackup' in x), None)
        reset({'icon_shape': 'CIRCLE'}); t0 = sh('date "+%m-%d %H:%M:%S.000"').strip(); sh(f'cp /sdcard/Download/{f} {DATA}/files/old.mirabackup; chown $(stat -c %u:%g {DATA}) {DATA}/files/old.mirabackup; restorecon -R {DATA}/files; am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/old.mirabackup -t application/octet-stream'); time.sleep(3); record('that backup'); press(w('import_button')); L = []
        for k in range(4): now = prefs(); L.append((len(now), sum(now.get(k) != v for k, v in before.items()))); time.sleep(.7)
        record('brought back'); press(w('go_home')); time.sleep(4); now = prefs(); L.append((len(now), sum(now.get(k) != v for k, v in before.items()))); note(f'chain {q}', L[-1][1] == 0, L)
        if L[-1][1]: say(sh(f'ls -laZ {DATA} {DATA}/shared_prefs {DATA}/files; ps -A -Z | grep {N}; date; cat {XML}')); say(sh(f"logcat -v threadtime -d -T '{t0}' | grep -v 'gms\\|chatty\\|EGL\\|OpenGL' | grep -i 'mira\\|SharedPref\\|avc\\|Couldn.t\\|AndroidRuntime\\|Killing\\|Start proc\\|Force stop' | tail -90"))
    sh('logcat -G 16M')
    def fresh_chain(q):
        # The first one after an installation is the one that went wrong.
        say(q, adb('install', '-r', 'new.apk', t=180).strip()[-20:]); time.sleep(5); d.press('home'); time.sleep(5); chain(q)
    for q in range(14): guard(f'chain {q}', lambda: fresh_chain(q))

LANGS = 'de ar ja hi ru fr es it nl pl pt-BR hr eo in ko tr uk vi zh-CN zh-TW'.split()
def langs():
    P = ['home_widgets', 'home_names', 'home_indicator', 'icons', 'themes', 'wallpaper', 'weather', 'cards', 'badges', 'menu', 'dock', 'drawer_colours', 'about']
    for q, l in enumerate(LANGS):
        if q % M != K - 1: continue
        def one():
            reset({'badge_style': 'COUNT', 'badge_auto_color': False, 'drawer_cards': True}); say(l, sh(f'cmd locale set-app-locales {N} --user 0 --locales {l}')); time.sleep(1)
            for p in P:
                at = 0; last = None
                for j in range(4):
                    page(p, at); x = shot(); r = tree()
                    if last is not None and differ(x, last) < .002: break
                    last = x; save(x, f'{l} {p} {j}'); c = [(label(n)[:40], box(n)) for n in mine(r) if n.get('text') and (box(n)[0] < 0 or box(n)[2] > W)]
                    if c: say(l, p, j, 'out of the screen', c)
                    at += 6
            theme(9); save(shot(), f'{l} theme'); d.swipe(W // 2, int(H * .8), W // 2, int(H * .2), .4); time.sleep(.6); save(shot(), f'{l} theme below'); home(1); d.long_click(W // 2, int(H * .52), .9); time.sleep(1.2); save(shot(), f'{l} editor'); d.press('back'); save(SEE['popup'](), f'{l} popup')
        guard('language ' + l, one)
        sh(f'cmd locale set-app-locales {N} --user 0 --locales ""')

def switch():
    """From one language to another, while the home screen is seen, while it is not, and just as Mira starts."""
    WORDS = dict(de='Suche', it='Ricerca', fr='Recherche', es='Búsqueda', en='Search')
    def to(l): sh(f'cmd locale set-app-locales {N} --user 0 --locales {l}')
    def shows():
        r = tree(); t = [label(n) for n in mine(r)]; return next((l for l, x in WORDS.items() if x in t), None), t[:6]
    def look(way, l):
        home(1.5); a, t = shows(); note(f'{way}: {l}', a == l, t)
        if a == l: return
        record(f'{way} {l} shows {a}'); say(sh('dumpsys activity activities | grep -n -A75 "ActivityRecord.*LauncherActivity" | grep -i -E "Record|config|state|locale" | cut -c1-400 | head -40')); say(sh(f'cmd locale get-app-locales {N}')); time.sleep(6); say('later', shows()[0]); page('about'); home(1.5); say('after another window', shows()[0]); d.press('home'); time.sleep(2); say('after home again', shows()[0])
    for q in range(2):
        for l in ('de', 'it', 'fr', 'es'):
            # Android ends Mira while another app is in use, and the language is changed before it is started again.
            home(1); sh('am start -W -a android.settings.SETTINGS'); time.sleep(2.5); was = sh(f'pidof {N}').strip(); sh(f'kill -9 {was}'); time.sleep(1); say('ended', was, 'now', sh(f'pidof {N}').strip(), sh('dumpsys activity activities | grep -c "ActivityRecord.*LauncherActivity"').strip()); to(l); time.sleep(1); look(f'{q} ended', l)
    for q in range(3):
        for l in ('de', 'it', 'fr', 'es'):
            home(1); to(l); time.sleep(2); look(f'{q} seen', l)
        for l in ('de', 'it', 'fr', 'es'):
            page('about'); to(l); time.sleep(1.5); look(f'{q} not seen', l)
        for l in ('de', 'it', 'fr', 'es'):
            page('about'); to('""'); reset({'badge_style': 'COUNT'}); to(l); time.sleep(1); page('icons'); page('about'); look(f'{q} starting', l)
    to('""')

def tongue():
    """What becomes of a change of language, step by step, for Mira and for an app of the phone."""
    CLOCK = 'com.google.android.deskclock'
    def has(p): return re.sub(r'.*are ', '', sh(f'cmd locale get-app-locales {p}').strip())
    def pid(p): return sh(f'pidof {p}').strip()
    def follow(p, l, tag):
        sh('logcat -c'); was = (has(p), pid(p)); o = sh(f'cmd locale set-app-locales {p} --user 0 --locales {l} 2>&1; echo code $?').strip(); t0 = time.time(); seen_ = []
        for _ in range(8): seen_.append((round(time.time() - t0, 1), has(p), pid(p))); time.sleep(.5)
        ok = seen_[-1][1] == f'[{l}]'; note(f'{tag}: {l}', ok, (was, repr(o), seen_))
        if not ok: say(sh('logcat -d -v time | grep -i -E "locale|ActivityTaskManager|WindowManager: Relaunch|AndroidRuntime|app.miralauncher" | cut -c1-260 | tail -40'))
    def words(tag): r = tree(); say(tag, focus(), [label(n) for n in r.iter('node') if label(n)][:8])
    for q in range(2):
        for l in ('de', 'it', 'fr', 'es'): home(1); follow(N, l, f'{q} home in front'); words('shows')
        for l in ('de', 'it', 'fr', 'es'): page('about'); follow(N, l, f'{q} settings in front'); words('shows'); home(1.5); words('home shows')
        for l in ('de', 'it'): page('about'); time.sleep(4); follow(N, l, f'{q} settings in front for a while'); words('shows'); home(1.5); words('home shows')
        for l in ('de', 'it'): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 3'); time.sleep(1.5); follow(N, l, f'{q} a theme in front'); words('shows'); home(1.5); words('home shows')
        for l in ('de', 'it', 'fr', 'es'): sh(f'am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p {CLOCK}'); time.sleep(1.5); follow(CLOCK, l, f'{q} the clock in front'); words('shows'); home(1)
        for l in ('de', 'it', 'fr', 'es'): sh('am start -W -a android.settings.SETTINGS'); time.sleep(1.5); follow(N, l, f"{q} the phone's settings in front"); words('shows'); home(1.5); words('home shows')

def speech():
    """Changes of language the way people make them: the phone's settings are in front, and Mira was last seen with its home screen or its settings."""
    WORDS = dict(de=('Suche', 'Hilfe und Info'), it=('Ricerca', 'Guida e informazioni'), fr=('Recherche', 'Aide et à propos'), es=('Búsqueda', 'Ayuda e información'), en=('Search', 'Help and about'))
    def has(): return re.sub(r'.*are ', '', sh(f'cmd locale get-app-locales {N}').strip())
    def pid(): return sh(f'pidof {N}').strip()
    def phone(s): sh('am start -W -a android.settings.SETTINGS'); time.sleep(s)
    def shows(k): t = [label(n) for n in mine(tree())]; return next((l for l, x in WORDS.items() if x[k] in t), None), t[:7]
    def to(l, tag):
        was = pid(); o = sh(f'cmd locale set-app-locales {N} --user 0 --locales {l} 2>&1').strip(); time.sleep(1.5); note(f'{tag}: {l} is taken', has() == f'[{l}]', (o[:200], was, pid())); return was
    for q in range(3):
        for l in ('de', 'it', 'fr', 'es'):
            home(1); phone(2); was = to(l, f'{q} after the home screen'); time.sleep(4); say('process', was, '->', pid()); home(2); a, t = shows(0); note(f'{q} after the home screen: {l} is shown', a == l, t)
        for l in ('de', 'it', 'fr', 'es'):
            page('about'); phone(2); was = to(l, f'{q} after the settings'); time.sleep(4); say('process', was, '->', pid()); home(2); a, t = shows(0); note(f'{q} after the settings: {l} is shown', a == l, t)
            page('about'); time.sleep(1); a, t = shows(1); note(f'{q} after the settings: {l} is shown there too', a == l, t)
        for l in ('de', 'it', 'fr', 'es'):
            page('about'); was = to(l, f'{q} with the settings seen'); time.sleep(1); a, t = shows(1); note(f'{q} with the settings seen: {l} is shown', a == l, t); home(2); a, t = shows(0); note(f'{q} with the settings seen: {l} is shown at home', a == l, t); phone(6); say('process', was, '->', pid())
        for l, m in (('de', 'it'), ('fr', 'es')):
            home(1); phone(1); to(l, f'{q} one of two'); to(m, f'{q} two of two'); home(2); a, t = shows(0); note(f'{q} two of two: {m} is shown', a == m, t); phone(6)
    say(sh(f'dumpsys activity exit-info {N} | grep -E "reason|timestamp" | head -60'))

def waking():
    """What Android and Mira say to each other when Mira starts with another language than its home screen had."""
    WORDS = dict(de='Suche', it='Ricerca', fr='Recherche', es='Búsqueda', en='Search')
    def shows(): t = [label(n) for n in mine(tree())]; return next((l for l, x in WORDS.items() if x in t), None)
    say(sh(f'dumpsys package {N} | grep versionName'))
    for q in range(2):
        for l in ('de', 'it', 'fr'):
            home(1); sh('am start -W -a android.settings.SETTINGS'); time.sleep(2.5); was = sh(f'pidof {N}').strip(); sh(f'kill -9 {was}'); time.sleep(1); o = sh(f'cmd locale set-app-locales {N} --user 0 --locales {l} 2>&1').strip(); time.sleep(1); between = sh(f'pidof {N}').strip()
            sh('logcat -G 16M; logcat -c'); t0 = time.time(); d.press('home'); S = []
            for w_ in (1, 1, 2, 4): time.sleep(w_); S.append((round(time.time() - t0, 1), shows()))
            note(f'{q} {l}', S[-1][1] == l, (o[:200], was, between, sh(f'pidof {N}').strip(), S))
            say(sh(f"logcat -d -v time -b main,system,crash,events | grep -E 'Mira|locale|Locale|LauncherActivity|LocaleManager|app.miralauncher|onfigurationC' | grep -v 'avc:\\|SQLiteLog' | cut -c1-330 | head -60"))
            say(sh(f"dumpsys activity processes | grep -A60 'ProcessRecord.*app.miralauncher' | grep -i -E 'config|locale' | cut -c1-300 | head -12"))

def unsaved():
    """What an import does if the settings file belongs to root: that is how it is left if Mira is just writing while the script puts another there."""
    import common as C
    whole = C.changed
    reset({'icon_shape': 'HEXAGON', 'badge_style': 'COUNT', 'drawer_cards': True}); before = prefs(); page('backup'); press(w('back_up')); time.sleep(1); press(w('save'), 0); time.sleep(2); press('save', 0, None); time.sleep(3); f = next((x.strip() for x in sh('ls /sdcard/Download').split('\n') if 'mirabackup' in x), None); say('backup', f)
    def one(tag, bad):
        # As Mira does it to write: the file gets another name first.
        C.changed = (lambda more, base: (whole(more, base), f'mv {XML} {XML}.bak; ' + C.PUT)[1]) if bad else whole
        try: reset({'icon_shape': 'CIRCLE'})
        finally: C.changed = whole
        say(tag, sh(f'ls -laZ {DATA}/shared_prefs/mira*')); sh('logcat -c'); sh(f'cp /sdcard/Download/{f} {DATA}/files/old.mirabackup; chown $(stat -c %u:%g {DATA}) {DATA}/files/old.mirabackup; restorecon -R {DATA}/files; am start -W -n {N}/.settings.ImportActivity -a android.intent.action.VIEW -d file://{DATA}/files/old.mirabackup -t application/octet-stream'); time.sleep(3); press(w('import_button')); time.sleep(3); record(tag + ' import'); press(w('go_home')); time.sleep(4); record(tag + ' home'); now = prefs(); lost = {k: (v, now.get(k)) for k, v in before.items() if now.get(k) != v}
        note(f'{tag}: stored', not lost, lost); say(sh('logcat -d | grep -i "SharedPref\\|avc.*mira\\|Couldn.t" | tail -12'))
    for q in range(3): guard(f'{q} usual', lambda: one(f'{q} usual', False)); guard(f"{q} root's", lambda: one(f"{q} root's", True))

def owner():
    """Whether it is the label of its files alone that keeps Mira from opening its database: taken away, given back, taken away again."""
    own = sh(label_of(DATA)).strip(); less = 'u:object_r:app_data_file:s0'; say('own label', own)
    def now(tag, want):
        say(sh(f'ls -dZ {DATA} {DATA}/databases {DATA}/databases/* {DATA}/shared_prefs')); sh('logcat -b crash -c'); sh('am force-stop com.google.android.apps.nexuslauncher'); say(sh(f'am start -W -n {N}/.ui.LauncherActivity')); time.sleep(3); f = focus(); c = sh('logcat -b crash -d'); note(tag, ('SQLiteCantOpen' in c) == want and (want or N in f), (f, re.findall(r'[^\n]*Exception[^\n]*', c)[:2])); d.press('back'); sh('logcat -b crash -c')
    now('as it is', False)
    for i in range(3):
        swap(f'chcon -R {less} {DATA}/databases'); now(f'{i} without the label it cannot be opened', True)
        swap(f'chcon -R {own} {DATA}/databases'); now(f'{i} with the label it can', False)
    for i in range(3): reset({'icon_shape': 'CIRCLE'}); now(f'{i} after a reset', False)

begin(); globals()[part](); say('done in', int(time.time() - T0), 's')
