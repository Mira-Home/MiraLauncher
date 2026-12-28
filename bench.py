"""What a home screen app costs while it is used as people use one: memory, processor time and how smooth it is. The same steps for each app."""
import re, time, json, os
def run(N, d, say, sh, home, find, box, mid, W, H, name, searches=False, rounds=40):
    out = dict(name=name); up = lambda: (d.swipe(W // 2, int(H * .7), W // 2, int(H * .3), .12), time.sleep(1.1))
    def pids(): return [l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if len(l.split()) == 2 and (l.split()[1] == N or l.split()[1].startswith(N + ':'))]
    def cpu():
        """Milliseconds of processor time so far."""
        t = 0
        for p in pids(): f = sh(f'cat /proc/{p}/stat').rsplit(')', 1)[-1].split(); t += (int(f[11]) + int(f[12])) * 10 if len(f) > 12 else 0
        return t
    def mem(tidy=True):
        if tidy: [(sh('kill -10 ' + ' '.join(pids())), time.sleep(2)) for _ in range(2)]
        m = {}
        for p in pids():
            s = sh(f'dumpsys meminfo {p}')
            for k, q in (('total', r'TOTAL PSS:\s+(\d+)'), ('java', r'Java Heap:\s+(\d+)'), ('native', r'Native Heap:\s+(\d+)'), ('code', r'\sCode:\s+(\d+)'), ('graphics', r'Graphics:\s+(\d+)'), ('other', r'Private Other:\s+(\d+)'), ('system', r'System:\s+(\d+)'), ('rss', r'TOTAL RSS:\s+(\d+)')):
                x = re.search(q, s); m[k] = m.get(k, 0) + (int(x[1]) if x else 0)
            for k, q in (('views', r' Views:\s+(\d+)'), ('activities', r'Activities:\s+(\d+)')): x = re.search(q, s); m[k] = m.get(k, 0) + (int(x[1]) if x else 0)
        return {k: round(v / 1024, 1) if k not in ('views', 'activities') else v for k, v in m.items()}
    def frames():
        s = sh(f'dumpsys gfxinfo {N}'); g = lambda q: (lambda x: float(x[1]) if x else None)(re.search(q, s))
        return dict(frames=g(r'Total frames rendered: (\d+)'), janky=g(r'Janky frames: \d+ \(([\d.]+)'), p50=g(r'50th percentile: (\d+)'), p90=g(r'90th percentile: (\d+)'), p99=g(r'99th percentile: (\d+)'), gpu50=g(r'50th gpu percentile: (\d+)'), gpu90=g(r'90th gpu percentile: (\d+)'))
    def note(k, v): out[k] = v; say('BENCH', name, k, v); json.dump(out, open(f'out/bench_{re.sub("[^A-Za-z0-9]+", "_", name)}.json', 'w'), indent=1)
    def timed(k, n, f):
        home(); time.sleep(2); sh(f'dumpsys gfxinfo {N} reset'); a = cpu()
        for i in range(n): f(i)
        time.sleep(1.5); note(k, dict(cpu_ms_each=round((cpu() - a) / n), **frames()))
    def drawer(i):
        up()
        for _ in range(3): d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.5)
        d.press('home'); time.sleep(1.2)
    def pages(i): a, b = (.9, .1) if i % 2 == 0 else (.1, .9); d.swipe(int(W * a), int(H * .5), int(W * b), int(H * .5), .12); time.sleep(.9)
    def folder(i): n = SPOT['Everything']; d.click(*n); time.sleep(1.1); d.press('back'); time.sleep(.9)
    for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {k} 1')
    sh(f'cmd package compile -m speed -f {N}', ); home(); n = find('Everything'); SPOT = {'Everything': mid(box(n))} if n is not None else {}; say('folder at', SPOT)
    # From nothing: what it takes until all icons are there.
    sh(f'am force-stop {N}'); d.press('home'); time.sleep(50); home(); note('start', dict(cpu_ms=cpu())); note('memory fresh', mem()); d.screenshot().convert('RGB').resize((W // 3, H // 3)).save(f'out/bench_{re.sub("[^A-Za-z0-9]+", "_", name)}.jpg', quality=75)
    a = cpu(); time.sleep(60); note('a minute of nothing', dict(cpu_ms=cpu() - a))
    timed('drawer', 12, drawer); up(); time.sleep(.5); d.screenshot().convert('RGB').resize((W // 3, H // 3)).save(f'out/bench_{re.sub("[^A-Za-z0-9]+", "_", name)}_drawer.jpg', quality=75); d.press('home'); time.sleep(1)
    timed('pages', 24, pages); home()
    if SPOT: timed('folder', 12, folder)
    if searches:
        def search(i):
            d.click(*searches); time.sleep(1.2)
            for q in ('a', 'au', 'aud', 'audi'): d(focused=True, className='android.widget.EditText').set_text(q); time.sleep(.4)
            d.press('home'); time.sleep(1.2)
        timed('search', 8, search)
    home(); time.sleep(5); note('memory used', mem())
    sh('am start -n com.android.settings/.Settings'); time.sleep(45); a = cpu(); time.sleep(60); note('a minute behind another app', dict(cpu_ms=cpu() - a)); note('memory behind another app', mem(False)); d.press('home'); time.sleep(3); home()
    def lots(n):
        for i in range(n): drawer(i); pages(0); pages(1); folder(i) if SPOT else None
        home(); time.sleep(4)
    for q in (1, 2, 3): lots(rounds // 2); note(f'memory after {q * (rounds // 2)} more rounds', mem())
    note('same process all along', len(pids()) == 1); return out
