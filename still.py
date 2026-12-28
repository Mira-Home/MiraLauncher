"""What a clock with a hand for the seconds costs while nothing else happens: still.py "still <n>". It is in one of five folders. Each build in turn on the same phone."""
import sys, common
from common import *
def layout():
    apps = {}
    for l in sh('cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER').splitlines():
        m = re.match(r'\s*([\w.]+)/([\w.$]+)\s*$', l)
        if m and m[1] != N and 'walk' not in m[1]: apps.setdefault(m[1] + m[2], m[1] + '/' + (m[1] + m[2] if m[2].startswith('.') else m[2]))
    clock = next(v for k, v in apps.items() if 'deskclock' in k); L = [v for v in apps.values() if v != clock][:70]; say(len(L), 'apps and', clock); items = []
    def item(c=None, container=-100, x=0, y=0, rank=0, title='', kind='ITEM', screen=0, w=1):
        i = len(items) + 1; items.append(dict(id=i, type=kind, container=container, screen=screen, x=x, y=y, w=w, h=1, rank=rank, title=title or re.sub('^android$', 'App', c.split('/')[0].split('.')[-1]).capitalize(), customTitle=True, target=f'app:{c}#-1' if c else None, icon=None, customIcon=False, swipeUp=None, swipeDown=None, swipeToOpen=False, provider=None, profile=-1, link=0)); return i
    item(kind='SEARCH_BAR', title='Search', w=5)
    for i in range(5): item(L[i % len(L)], -101, i); item(L[(i + 5) % len(L)], x=i, y=2); item(L[(i + 3) % len(L)], x=i, y=1, screen=1)
    item(clock, x=2, y=0, screen=1, title='The clock')
    for f in range(10):
        at = item(x=f % 5, y=4 if f < 5 else 3, screen=f // 5, title=f'Folder {f + 1}', kind='FOLDER')
        for i in range(9): item(clock if f == 2 and i == 1 else L[(f * 7 + i) % len(L)], at, rank=i)
    with zipfile.ZipFile('walk.mirabackup', 'w') as z: z.writestr('mira.json', json.dumps(dict(version=1, items=items, groups=[], hidden=[], overrides=[], settings=dict(onboarded=True, night_mode='OFF'))))
common.layout = layout
begin(); R = {}; say('EGL', sorted(set(re.findall(r'EGL_\w*(?:buffer_age|partial_update|swap_buffers_with_damage)', sh('dumpsys SurfaceFlinger')))))
def pid(): return next((l.split()[0] for l in sh('ps -A -o PID,NAME').splitlines() if l.split()[1:] == [N]), '')
def threads():
    t = {}
    for l in sh(f'cat /proc/{pid()}/task/*/stat').splitlines():
        m = re.match(r'(\d+) \((.*)\) (.*)', l)
        if m: f = m[3].split(); t[(m[1], m[2])] = (int(f[11]) + int(f[12])) * 10
    return t
def measure(name, n=40):
    sh(f'dumpsys gfxinfo {N} reset'); a = threads(); time.sleep(n); b = threads(); g = float(re.search(r'Total frames rendered: (\d+)', sh(f'dumpsys gfxinfo {N}'))[1]); by = {}
    for t, v in b.items(): by[t[1]] = by.get(t[1], 0) + v - a.get(t, 0)
    R[name] = r = dict(ms_a_minute=round(sum(by.values()) * 60 / n), frames=g, by={k: v for k, v in sorted(by.items(), key=lambda x: -x[1]) if v > 9}); say('STILL', name, r); json.dump(R, open('out/still.json', 'w'), indent=1)
def still(look, what, apk):
    sh('logcat -c')
    o = subprocess.run(['adb', 'install', '-r', '-d', apk], capture_output=True, text=True); assert 'Success' in o.stdout, o
    d.press('home'); time.sleep(8); [d.swipe(int(W * a), H // 2, int(W * (1 - a)), H // 2, .12) or time.sleep(1) for a in (.9, .1)]
    subprocess.run(['adb', 'shell', f'cmd package compile -m speed-profile -f {N}'], timeout=400); sh(f'am force-stop {N}'); time.sleep(2); d.press('home'); time.sleep(25)
    save(shot(), f'{look} {what}'); measure(f'{look} | {what} | on a folder')
    say('HANDS', look, what, [l.split('Mira')[-1] for l in sh('logcat -d -s Mira').splitlines() if 'drawn anew' in l])
    d.swipe(int(W * .9), H // 2, int(W * .1), H // 2, .12); time.sleep(3); save(shot(), f'{look} {what} page 2'); time.sleep(5.5); save(shot(), f'{look} {what} page 2 later'); measure(f'{look} | {what} | on the page'); home(2)
order = [('before', 'earlier.apk'), ('now', 'mira.apk')]; order = order if sys.argv[1].split()[1] == '1' else order[::-1]
for k, f in order: still('plain', k, f)
stop(); inject({'icon_pack': 'loaded.pack'}); d.press('home'); time.sleep(15); say('pack now?', prefs().get('icon_pack'))
for k, f in order: still('pack', k, f)
S = json.load(open('strings.json')); sh(f'am start -W -n {N}/.settings.ImportActivity --es ready_theme 0'); time.sleep(3)
for k in ('theme_apply', 'go_home'):
    for _ in range(10):
        n = find(re.escape(S[k]))
        if n is not None and box(n)[1] < H * .97: tap(n); time.sleep(4); break
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .4), .4); time.sleep(.8)
    else: say('NO', k, texts(tree()))
home(3); say('glass now?', {k: v for k, v in prefs().items() if 'glass' in k or k in ('icon_style', 'theme_name')})
for k, f in order: still('pack glass', k, f)
stop(); inject({'icon_pack': ''}); d.press('home'); time.sleep(15)
for k, f in order: still('glass', k, f)
crashes(); say('done in', int(time.time() - T0))
