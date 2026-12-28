"""Where the time goes that glass takes: glass.py "glass <plain|glass> <n>". Each thread's part, and then what it was busy with."""
import sys, common
from common import *
import memory_layout
common.layout = memory_layout.layout
which = sys.argv[1].split()[1]; API = int(sh('getprop ro.build.version.sdk') or 0)
begin()
if which == 'glass':
    S = json.load(open('strings.json')); sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 0'); time.sleep(3)
    for k in ('theme_apply', 'go_home'):
        for _ in range(10):
            n = find(re.escape(S[k]))
            if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(4); break
            d.swipe(W // 2, int(H * .75), W // 2, int(H * .4), .4); time.sleep(.8)
        else: say('NO', k, texts(tree()))
home(3); say('glass now?', {k: v for k, v in prefs().items() if 'glass' in k or k in ('icon_style', 'theme_name')})
for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {k} 1')
def pid(): return next((l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if l.split()[1:] == [N]), '')
def threads():
    """Milliseconds of processor time so far, for each thread."""
    t = {}
    for l in sh(f'cat /proc/{pid()}/task/*/stat').splitlines():
        m = re.match(r'(\d+) \((.*)\) (.*)', l)
        if m: f = m[3].split(); t[(m[1], m[2])] = (int(f[11]) + int(f[12])) * 10
    return t
def frames():
    s = sh(f'dumpsys gfxinfo {N}'); g = lambda q: (lambda x: float(x[1]) if x else None)(re.search(q, s))
    return dict(frames=g(r'Total frames rendered: (\d+)'), p50=g(r'50th percentile: (\d+)'), p90=g(r'90th percentile: (\d+)'), gpu50=g(r'50th gpu percentile: (\d+)'), gpu90=g(r'90th gpu percentile: (\d+)'))
P = '/data/local/tmp/perf.data'; os.makedirs('out/perf', exist_ok=True)
def record_(name, seconds, f, *how):
    """[f] while the recorder runs."""
    sh(f'rm -f {P}'); r = subprocess.Popen(['adb', 'shell', f'simpleperf record -p {pid()} -e cpu-clock -f 1000 {" ".join(how)} --duration {seconds} -o {P} 2>&1'], stdout=subprocess.PIPE, text=True); time.sleep(1.5); f(); say(name, 'recorded', r.communicate(timeout=300)[0].strip()[-200:])
out = {}
def timed(k, n, f):
    home(1.5); sh(f'dumpsys gfxinfo {N} reset'); a = threads()
    for i in range(n): f(i)
    time.sleep(1.2); b = threads(); by = {}
    for t, v in b.items(): by[t[1]] = by.get(t[1], 0) + v - a.get(t, 0)
    top = sorted(((v, t) for t, v in by.items() if v), reverse=True)[:6]; out[k] = dict(each=round(sum(by.values()) / n), **{t: round(v / n) for v, t in top}, **frames()); say('GLASS', which, k, out[k])
    record_(k, 14, lambda: [f(i) for i in range(max(3, n // 2))])
    open(f'out/perf/{k}.txt', 'w').write(sh(f'simpleperf report -i {P} --sort comm --percent-limit 1; simpleperf report -i {P} --sort comm,dso --percent-limit 1; simpleperf report -i {P} --sort comm,dso,symbol --percent-limit .5', t=200))
    record_(k + ' in full', 9, lambda: [f(i) for i in range(max(2, n // 4))], '-g')
    open(f'out/perf/{k}_children.txt', 'w').write(sh(f'simpleperf report -i {P} --children --sort comm,dso,symbol --percent-limit 1.5', t=300)); json.dump(out, open('out/glass.json', 'w'), indent=1)
def pages(i): a, b = (.9, .1) if i % 2 == 0 else (.1, .9); d.swipe(int(W * a), int(H * .5), int(W * b), int(H * .5), .12); time.sleep(.9)
def drawer(i):
    d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(1.1)
    for _ in range(2): d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.5)
    d.press('home'); time.sleep(1.1)
def only(i): d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(1.3); d.press('home'); time.sleep(1.1)
n = find('Everything'); at = mid(box(n)); say('folder at', at)
def folder(i): d.click(*at); time.sleep(1.1); d.press('back'); time.sleep(.9)
for f in (pages, drawer, folder): f(0); f(1)
say(sh('which simpleperf; simpleperf --version')); sh('setprop security.perf_harden 0; setprop debug.perf_event_max_sample_rate 10000')
subprocess.run(['adb', 'shell', f'cmd package compile -m speed-profile -f {N}'], timeout=400); sh(f'am force-stop {N}'); d.press('home'); time.sleep(25); [f(i) for f in (pages, drawer, folder) for i in (0, 1)]
timed('pages', 20, pages); timed('folder', 10, folder); timed('open the drawer', 8, only); timed('drawer', 8, drawer)
home(1); d.click(*at); time.sleep(1.5); save(shot(), 'folder'); home(1); save(shot(), 'home'); d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12); time.sleep(2); save(shot(), 'drawer'); home(1)
# From nothing.
for i in range(2): sh(f'am force-stop {N}'); time.sleep(2); d.press('home'); time.sleep(25)
t = {}; [t.__setitem__(k[1], t.get(k[1], 0) + v) for k, v in threads().items()]; say('GLASS', which, 'start', sum(t.values()), sorted(((v, k) for k, v in t.items()), reverse=True)[:8])
sh(f'am force-stop {N}; rm -f {P}'); r = subprocess.Popen(['adb', 'shell', f'simpleperf record --app {N} -e cpu-clock -f 1000 -g --duration 16 -o {P} 2>&1'], stdout=subprocess.PIPE, text=True); time.sleep(2); d.press('home'); say(r.communicate(timeout=300)[0][-200:])
open('out/perf/start.txt', 'w').write(sh(f'simpleperf report -i {P} --sort comm --percent-limit 1; simpleperf report -i {P} --sort comm,dso,symbol --percent-limit .5; simpleperf report -i {P} --children --sort comm,dso,symbol --percent-limit 1.5', t=300))
crashes(); say('done in', int(time.time() - T0))
