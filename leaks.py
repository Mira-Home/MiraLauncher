"""Does something stay behind? Each part of Mira is opened and closed many times, and memory is measured after Android has tidied up: leaks.py "leaks <1/2>"."""
import sys, common
from common import *
import memory_layout
common.layout = memory_layout.layout
K, M = map(int, sys.argv[1].split()[1].split('/')); API = int(sh('getprop ro.build.version.sdk') or 0); S = json.load(open('strings.json')); OUT = {}; LIMIT = 80 * 60
def w(k): return re.escape(S[k])
begin(); home(3)
def pid(): p = sh(f'pidof {N}').split(); return p[0] if p else ''
def measure():
    d.press('home'); time.sleep(2.5); p = pid()
    # Android's own processes hold on to things of Mira's until they tidy up themselves.
    for _ in range(3): sh(f'kill -10 {p} $(pidof system_server com.android.systemui)'); time.sleep(1.5)
    s = sh(f'dumpsys meminfo {p}'); g = lambda q: (lambda x: int(x[1]) if x else None)(re.search(q, s))
    return dict(pid=p, alloc=(lambda x: int(x[1]) if x else None)(re.search(r'Native Heap(?:\s+\d+)+\s+(\d+)\s+\d+\s*\n', s)), total=g(r'TOTAL PSS:\s+(\d+)'), java=g(r'Java Heap:\s+(\d+)'), native=g(r'Native Heap:\s+(\d+)'), graphics=g(r'Graphics:\s+(\d+)'), views=g(r' Views:\s+(\d+)'), roots=g(r'ViewRootImpl:\s+(\d+)'), contexts=g(r'AppContexts:\s+(\d+)'), activities=g(r'Activities:\s+(\d+)'),
        local=g(r'Local Binders:\s+(\d+)'), proxies=g(r'Proxy Binders:\s+(\d+)'), deaths=g(r'Death Recipients:\s+(\d+)'), assets=g(r'AssetManagers:\s+(\d+)'), files=int(sh(f'ls /proc/{p}/fd | wc -l') or 0), threads=int(sh(f'ls /proc/{p}/task | wc -l') or 0))
def dump(name):
    p = pid(); f = '/data/local/tmp/heap.hprof'; sh(f'rm -f {f}*; am dumpheap -g {p} {f}', t=120); was = -1
    for _ in range(60):
        time.sleep(1); n = int(sh(f'stat -c %s {f}') or 0)
        if n and n == was: break
        was = n
    sh(f'gzip -1 {f}', t=120); os.makedirs('out/heaps', exist_ok=True); adb('pull', f + '.gz', f'out/heaps/{name}.hprof.gz', t=180); say('heap', name, was)
def press(t, wait=1.0, down=0, pkg=N):
    for _ in range(down + 1):
        n = find(t, pkg=pkg)
        if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(wait); return True
        if down: d.swipe(W // 2, int(H * .75), W // 2, int(H * .42), .3); time.sleep(.5)
    return False
def back(): d.press('back'); time.sleep(.8)
EMPTY = (W // 2, int(H * .42))
def drawer(i): up(); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.6); d.press('home'); time.sleep(.9)
def folder(i): ok = press('Everything'); press('Few', .3); back(); d.press('home'); time.sleep(.6); return ok
def popup(i): n = find('Few'); d.long_click(*mid(box(n)), .7); time.sleep(.8); back(); d.press('home'); time.sleep(.5); return True
def app_popup(i): L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .45 < box(n)[1] < H * .75 and label(n) not in ('', 'Few', 'Everything')]; d.long_click(*mid(box(L[0])), .7); time.sleep(.8); back(); d.press('home'); time.sleep(.5); return True
def editor(i): d.long_click(*EMPTY, .8); time.sleep(1); ok = press(w('menu_widgets')); time.sleep(1); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(1); d.press('home'); time.sleep(.8); return ok
def previews(i): d.long_click(*EMPTY, .8); time.sleep(1); ok = press(w('menu_edit_pages')); d.press('home'); time.sleep(.8); return ok
def edit(i):
    n = find('Few'); d.long_click(*mid(box(n)), .7); time.sleep(.8); ok = press('Edit'); back(); d.press('home'); time.sleep(.6); return ok
def edit_app(i):
    L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and H * .45 < box(n)[1] < H * .75 and label(n) not in ('', 'Few', 'Everything')]; d.long_click(*mid(box(L[0])), .7); time.sleep(.8); ok = press('Edit'); back(); d.press('home'); time.sleep(.6); return ok
def search(i):
    search_open()
    for q in ('a', 'au', 'aud'): fill(q)
    ok = 'EditText' in str([n.get('class') for n in mine(tree())]); d.press('home'); time.sleep(1); return ok
