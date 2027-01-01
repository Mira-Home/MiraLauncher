"""Nova's cards as they are when somebody uses them: games are installed and played, music plays, there are photos. What is on each card, and where does it lead?"""
import hashlib, urllib.request
from common import *
import common
common.LIMIT = 170 * 60
subprocess.run(['adb', 'root']); time.sleep(5); subprocess.run(['adb', 'wait-for-device']); sh('setenforce 0'); WHAT = PART.split(':')[1]
def get(f):
    for _ in range(3):
        try: urllib.request.urlretrieve('https://f-droid.org/repo/' + f, '/tmp/' + f); break
        except Exception as e: say('  no', f, e); time.sleep(5)
    say('install', f, subprocess.run(['adb', 'install', '-g', '/tmp/' + f], capture_output=True, text=True).stdout.strip()[-60:])
GAMES = {'com.shatteredpixel.shatteredpixeldungeon': 937, 'com.unciv.app': 1296, 'com.dozingcatsoftware.bouncy': 43, 'com.serwylo.retrowars': 70, 'name.boyle.chris.sgtpuzzles': 149, 'org.secuso.privacyfriendlysudoku': 101, 'org.secuso.privacyfriendly2048': 100}
def stored():
    t = sh(f'cat /data/data/{N}/shared_prefs/*.xml'); return sorted(set(re.findall(r'<[a-z]+ name="[^"]*(?:game|card|now|media|photo)[^"]*"[^>]*>', t, re.I)))
