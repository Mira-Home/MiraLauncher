from common import *
"""What a still picture of a setting cannot show: gestures, actions, searching, editing, backups, starting."""
R = []; A = 'action:'; EMPTY = (W // 2, int(H * .52))
def note(name, ok, about='', pic=True):
    p = save(shot(), ('does ' if ok else 'does NOT ') + name) if pic else None; R.append(dict(name=name, ok=bool(ok), about=str(about)[:600], pic=p)); say('ok ' if ok else 'NOT', name, str(about)[:300]); json.dump(R, open('out/does.json', 'w'), indent=1)
def check(name, more, f):
    if time.time() - T0 > LIMIT: return say('OUT OF TIME', name)
    try: reset(more); home(1.5); r = f(); ok, about = r if isinstance(r, tuple) else (r, ''); note(name, ok, about)
    except Exception: note(name, False, 'script: ' + traceback.format_exc()[-400:])
    c = crashes()
    if c: note(name + ' CRASH', False, c)
def drawer_open(r=None): return find('Tools', r) is not None and find('Google', r) is not None
def keyboard(): return 'mInputShown=true' in sh('dumpsys input_method')
def names(r=None): return texts(r if r is not None else tree())
def pinch(inward, turn=0):
    cx, cy = EMPTY; a, b = (300, 90) if inward else (90, 300); f = d(className='android.widget.FrameLayout', packageName=N)
    if turn: f.gesture((cx - 260, cy), (cx + 260, cy), (cx, cy - 260 * turn), (cx, cy + 260 * turn), steps=40)
    else: f.gesture((cx - a, cy), (cx + a, cy), (cx - b, cy), (cx + b, cy), steps=25)
def two(up): y = EMPTY[1]; e = y - 450 if up else y + 450; d(className='android.widget.FrameLayout', packageName=N).gesture((W // 2 - 150, y), (W // 2 + 150, y), (W // 2 - 150, e), (W // 2 + 150, e), steps=12)
def swipe(dx, dy): x, y = EMPTY; d.swipe(x - dx, y - dy, x + dx, y + dy, .1)
def tapswipe(dy): x, y = EMPTY; d.click(x, y); time.sleep(.06); d.swipe(x, y, x, y + dy, .08)
G = {'swipe_up': lambda: swipe(0, -350), 'swipe_down': lambda: swipe(0, 350), 'double_tap': lambda: d.double_click(*EMPTY, .08), 'double_tap_swipe_up': lambda: tapswipe(-600), 'double_tap_swipe_down': lambda: tapswipe(600), 'swipe_left': lambda: swipe(-350, 0), 'swipe_right': lambda: swipe(350, 0),
     'two_finger_up': lambda: two(True), 'two_finger_down': lambda: two(False), 'pinch_in': lambda: pinch(True), 'pinch_out': lambda: pinch(False), 'rotate_cw': lambda: pinch(None, 1), 'rotate_ccw': lambda: pinch(None, -1), 'home': lambda: d.press('home')}
def gestures():
    for k, f in G.items():
        def do():
            # Mira may be in front so soon after its start that the first press on Home, meant to go there, already opened the drawer.
            was = drawer_open(); f(); time.sleep(1.5); now = drawer_open()
            # Sideways swipes only count where there is no page to go to.
            if k == 'swipe_left' and not now: f(); time.sleep(1.5); now = drawer_open()
            return was != now, (was, now)
        check('gesture ' + k, {f'gesture_{k}': A + 'APP_DRAWER', **({'desktop_pages': 1} if k in ('swipe_left', 'swipe_right') else {})}, do)
def actions():
    sh(f'settings put secure enabled_accessibility_services {N}/.service.ActionService; settings put secure accessibility_enabled 1'); time.sleep(2)
    want = {'APP_DRAWER': drawer_open, 'APP_SEARCH': keyboard, 'WEB_SEARCH': None, 'VOICE_SEARCH': None, 'ASSISTANT': None, 'EXPAND_NOTIFICATIONS': lambda: 'NotificationShade' in focus() or find('Clear all|Silent|Manage|No notifications', pkg='com.android.systemui') is not None, 'EXPAND_QUICK_SETTINGS': lambda: 'NotificationShade' in focus(), 'RECENT_APPS': lambda: 'miralauncher.ui' not in focus(), 'PREVIOUS_APP': None, 'POWER_MENU': None, 'SCREENSHOT': None,
        'SHOW_PREVIEWS': None, 'DEFAULT_PAGE': None, 'NEXT_PAGE': None, 'PREVIOUS_PAGE': None, 'GO_TO_PAGE:1': None, 'FEED': None, 'TOGGLE_DOCK': None, 'TOGGLE_STATUS_BAR': None, 'TOGGLE_NIGHT_MODE': None, 'TOGGLE_LOCK': None, 'WIDGETS': None, 'WALLPAPER': None, 'SETTINGS': lambda: '.settings.Settings' in focus(), 'RESTART': None, 'LOCK_SCREEN': lambda: 'Awake' not in sh('dumpsys power | grep mWakefulness=')}
    def through_service(a, seen):
        """The tool that reads the screen makes Android turn off all other accessibility services, so it has to be gone meanwhile."""
        def do():
            if a == 'PREVIOUS_APP': sh('am start -W -n com.android.settings/.Settings'); time.sleep(1.5); sh('input keyevent HOME'); time.sleep(1.5)
            sh('rm -rf /sdcard/Pictures/Screenshots'); d.stop_uiautomator(); time.sleep(1)
            sh(f'settings delete secure enabled_accessibility_services; sleep 1; settings put secure enabled_accessibility_services {N}/.service.ActionService; settings put secure accessibility_enabled 1'); time.sleep(3)
            on = N in sh('dumpsys accessibility | grep -A3 "Bound services"'); sh(f'am start -a app.miralauncher.ACTION --es action {a}'); time.sleep(3); got = seen(); f = focus(); sh('screencap -p /data/local/tmp/s.png'); adb('pull', '/data/local/tmp/s.png', f'out/service_{a}.png')
            sh('input keyevent WAKEUP; wm dismiss-keyguard; input keyevent BACK'); return got, f'service on: {on}, {f}'
        check('action ' + a, {'allow_automation': True}, do)
    for a, seen in {'RECENT_APPS': lambda: 'miralauncher.ui' not in focus(), 'PREVIOUS_APP': lambda: 'com.android.settings' in focus(), 'POWER_MENU': lambda: 'GlobalActions' in sh('dumpsys window windows') or 'ActionsDialog' in sh('dumpsys window windows'), 'SCREENSHOT': lambda: '.png' in sh('ls /sdcard/Pictures/Screenshots'), 'LOCK_SCREEN': lambda: 'Awake' not in sh('dumpsys power | grep mWakefulness=')}.items(): want.pop(a); through_service(a, seen)
    for a, w in want.items():
        def do():
            # Android turns the service off whenever Mira is stopped by force.
            sh(f'settings delete secure enabled_accessibility_services; sleep 1; settings put secure enabled_accessibility_services {N}/.service.ActionService; settings put secure accessibility_enabled 1'); time.sleep(3); pid = sh(f'pidof {N}').strip()
            if a in ('DEFAULT_PAGE', 'GO_TO_PAGE:1', 'PREVIOUS_PAGE'): swipe(-350, 0); time.sleep(1)
            if a == 'RESTART': sh('logcat -b events -c')
            b = shot(); d.double_click(*EMPTY, .08); time.sleep(2); x = differ(b, shot()); return (w() if w else 'LauncherActivity' in sh('logcat -d -b events | grep wm_on_create_called') if a == 'RESTART' else x > (.0004 if a == 'TOGGLE_STATUS_BAR' else .001)) and find('Permission needed') is None, f'{focus()} changed {x:.4f}'
        check('action ' + a, {'gesture_double_tap': A + a}, do); d.screen_on(); sh('wm dismiss-keyguard'); d.press('back')
    def auto(): sh(f'am start -a app.miralauncher.ACTION --es action APP_DRAWER'); time.sleep(2); return drawer_open()
    check('automation allowed', {'allow_automation': True}, auto); check('automation refused', {'allow_automation': False}, lambda: not auto())
    sh('settings put secure accessibility_enabled 0; settings delete secure enabled_accessibility_services')
def going():
    def inf():
        swipe(350, 0); time.sleep(1); return find('Things') is None, names()
    check('infinite scroll on', {'desktop_infinite_scroll': True}, inf); check('infinite scroll off', {}, lambda: (lambda x: (not x[0], x[1]))(inf()))
    check('default page 2', {'desktop_default_page': 1}, lambda: find('Things') is None)
    def drag_icon(): n = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .5 < box(n)[1] < H * .8 and label(n) and label(n) != 'Things'][0]; t = label(n); a = mid(box(n)); d.touch.down(*a); time.sleep(.9); [(d.touch.move(a[0], a[1] - i * 40), time.sleep(.03)) for i in range(1, 11)]; time.sleep(.5); save(shot(), 'dragging'); d.touch.up(a[0], a[1] - 400); time.sleep(1); m = find(re.escape(t)); return t, a, mid(box(m)) if m is not None else None
    check('icon can be moved', {}, lambda: (lambda t, a, b: (b is not None and b[1] < a[1] - 100, (t, a, b)))(*drag_icon())); check('locked desktop keeps icons', {'desktop_lock': True}, lambda: (lambda t, a, b: (b == a, (t, a, b)))(*drag_icon()))
    def remove():
        n = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .5 < box(n)[1] < H * .8 and label(n) != 'Things' and label(n)][0]; d.long_click(*mid(box(n)), .8); time.sleep(1); tap(find('remove')); time.sleep(.8); return find('undo') is not None
    check('undo bar', {}, remove); check('no undo bar', {'desktop_undo_bar': False}, lambda: not remove())
    check('search bar opens the drawer', {'search_bar_action': A + 'APP_DRAWER'}, lambda: (tap([n for n in mine(tree()) if box(n)[3] < H * .2 and n.get('clickable') == 'true'][0]), time.sleep(1.3), drawer_open())[-1])
    def from_drawer():
        up(); tap(find('Settings')); time.sleep(3); f = focus(); d.press('back'); time.sleep(2); return f, drawer_open()
    check('drawer closes after opening', {}, lambda: (lambda f, o: ('settings' in f and not o, f))(*from_drawer())); check('drawer stays after opening', {'drawer_close_on_launch': False}, lambda: (lambda f, o: ('settings' in f and o, f))(*from_drawer()))
    def scrolled(): up(); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .15); time.sleep(1); a = names(); d.press('home'); time.sleep(1); up(); b = names(); return a == b, (a[:6], b[:6])
    check('drawer remembers', {'drawer_remember_position': True, 'drawer_cols': 2}, scrolled); check('drawer starts at the top', {'drawer_cols': 2}, lambda: (lambda x: (not x[0], x[1]))(scrolled()))
    check('drawer keyboard', {'drawer_search_autofocus': True}, lambda: (up(), time.sleep(1), keyboard())[-1]); check('no drawer keyboard', {}, lambda: (up(), time.sleep(1), not keyboard())[-1])
    def pull(): up(); d.swipe(W // 2, int(H * .35), W // 2, int(H * .75), .15); time.sleep(1.3); return drawer_open(), keyboard()
    check('pull down closes the drawer', {}, lambda: (lambda x: (not x[0], x))(pull())); check('pull down searches', {'drawer_pull_down': 'SEARCH'}, lambda: (lambda x: (x[1], x))(pull()))
    def follow():
        """How far up the first icon of the drawer is while the finger is still down, compared with where it ends."""
        d.touch.down(*EMPTY); [d.touch.move(EMPTY[0], EMPTY[1] - i * 40) for i in range(1, 25)]; time.sleep(.6); note('drawer under the finger ' + str(prefs().get('drawer_follow_finger')), True); n = find('Tools'); y = box(n)[1] if n is not None else None
        d.touch.up(EMPTY[0], EMPTY[1] - 960); time.sleep(1.2); n = find('Tools'); return y, box(n)[1] if n is not None else None
    check('drawer follows the finger', {}, lambda: (lambda y: (y[0] is not None and y[0] != y[1], y))(follow())); check('drawer does not follow', {'drawer_follow_finger': False}, lambda: (lambda y: (y[0] is None or y[0] == y[1], y))(follow()))
    for a in ('SYSTEM', 'REVEAL', 'SCALE', 'SLIDE_UP', 'SLIDE_LEFT', 'FADE', 'NONE'): check('app opens with ' + a, {'app_open_animation': a}, lambda: (tap(find('Settings') if find('Settings') is not None else [n for n in mine(tree()) if n.get('clickable') == 'true' and box(n)[1] > H * .8][0]), time.sleep(3), N not in focus())[-1])
    check('second dock page', {'dock_pages': 2}, lambda: (lambda a: (d.swipe(int(W * .85), int(H * .9), int(W * .1), int(H * .9), .1), time.sleep(1), differ(a, shot()) > .004)[-1])(shot()))
    def inside(): tap(find('Things')); time.sleep(1); n = find('Inside'); (tap(n), time.sleep(1)) if n is not None else None; r = tree(); return n is not None, names(r)
    check('folder in a folder', {}, inside)
    check('newly installed app', {'auto_add_apps': True}, lambda: (adb('uninstall', 'me.iacn.mbestyle'), adb('install', next('packs/' + f for f in os.listdir('packs') if 'mbestyle' in f), t=120), time.sleep(5), swipe(-350, 0), time.sleep(1), (True, names()))[-1])
def searching():
    def typed(q, w):
        def do(): search_open(); d.send_keys(q, clear=True); time.sleep(2); t = names(); return any(re.search(w, x, re.I) for x in t), t[:25]
        return do
    for q, w in {'12*3+4': r'\b40\b', '5 km in miles': r'3[.,]1', '20 c in f': r'\b68\b', '15% of 80': r'\b12\b', 'wifi': 'wi-?fi|internet', 'yt': 'youtube', 'setings': 'settings', 'bt': 'bluetooth', 'chrme': 'chrome', '1Z999AA10123456784': 'ups|parcel|track'}.items(): check('search ' + q, {}, typed(q, w))
    check('no sums', {'search_calculator': False}, lambda: (lambda x: (not x[0], x[1]))(typed('12*3+4', r'^=?\s*40$')())); check('no units', {'search_units': False}, lambda: (lambda x: (not x[0], x[1]))(typed('5 km in miles', r'3[.,]1')()))
    sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:; content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Zelda Walker'")
    check('contacts', {'search_contacts': True}, typed('zelda', 'zelda walker')); check('no contacts', {}, lambda: (lambda x: (not x[0], x[1]))(typed('zelda', 'zelda walker')()))
    for e in ('SYSTEM', 'DUCKDUCKGO', 'GOOGLE', 'BING', 'STARTPAGE', 'BRAVE', 'ECOSIA'):
        def go(): search_open(); d.send_keys('blue whale', clear=True); time.sleep(1); d.press('enter'); time.sleep(3); s = re.findall(r'dat=(\S+)', sh('dumpsys activity activities | grep -E "Intent.*dat=" | head -5')); return N not in focus(), (focus(), s[:3])
        check('web search ' + e, {'search_provider': e}, go)
    check('search buttons for more places', {'search_more_providers': ['STORE', 'YOUTUBE', 'MAPS', 'WIKIPEDIA']}, typed('blue whale', 'maps|youtube|wiki'))
    for t in ('FREQUENT', 'RECENT', 'NEW', 'NONE'): check('before typing ' + t, {'search_default_tab': t}, lambda: (search_open(), time.sleep(.5), (True, names()))[-1])
    def remembered(more):
        def do():
            search_open(); d.send_keys('blue whale', clear=True); time.sleep(1); d.press('enter'); time.sleep(3); home(1); search_open(); t = names(); note('searches ' + str(more), True); return 'blue whale' in t, t[:20]
        return do
    check('searches are remembered', {'search_history': True}, remembered(True)); check('searches are not remembered', {}, lambda: (lambda x: (not x[0], x[1]))(remembered(False)()))
    check('search window', {'search_window': True, 'search_corner_radius': 40}, typed('c', 'c')); check('search with cards', {'search_cards': True}, typed('chrome', 'chrome')); check('one row', {'search_one_row': True}, typed('c', 'c'))
    check('search in the drawer', {'drawer_search_buttons': ['VOICE', 'GOOGLE', 'STORE']}, lambda: (up(), tap(find('Search apps.*|Search')), time.sleep(1), d.send_keys('chr', clear=True), time.sleep(1.5), (find('Chrome') is not None, names()[:20]))[-1])
def editing():
    def held(t, more=''):
        n = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .5 < box(n)[1] < H * .8 and label(n) and label(n) != 'Things'][0]; a = mid(box(n)); d.touch.down(*a); time.sleep(.9)
        for i in range(1, 9): d.touch.move(a[0], a[1] - i * 45); time.sleep(.04)
        time.sleep(.8); save(shot(), 'does dragging ' + t); r = names(); d.touch.move(*a); time.sleep(.5); d.touch.up(*a); time.sleep(1); return {'Remove', 'Info'} <= set(r), r[:25]
    check('targets while dragging', {}, lambda: held('with targets')); check('no targets while dragging', {'drag_targets': False}, lambda: (lambda x: (not x[0], x[1]))(held('without targets')))
    def shortcut():
        # Contacts asks which one. Some others have only a single thing to offer and do not ask.
        d.long_click(*EMPTY, .8); time.sleep(1.4); tap(find('widgets')); time.sleep(2.5)
        for i in range(12):
            n = next((n for n in mine(tree()) if re.match('Contacts, .*shortcut', label(n)) and box(n)[3] < H * .6), None)
            if n is not None: break
            d.swipe(W // 2, int(H * .8), W // 2, int(H * .35), .3); time.sleep(.6)
        if n is None: return False, 'no app offers a shortcut'
        note('widget list with shortcuts', True); tap(n); time.sleep(1.5); r = tree(); note('shortcuts of an app', True, names(r)[:20]); m = None
        for i in range(8):
            m = next((m for m in mine(r) if label(m) == 'Shortcut' and box(m)[3] < H * .95), None)
            if m is not None: break
            d.swipe(W // 2, int(H * .7), W // 2, int(H * .4), .3); time.sleep(.8); r = tree()
        if m is None: return False, names(r)[:25]
        b = box(m); d.click(b[0] + 60, b[1] - 60); time.sleep(3); f = focus(); note('the app asks what the shortcut is to', True, f); return N not in f, f
    check('shortcuts of other apps', {}, shortcut)
    def backs_out():
        was = len(names()); ok, f = shortcut(); d.press('back'); time.sleep(1.5); r = names(); d.press('home'); time.sleep(1); return ok and len(names()) == was, (f, r[:12], names()[:20])
    check('a shortcut that is given up', {}, backs_out)
    def menu(t, press): n = find(t); d.long_click(*mid(box(n)), .8); time.sleep(1); m = find(press); (tap(m), time.sleep(1.3)) if m is not None else None; return m is not None
    check('edit an app', {}, lambda: (lambda t: (menu(re.escape(t), 'edit'), names()))(next(label(n) for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .5 < box(n)[1] < H * .75 and label(n) != 'Things')))
    check('edit a folder', {}, lambda: (menu('Things', 'edit( folder)?'), names()))
    def rename():
        menu('Things', 'edit( folder)?'); d(className='android.widget.EditText').set_text('Renamed'); b = find('ok|save|done'); tap(b) if b is not None else None; time.sleep(1.2); return find('Renamed') is not None, names()
    check('rename a folder', {}, rename)
    def editor(): d.long_click(*EMPTY, .8); time.sleep(1.4); return names()
    check('editor', {}, lambda: (True, editor()))
    for t in ('widgets', 'wallpaper', 'launcher settings|settings', 'edit pages'): check('editor ' + t, {}, lambda: (editor(), (lambda n: (tap(n), time.sleep(2.2), (True, (focus(), names()[:20])))[-1] if n is not None else (False, names()))(find(t)))[-1])
    def widget():
        editor(); tap(find('widgets')); time.sleep(2); note('widget list', True); n = find('Clock|Calendar'); tap(n); time.sleep(1.5); note('widgets of an app', True); return True
    check('widgets', {}, widget)
    def folder():
        L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .5 < box(n)[1] < H * .75 and label(n) and label(n) != 'Things']; a, b = mid(box(L[0])), mid(box(L[1])); d.touch.down(*a); time.sleep(.9); [(d.touch.move(a[0] + (b[0] - a[0]) * i // 12, a[1] + (b[1] - a[1]) * i // 12), time.sleep(.04)) for i in range(1, 13)]; time.sleep(1); save(shot(), 'about to make a folder'); d.touch.up(*b); time.sleep(1.5); r = names(); return any(x.startswith('Folder with') for x in r), r
    check('make a folder', {}, folder)
def keeping():
    def theme(): page('themes'); note('themes page', True); tap(find('Glass.*')); time.sleep(2.5); return 'ImportActivity' in focus(), names()
    check('a theme opens', {}, theme)
    def save_backup(): page('backup'); tap(find('create backup')); time.sleep(1); tap(next(n for n in mine(tree()) if rid(n) == 'button1')); [time.sleep(1) for _ in range(20) if N in focus()]; time.sleep(2); b = find('save', pkg=None); f = focus(); (tap(b), time.sleep(2)) if b is not None else None; return b is not None and N in focus(), (f, sh('ls /sdcard/Download /sdcard/Documents'))
    check('back up to a file', {}, save_backup)
    def reset_all(): page('backup'); tap(find('reset.*')); time.sleep(1); note('reset question', True); tap(next(n for n in mine(tree()) if rid(n) == 'button1')); time.sleep(1.5); return prefs().get('drawer_cols') is None and prefs().get('desktop_cols') == 7, prefs()
    check('reset settings', {'desktop_cols': 7, 'drawer_cols': 7}, reset_all)
    def setup(): swap(f'rm -rf {DATA}/shared_prefs {DATA}/databases'); d.press('home'); time.sleep(4); return True
    def steps():
        setup(); seen = []
        for i in range(14):
            r = tree(); t = names(r); note(f'setup step {i}', True, t[:20]); seen.append(t[:3]); b = find('next|start fresh|get started|done|finish|skip|continue|let.s go|start using.*', r)
            if b is None or 'LauncherActivity' in focus() and i > 1: break
            tap(b); time.sleep(1.8)
        return 'LauncherActivity' in focus(), seen
    check('first setup', {}, steps)
    # Starting from nothing, as after a restart of the phone: with the profile that comes with the app, and without.
    for mode in ('verify', 'speed-profile', 'verify', 'speed-profile'):
        sh(f'cmd package compile --reset {N}; cmd package compile -f -m {mode} {N}', t=120); T = []
        for i in range(12): sh('am start -n com.android.settings/.Settings'); time.sleep(1); reset(); time.sleep(1.5); swap('logcat -c'); d.press('home'); time.sleep(4); s = sh('logcat -d -s ActivityTaskManager:I | grep Displayed'); m = re.findall(r'miralauncher/\S*LauncherActivity[^+]*\+(?:(\d+)s)?(\d+)ms', s); T.append(int(m[-1][0] or 0) * 1000 + int(m[-1][1])) if m else None; say(s) if i == 0 else None
        T.sort(); note(f'cold start {mode}', T, f'middle {T[len(T)//2] if T else 0} ms of {T}', pic=False)
    d.press('home'); time.sleep(1); sh(f'dumpsys gfxinfo {N} reset')
    for _ in range(8): up(); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .15); time.sleep(.5); d.press('home'); time.sleep(.5)
    note('frames', True, sh(f'dumpsys gfxinfo {N} | grep -E "Total frames|Janky|percentile" | head -8'), pic=False)
begin(); globals()[sys.argv[1].split()[1]](); say('done in', int(time.time() - T0), 's')
