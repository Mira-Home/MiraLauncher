"""The shadow of the search bars on real devices, on see-through bars, with and without glass."""
import subprocess, os, re, time, io
from PIL import Image
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); log = open('out/log.txt', 'w'); F = f'/data/data/{N}/shared_prefs/mira.xml'
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a): return subprocess.run(['adb', *a], capture_output=True, timeout=180).stdout
def sh(c): return adb('shell', c).decode(errors='replace').strip()
def shot(name): Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p'))).convert('RGB').save(f'out/{name}.png')
adb('root'); time.sleep(3); say('Android', sh('getprop ro.build.version.release')); adb('install', '-g', 'mira.apk')
sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity; input keyevent HOME'); time.sleep(6)
def prefs(**k):
    s = sh(f'am force-stop {N}; cat {F}')
    for n, v in k.items():
        s = re.sub(rf'\s*<(string|boolean|int) name="{n}"([^>]*/>|.*?</string>)', '', s)
        s = s.replace('</map>', (f'<boolean name="{n}" value="{str(v).lower()}" />' if isinstance(v, bool) else f'<int name="{n}" value="{v}" />' if isinstance(v, int) else f'<string name="{n}">{v}</string>') + '</map>')
    open('m.xml', 'w').write(s); adb('push', 'm.xml', '/data/local/tmp/m.xml'); sh(f'am force-stop {N}; cat /data/local/tmp/m.xml > {F}; am force-stop {N}'); time.sleep(1); sh('input keyevent HOME'); time.sleep(3)
W, H = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
def drawer(): sh(f'input swipe {W//2} {H*6//10} {W//2} {H//5} 200'); time.sleep(3)
for name, more in dict(clear={}, glass=dict(surface_glass=True), off=dict(surface_glass=False, search_bar_shadow=False, drawer_search_shadow=False)).items():
    prefs(**{**dict(onboarded=True, search_bar_placement='TOP', search_bar_color=0x50FFFFFF, search_bar_shadow=True, drawer_search_shadow=True, drawer_search_color=0), **more})
    shot(name + '_home'); drawer(); shot(name + '_drawer'); sh('input keyevent HOME'); time.sleep(2)
prefs(search_bar_shadow=True, search_bar_placement='DOCK_ABOVE'); shot('above_dock')
say('crashes', adb('logcat', '-d', '-b', 'crash').decode(errors='replace')[:600])