def down(): d.swipe(W//2, int(H*.74), W//2, int(H*.36), .35); time.sleep(.9)
def long_look(name, most=8):
    last = None
    for i in range(most):
        r = record(f'{name} {i}', wait=.3); t = pic()
        if last is not None and t.tobytes() == last: return
        last = t.tobytes(); down()
def feed(): home(); d.swipe(int(W*.08), int(H*.42), int(W*.92), int(H*.42), .12); time.sleep(3)
def outside(name):
    """Chrome asks its own questions at first. They are answered with no."""
    for i in range(5):
        time.sleep(2); b = find('use without an account|no thanks|not now|no, thanks|skip|got it|continue', tree())
        record(f'{name} {i}', wait=0)
        if b is None: break
        d.click(*mid(box(b)))
def follow(name, n=6):
    """What is there after a tap, for a while, and then back."""
    outside(name)
    for i in range(n): time.sleep(5); record(f'{name}, later {i}', wait=0)
    say('  activities', [l.strip()[:200] for l in sh('dumpsys activity activities | grep -E "Hist |dat=|topResumed"').splitlines()[:14]])
def spot(t):
    """Where a card is on this page, scrolling down to it."""
    for _ in range(10):
        n = find(t)
        if n is not None and 250 < box(n)[1] < H * .72: return mid(box(n))
        down()
    say('  no', t, 'on this page'); return None
def everywhere(tag):
    step(lambda: (go(['Cards']), long_look(tag + ' cards page')))
    step(lambda: (feed(), long_look(tag + ' feed')))
    step(lambda: (drawer(), record(tag + ' drawer')))
    step(lambda: (drawer(), tap('Search apps|Search'), record(tag + ' search, nothing typed')))
    step(lambda: (drawer(), tap('Search apps|Search'), d.send_keys('game', clear=True), record(tag + ' search for game', wait=3)))
    step(lambda: (sh(f'am start -n {N}/.NovaLauncher'), d.press('home'), time.sleep(1), d.press('home'), record(tag + ' home twice', wait=2)))
    home(); say('STORED', stored())
def steady():
    """Full screen games turn the screen and ask about it. After them, touches go through Android's own command."""
    for g in GAMES: sh(f'am force-stop {g}')
    sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0'); d.press('home'); time.sleep(2)
    d.swipe = lambda a, b, c, e, t=.3: sh(f'input swipe {int(a)} {int(b)} {int(c)} {int(e)} {int(t * 1000)}')
    d.click = lambda a, b: sh(f'input tap {int(a)} {int(b)}'); d.long_click = lambda a, b, t=.9: sh(f'input swipe {int(a)} {int(b)} {int(a)} {int(b)} {int(t * 1000)}')
    say('  screen now', d.window_size(), sh('dumpsys window | grep -E "mCurrentFocus|ImmersiveMode" | head -5').strip())
def all_on(card):
    """Every switch behind the gear on, and left like that."""
    for i in range(12):
        go(['Cards']); p = spot(card)
        if not p: return
        d.click(W - 94, p[1]); time.sleep(1.5); off = [x for x in row_list(tree()) if x[3] == 'false']
        if not off: break
        say('  on:', off[0][1]); d.click(*mid(off[0][2])); time.sleep(1.5); record(f'{card} switched on {off[0][0]}', wait=0)
    record(f'{card} gear, all on'); say('STORED', stored())
def gear(card, tag):
    """The gear of a card: every switch and row on that page, one after the other."""
    def reach():
        go(['Cards']); p = spot(card)
        if p: d.click(W - 94, p[1]); time.sleep(1.5)
        return p
    if not reach(): return
    long_look(f'{tag} {card} gear', 5); reach(); rows = [x for x in row_list(tree()) if not re.fullmatch('(?i)back|navigate up', x[0])]; say('GEAR', card, [(x[1], x[3]) for x in rows])
    for x in rows:
        def one():
            if not reach(): return
            b = see(x[1], tree())
            if not b: say('  lost', x[0]); return
            before = stored(); d.click(*mid(b)); record(f'{tag} {card} gear, {x[0]}', wait=1.5); say('  *', x[0], 'stored', sorted(set(stored()) ^ set(before)))
            if x[3] is None:
                for y in [y for y in row_list(tree()) if y[0] not in [z[0] for z in rows]][:10]: say('     there', y[1], y[3])
            d.press('back'); home(); feed(); record(f'{tag} feed after {card} {x[0]}'); drawer(); record(f'{tag} drawer after {card} {x[0]}')
            if x[3] is not None and reach(): # as it was
                b = see(x[1], tree()); b and d.click(*mid(b)); time.sleep(1)
        step(one)
def touch(card, where, tag):
    """Hold it, then tap it in a few places."""
    def reach(): (feed() if where == 'feed' else go(['Cards']) if where == 'cards page' else drawer()); return spot(card)
    def held():
        p = reach()
        if p: d.long_click(p[0], p[1] + 60, 1); record(f'{tag} {card} held in {where}', wait=1.5); d.press('back')
    step(held)
    for i, dy in enumerate((0, 170)):
        def one():
            p = reach()
            if p: d.click(W // 2 if dy else p[0], min(p[1] + dy, int(H * .9))); follow(f'{tag} {card} tapped in {where} ({i})', 6 if dy else 2)
        step(one)
back_to_start()
for p in ('READ_MEDIA_IMAGES', 'READ_MEDIA_VIDEO', 'READ_MEDIA_AUDIO', 'ACCESS_FINE_LOCATION', 'ACCESS_COARSE_LOCATION', 'POST_NOTIFICATIONS', 'READ_CALENDAR', 'BLUETOOTH_CONNECT'): sh(f'pm grant {N} android.permission.{p}')
sh(f'appops set {N} GET_USAGE_STATS allow; cmd notification allow_listener {N}/com.teslacoilsw.launcher.NotificationListener')
if WHAT == 'play':
    step(lambda: (feed(), down(), down(), tap('Dismiss'))); step(lambda: all_on('Games'))
    def card(): feed(); return spot('Games')
    def corner(name, x):
        p = card()
        if p: d.click(x, p[1]); r = record(f'card, {name}', wait=2); say('  there', [x[1] for x in row_list(r)], focus()); return r
    def menu():
        r = corner('three dots', 969); T = [x for x in texts(r) if x not in ('Games', 'Search apps', 'Add card', 'Nova Settings')]; say('  MENU', T)
        names = [label(n) for n in mine(r) if n.get('clickable') == 'true' and label(n)] + [x[0] for x in row_list(r)]
        for t in dict.fromkeys(names):
            if t in ('Nova Settings', 'Add card', 'Search apps') or 'Nova Plus' in t: continue
            def one():
                corner('three dots again', 969)
                if tap(re.escape(t)): record(f'card, three dots, {t}', wait=2); d.press('back'); feed(); long_look(f'feed after {t}', 3); say('STORED', stored())
            step(one)
    step(lambda: (corner('clock', 844), long_look('behind the clock', 3)))
    def find_by_search(tag):
        drawer(); tap('Search apps|Search'); d.send_keys('game', clear=True); record(f'search for game {tag}', wait=3)
    step(lambda: (find_by_search('a'), tap('.*instant games.*'), outside('from search')))
    def game(name, tag, n=8):
        p = card()
        if not p: return
        d.click(W // 2, p[1] + 170); time.sleep(5); tap('Got it'); time.sleep(3)
        if not tap(name):
            down()
            if not tap(name): return
        for i in range(n):
            time.sleep(6); r = record(f'{tag} {i}', wait=0)
            b = next((n_ for n_ in mine(r) if re.fullmatch('(?i)play|start|tap to play|close|close ad|skip ad', label(n_))), None)
            d.click(*(mid(box(b)) if b is not None else (W // 2, int(H * .6))))
        say('  activities', sh('dumpsys activity activities | grep -E "topResumed|Hist " | head -4').strip())
        for i in range(3): d.press('back'); record(f'{tag}, back {i + 1}', wait=2)
        d.press('home')
    step(lambda: game('Word Pics', 'Word Pics')); step(lambda: game('Fruit Chef', 'Fruit Chef'))
    step(lambda: (feed(), long_look('feed after two games', 4), find_by_search('after two games')))
    step(lambda: (corner('clock', 844), long_look('behind the clock after two games', 3)))
    def offline(): sh('svc wifi disable; svc data disable'); time.sleep(4); p = card(); p and d.click(W // 2, p[1] + 170); record('without internet', wait=8); sh('svc wifi enable; svc data enable'); time.sleep(6); d.press('home')
    step(offline); step(menu)
    step(lambda: (find_by_search('b'), (lambda r: d.click(W - 84, mid(box(find('Games', r)))[1]))(tree()), record('the gear of the card in search', wait=2)))
elif WHAT == 'games':
    sh('settings put secure immersive_mode_confirmations confirmed')
    step(lambda: (feed(), down(), down(), tap('Dismiss'), record('the welcome is gone')))
    say('######## the gear'); gear('Games', 'fresh'); step(lambda: all_on('Games'))
    say('######## without a game'); everywhere('no games')
    for w in ('cards page', 'feed', 'drawer'): touch('Games|.*instant games.*', w, 'no games')
    say('######## in the page that the card opens')
    def inside():
        feed(); p = spot('Games|.*instant games.*') or (go(['Cards']) and spot('Games'))
        if not p: return
        d.click(W // 2, p[1] + 170); outside('card page'); long_look('card page', 8); r = tree(); L = [x for x in row_list(r) if x[2][1] > 300]; say('  can be tapped', [x[1][:60] for x in L])
        if L: d.click(*mid(L[len(L) // 2][2])); follow('a game from the card', 8); d.press('back'); record('back once'); d.press('back'); record('back twice'); d.press('home')
        feed(); record('feed after playing from the card', wait=2); say('STORED', stored())
    step(inside)
    for g, v in GAMES.items(): get(f'{g}_{v}.apk')
    home(); time.sleep(5); say('######## installed, not played'); everywhere('installed')
    for g in GAMES:
        sh(f'monkey -p {g} -c android.intent.category.LAUNCHER 1'); time.sleep(14); record('playing ' + g.split('.')[-1], wait=0); sh(f'input tap {W // 2} {H // 2}'); time.sleep(6); d.press('home'); time.sleep(2)
    steady(); sh(f'am force-stop {N}'); d.press('home'); time.sleep(5)
    say('######## played'); everywhere('played'); gear('Games', 'played')
    for w in ('cards page', 'feed'): touch('Games|.*instant games.*', w, 'played')
else:
    from PIL import Image as I
    for i, c in enumerate(('teal', 'orange', 'purple', 'olive')): I.new('RGB', (900, 1200), c).save(f'/tmp/p{i}.jpg')
    sh('mkdir -p /sdcard/DCIM/Camera /sdcard/Pictures/Screenshots /sdcard/Music')
    for i in range(4): subprocess.run(['adb', 'push', f'/tmp/p{i}.jpg', ('/sdcard/DCIM/Camera/' if i < 2 else '/sdcard/Pictures/Screenshots/Screenshot_') + f'{i}.jpg'], capture_output=True)
    import wave, math, struct
    w = wave.open('/tmp/tune.wav', 'w'); w.setparams((1, 2, 8000, 0, 'NONE', '')); w.writeframes(b''.join(struct.pack('<h', int(3000 * math.sin(i / 8))) for i in range(8000 * 1500))); w.close()
    subprocess.run(['adb', 'push', '/tmp/tune.wav', '/sdcard/Music/tune.wav'], capture_output=True); sh('for f in /sdcard/DCIM/Camera /sdcard/Pictures/Screenshots /sdcard/Music; do for x in $f/*; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$x; done; done; content call --uri content://media --method scan_volume --arg external_primary')
    get('org.fossify.musicplayer_19.apk')
    sh('am start -a android.intent.action.VIEW -t audio/x-wav -d file:///sdcard/Music/tune.wav -p org.fossify.musicplayer'); time.sleep(8); record('the player'); say('  sessions', sh('dumpsys media_session | grep -E "package=|state=Playback"')[:500]); home(); time.sleep(3)
    everywhere('in use'); say('######## gears')
    go(['Cards']); names = []
    for _ in range(12):
        r = tree(); new = [x[0][5:] for x in row_list(r) if x[0].startswith('GEAR ') and x[0][5:] not in names]; T = [(box(n), label(n)) for n in mine(r) if label(n) and label(n) != 'Settings']
        for n in mine(r):
            if label(n) == 'Settings':
                y = mid(box(n))[1]; new += [t for b, t in T if b[1] <= y <= b[3] and t not in names and t not in new]
        names += new; down()
    say('CARDS', names)
    turn, parts = map(int, WHAT.split('/')[1:]) if WHAT.count('/') == 2 else (0, 1)
    for i, c in enumerate(names):
        if i % parts == turn and c != 'Games': gear(re.escape(c), 'in use'); touch(re.escape(c), 'feed', 'in use')
say('at last', stored()); say('minutes', round((time.time() - T0) / 60, 1))
