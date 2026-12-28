"""Memory and speed of Mira with a full phone: memory.py "memory <plain|glass|old> <n>"."""
import sys, common
from common import *
import bench
which = sys.argv[1].split()[1]; API = int(sh('getprop ro.build.version.sdk') or 0)
import memory_layout
common.layout = memory_layout.layout
if which == 'stock':
    # The one that comes with the emulator, on its own home screen.
    common.N = N = 'com.google.android.apps.nexuslauncher'; sh(f'cmd role add-role-holder android.app.role.HOME {N}; am force-stop app.miralauncher'); d.press('home'); time.sleep(5)
    bench.run(N, d, say, sh, lambda: (d.press('home'), time.sleep(1.2)), find, box, mid, W, H, f'stock on {API}'); say('done'); sys.exit()
LOADED = which.startswith('loaded')
if LOADED: time.sleep(5)
begin()
def held(): return len(re.findall(r'\shost=HostId\{[^}]*pkg:' + re.escape(N) + r'\}', sh('dumpsys appwidget')))
def look(tag):
    home(2)
    for i in range(4): save(shot(), f'{tag} page {i + 1}'); d.swipe(int(W * .9), int(H * .72), int(W * .1), int(H * .72), .12); time.sleep(3)
    home(1); d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(2); save(shot(), f'{tag} drawer'); home(1)
if LOADED: say('Mira holds', held(), 'widgets', {k: v for k, v in prefs().items() if k in ('icon_pack', 'icon_shape', 'night_mode', 'page_count', 'icon_style', 'drawer_color')}); look('loaded') if which == 'loaded' else None
if which.endswith('glass'):
    S = json.load(open('strings.json')); sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 0'); time.sleep(3)
    for k in ('theme_apply', 'go_home'):
        for _ in range(10):
            n = find(re.escape(S[k]))
            if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(4); break
            d.swipe(W // 2, int(H * .75), W // 2, int(H * .4), .4); time.sleep(.8)
        else: say('NO', k, texts(tree()))
    home(3); say('glass now?', {k: v for k, v in prefs().items() if 'glass' in k or k in ('icon_style', 'theme_name')})
if LOADED and which.endswith('glass'): look('loaded glass')
if os.environ.get('TRY'): say('only tried', crashes()); sys.exit()
n = next((n for n in mine(tree()) if box(n)[3] < H * .2 and n.get('clickable') == 'true'), None)
bench.run(N, d, say, sh, lambda: home(.3), find, box, mid, W, H, f'{sys.argv[1][7:]} on {API}', searches=mid(box(n)) if n is not None and not LOADED else False, far=3 if LOADED else 1, rounds=int(os.environ.get('ROUNDS', 40))); c = crashes(); say('done in', int(time.time() - T0), c and 'CRASH ' + c)
