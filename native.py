"""What the memory outside of Java is for: Android writes down who asked for each piece. native.py "native 1"."""
from common import *
import common, memory_layout, sys
common.layout = memory_layout.layout
sh('setenforce 0'); sh("""setprop wrap.app.miralauncher '"LIBC_DEBUG_MALLOC_OPTIONS=backtrace_enable_on_signal=24 logwrapper"'"""); sh(f'am force-stop {N}'); say('wrap', sh('getprop wrap.app.miralauncher'))
begin(); home(3)
PAGES = json.loads(re.search(r"'all': (\[.*?\])", open('walk.py').read(), re.S)[1].replace("'", '"'))
def pid(): return next((l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if l.split()[1:] == [N]), '')
def alloc():
    x = re.search(r'Native Heap(?:\s+\d+)+\s+(\d+)\s+\d+\s*\n', sh(f'dumpsys meminfo {pid()}')); return int(x[1]) if x else -1
def tidy(): d.press('home'); time.sleep(2); [(sh(f'kill -10 {pid()}'), time.sleep(1.2)) for _ in range(2)]
def dump(name):
    tidy(); f = '/data/local/tmp/native.txt'; sh(f'rm -f {f}*; touch {f}; chmod 666 {f}; am dumpheap -n {pid()} {f}', t=120); was = -1
    for _ in range(60):
        time.sleep(1); n = int(sh(f'stat -c %s {f}') or 0)
        if n and n == was: break
        was = n
    sh(f'gzip -1 {f}', t=120); os.makedirs('out/native', exist_ok=True); adb('pull', f + '.gz', f'out/native/{name}.txt.gz', t=180); say('dump', name, was, 'alloc', alloc())
def page(p): sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE {p}'); time.sleep(1.1); d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .1); time.sleep(.5); d.press('back'); time.sleep(.6); d.press('home'); time.sleep(.6)
say('pid', pid(), sh(f'kill -45 {pid()}; echo recording')); time.sleep(2); page('icons'); dump('home'); was = alloc()
for p in PAGES:
    page(p); tidy(); now = alloc(); say('PAGE', p, now, now - was); was = now
dump('once')
for p in PAGES: page(p)
dump('twice'); save(shot(), 'at the end'); say('same process', pid(), crashes()); say('done in', int(time.time() - T0))
