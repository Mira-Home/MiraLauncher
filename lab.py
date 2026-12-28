"""Which change makes glass how much cheaper: lab.py "lab <n>". Each way of drawing in turn on the same phone, the first one once more at the end."""
import sys, common
from common import *
import memory_layout
common.layout = memory_layout.layout
API = int(sh('getprop ro.build.version.sdk') or 0); begin(); R = {}
for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {k} 1')
def pid(): return next((l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if l.split()[1:] == [N]), '')
def threads():
    t = {}
    for l in sh(f'cat /proc/{pid()}/task/*/stat').splitlines():
        m = re.match(r'(\d+) \((.*)\) (.*)', l)
        if m: f = m[3].split(); t[(m[1], m[2])] = (int(f[11]) + int(f[12])) * 10
    return t
def frames():
    s = sh(f'dumpsys gfxinfo {N}'); g = lambda q: (lambda x: float(x[1]) if x else 0)(re.search(q, s)); return g(r'Total frames rendered: (\d+)'), g(r'50th percentile: (\d+)'), g(r'90th percentile: (\d+)')
def pages(i): a, b = (.9, .1) if i % 2 == 0 else (.1, .9); d.swipe(int(W * a), int(H * .5), int(W * b), int(H * .5), .12); time.sleep(.9)
def drawer(i):
    d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(1.1)
    for _ in range(2): d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.5)
    d.press('home'); time.sleep(1.1)
def scroll(i): y = (.8, .3) if i % 8 < 4 else (.3, .8); d.swipe(W // 2, int(H * y[0]), W // 2, int(H * y[1]), .1); time.sleep(.6)
def folder(i): d.click(*at); time.sleep(1.1); d.press('back'); time.sleep(.9)
def menu(i): d.long_click(*at, .7); time.sleep(.9); d.press('back'); time.sleep(.9)
def timed(what, k, n, f, before=lambda: 0):
    home(1.2); before(); f(0); sh(f'dumpsys gfxinfo {N} reset'); a = threads()
    for i in range(n): f(i + 1)
    time.sleep(1); b = threads(); draw = sum(v - a.get(t, 0) for t, v in b.items() if t[1] == 'RenderThread'); all_ = sum(v - a.get(t, 0) for t, v in b.items()); n_, p50, p90 = frames()
    R.setdefault(k, {})[what] = dict(all=round(all_ / n), draw=round(draw / n), frames=round(n_ / n, 1), per_frame=round(draw / max(n_, 1), 1), p50=p50, p90=p90); say('LAB', what, k, R[k][what]); json.dump(R, open('out/lab.json', 'w'), indent=1)
def fresh(bits):
    sh(f'echo {bits} > {DATA}/files/lab; chmod 666 {DATA}/files/lab; am force-stop {N}'); time.sleep(2); d.press('home'); time.sleep(22)
def look(tag):
    home(1); save(shot(), f'{tag} home'); os.makedirs('out/full', exist_ok=True); shot().save(f'out/full/{tag}_home.png')
    d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(1.6); shot().save(f'out/full/{tag}_drawer.png'); home(1)
    d.click(*at); time.sleep(1.5); shot().save(f'out/full/{tag}_folder.png'); d.press('back'); home(1)
    d.long_click(*at, .7); time.sleep(1.3); shot().save(f'out/full/{tag}_menu.png'); d.press('back'); home(1)
def round_(what, apk):
    o = subprocess.run(['adb', 'install', '-r', '-d', apk], capture_output=True, text=True); say(what, apk, (o.stdout + o.stderr).strip()[-200:], sh(f'dumpsys package {N} | grep -m1 versionName')); assert 'Success' in o.stdout; home(6); global at; at = mid(box(find('Everything'))); [f(i) for f in (pages, drawer, folder, menu) for i in (0, 1)]
    subprocess.run(['adb', 'shell', f'cmd package compile -m speed-profile -f {N}'], timeout=400); fresh(0); fresh(0)
    a = threads(); start = sum(a.values()); icons = sum(v for t, v in a.items() if t[1] == 'icons'); R.setdefault('start', {})[what] = dict(all=start, icons=icons, draw=sum(v for t, v in a.items() if t[1] == 'RenderThread')); say('LAB', what, 'start', R['start'][what])
    timed(what, 'pages', 12, pages); timed(what, 'folder', 6, folder); timed(what, 'menu', 6, menu); timed(what, 'drawer', 4, drawer); timed(what, 'scroll', 15, scroll, lambda: (d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12), time.sleep(1.2))); look(what)
home(3); n = find('Everything'); at = mid(box(n)); [f(i) for f in (pages, drawer, folder) for i in (0, 1)]
subprocess.run(['adb', 'shell', f'cmd package compile -m speed-profile -f {N}'], timeout=400)

round_('without glass', 'mira.apk')
S = json.load(open('strings.json')); sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 0'); time.sleep(3)
for k in ('theme_apply', 'go_home'):
    for _ in range(10):
        n = find(re.escape(S[k]))
        if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(4); break
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .4), .4); time.sleep(.8)
    else: say('NO', k, texts(tree()))
home(3); n = find('Everything'); at = mid(box(n)); say('glass now?', {k: v for k, v in prefs().items() if 'glass' in k or k in ('icon_style', 'theme_name')}, 'folder at', at); time.sleep(20)
for what, bits in json.load(open('lab.json'))[sys.argv[1].split()[1]]: round_(what, bits)
crashes(); say('done in', int(time.time() - T0))
