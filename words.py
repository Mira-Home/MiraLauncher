"""Whether what is written on see-through colours can be read, on wallpapers that are bright or dark."""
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
veil = dict(onboarded=True, search_bar_placement='TOP', drawer_background=0x50FFFFFF, popup_background=0x50FFFFFF, search_background=0x50FFFFFF, folder_background=0x50FFFFFF, search_bar_color=0x50FFFFFF)
def look(n):
    shot(n + '_home'); drawer(); shot(n + '_drawer'); sh(f'input swipe {W*3//10} {H*4//10} {W*3//10} {H*4//10} 900'); time.sleep(2); shot(n + '_menu_drawer'); sh('input keyevent BACK; input keyevent HOME'); time.sleep(2)
    sh('uiautomator dump /data/local/tmp/u.xml'); x = sh('cat /data/local/tmp/u.xml'); icons = [tuple(map(int, b)) for b in re.findall(r'package="app\.miralauncher"[^>]*?long-clickable="true"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)]
    icons = [b for b in icons if b[2] - b[0] < W // 3 and b[1] > H // 2]; say(n, len(icons), 'icons')
    if icons: a, b, c, e = icons[0]; sh(f'input swipe {(a+c)//2} {(b+e)//2} {(a+c)//2} {(b+e)//2} 900'); time.sleep(2); shot(n + '_menu'); sh('input keyevent BACK'); time.sleep(1)
    m = re.search(r'text="Search"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
    if m: a, b, c, e = map(int, m.groups()); sh(f'input tap {(a+c)//2} {(b+e)//2}; sleep 2; input text a'); time.sleep(3); shot(n + '_search'); sh('input keyevent HOME'); time.sleep(2)
prefs(**veil); look('as_is')
# Another wallpaper while Mira runs: Android 13 and newer can dim it, and tell launchers of its new colours.
say('dim', sh('cmd wallpaper set-dim-amount 0.9')); time.sleep(6); look('dimmed')
say('and back', sh('cmd wallpaper set-dim-amount 0')); time.sleep(6); look('back')
say('crashes', adb('logcat', '-d', '-b', 'crash').decode(errors='replace')[:600])