PAGES = json.loads(re.search(r"'all': (\[.*?\])", open('walk.py').read(), re.S)[1].replace("'", '"'))
def settings(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE {PAGES[i % len(PAGES)]}'); time.sleep(.9); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.4); back(); d.press('home'); time.sleep(.5); return True
def same_page(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE icons'); time.sleep(1); d.press('home'); time.sleep(.5); return True
def question(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE icons'); time.sleep(.8); ok = press(w('icon_style'), 1.2, 4); back(); d.press('home'); time.sleep(.5); return ok
def moving(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE home_scroll'); time.sleep(.8); ok = press(w('scroll_effect'), 2.5, 4); back(); d.press('home'); time.sleep(.5); return ok
def shapes(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE icons'); time.sleep(.8); ok = press(w('icon_shape'), 1.2, 4); back(); d.press('home'); time.sleep(.5); return ok
def groups(i): sh(f'am start -W -n {N}/.settings.GroupsActivity'); time.sleep(1); d.press('home'); time.sleep(.5); return True
def look(i): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme {i % 12}'); time.sleep(1.2); back(); d.press('home'); time.sleep(.5); return True
def tried(i): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme {i % 12}'); time.sleep(1.2); ok = press(w('theme_try'), 2.5, 5); up(); d.press('home'); time.sleep(.8); press(w('back_to_settings'), 1.2); d.press('home'); time.sleep(.8); return ok
def applied(i): sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme {(0, 3)[i % 2]}'); time.sleep(1.2); ok = press(w('theme_apply'), 4, 8); press(w('go_home'), 3, 3); return ok
def turned(i): d.set_orientation('l'); time.sleep(1.8); d.set_orientation('n'); time.sleep(1.8); d.freeze_rotation(False); return True
def turned_settings(i): sh(f'am start -W -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE home'); d.set_orientation('l'); time.sleep(1.6); d.set_orientation('n'); time.sleep(1.4); d.freeze_rotation(False); d.press('home'); time.sleep(.5); return True
def night(i): sh(f'cmd uimode night {("yes", "no")[i % 2]}'); time.sleep(2); return True
def larger(i): sh(f'settings put system font_scale {("1.15", "1.0")[i % 2]}'); time.sleep(2.2); return True
def updated(i): adb('install', '-r', 'packs/com.mookie.circo_23.apk', t=120); time.sleep(1.5); return True
def told(i): adb('emu', 'sms', 'send', f'555{1000 + i}', 'Hello again'); time.sleep(1); return True
def away(i): sh('am start -W -n com.android.settings/.Settings'); time.sleep(.8); d.press('home'); time.sleep(.9); return True
def wallpapers(i): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE wallpaper'); time.sleep(1.5); d.press('home'); time.sleep(.5); return True
# What it is, how often between two measurements, and what has to be set for it.
ALL = [(drawer, 25, {}), (folder, 20, {}), (popup, 20, {}), (app_popup, 20, {}), (search, 15, {}), (settings, 57, {}), (same_page, 15, {}), (question, 12, {}), (moving, 12, {}), (shapes, 10, {}), (groups, 15, {}), (look, 12, {}), (away, 25, {}),
       (tried, 12, {}), (applied, 6, {}), (editor, 12, {}), (previews, 12, {}), (edit, 12, {}), (edit_app, 12, {}), (turned, 14, {'orientation': 'SENSOR'}), (turned_settings, 12, {}), (night, 14, {'night_mode': 'SYSTEM'}), (larger, 12, {}), (updated, 10, {}), (told, 20, {'badge_style': 'COUNT'}), (wallpapers, 12, {})]
if M == 1: ALL = [(f, n * 3, more) for f, n, more in ALL if f.__name__ in sys.argv[1].split()[2:]]
for k, (f, n, more) in enumerate(ALL):
    if k % M != K - 1: continue
    name = f.__name__
    if time.time() - T0 > LIMIT: say('OUT OF TIME at', name); break
    try:
        if name in ('night', 'larger') and API < 29 and name == 'night': continue
        reset(more); home(4); fine = [bool(f(i)) or f(i) is None for i in range(4)]; d.press('home'); time.sleep(3); L = [measure()]
        for q in range(2):
            for i in range(n): fine.append(f(i) is not False)
            d.press('home'); time.sleep(3); L.append(measure())
        a, b, c = L; grown = {x: (b[x] - a[x], c[x] - b[x]) for x in a if x != 'pid' and a[x] is not None and b[x] is not None and c[x] is not None}
        # What grows both times by more than a little for each time it was opened.
        bad = {x: v for x, v in grown.items() if min(v) > (n * 12 if x in ('total', 'java', 'native', 'graphics') else max(1, n // 4) if x != 'views' else n)}
        OUT[name] = dict(times=n, worked=sum(fine), of=len(fine), first=a, last=c, grown=grown, bad=bad, same=len({x['pid'] for x in L}) == 1); json.dump(OUT, open('out/leaks.json', 'w'), indent=1)
        say('LEAK' if bad else 'fine', name, f'x{n}', f'worked {sum(fine)} of {len(fine)}', 'total', a['total'], b['total'], c['total'], 'grown', {x: v for x, v in grown.items() if x in ('java', 'native', 'alloc', 'views', 'activities', 'contexts', 'files', 'threads', 'local', 'proxies')}, '' if OUT[name]['same'] else 'ANOTHER PROCESS', 'BAD ' + str(bad) if bad else '')
        save(shot(), 'after ' + name)
        if bad or c['activities'] and c['activities'] > 1: dump(name)
    except Exception: say('FAILED', name, traceback.format_exc()[-900:]); save(shot(), 'failed ' + name); sh('settings put system font_scale 1.0; cmd uimode night no')
    x = crashes()
    if x: say('CRASH in', name, x)
dump('end'); say('done in', int(time.time() - T0))
