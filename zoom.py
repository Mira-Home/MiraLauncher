"""Whether Nova's "Wallpaper Zoom Effects" moves the wallpaper, as Android itself reports it."""
from common import *
import threading
def zoom():
    """What Android says about the zoom of the wallpaper: 0 is as usual, 1 is zoomed out."""
    return sorted(set(re.findall(r'[mM]\w*[zZ]oom\w*=-?[\d.]+', sh('dumpsys window | grep -i zoom')))) + sorted(set(re.findall(r'[zZ]oom\w*=-?[\d.]+', sh('dumpsys wallpaper | grep -i zoom'))))
def hidden():
    s = subprocess.run(['adb', 'logcat', '-d'], capture_output=True, timeout=60).stdout.decode(errors='replace').splitlines()
    return sorted({re.sub(r'^\S+ +\S+ +', '', l)[:300] for l in s if 'hidden' in l.lower() and ('allpaper' in l or 'oom' in l or 'xempt' in l)})[:20]
def during(name, act):
    got = []; stop = [False]
    def watch():
        while not stop[0]: got.append(zoom())
    t = threading.Thread(target=watch); t.start(); act(); time.sleep(1.5); stop[0] = True; t.join()
    seen = []; [seen.append(g) for g in got if not seen or seen[-1] != g]; say(name, '|', ' -> '.join(map(str, seen)), '| focus', focus())
def look(label_):
    say('\n#### ' + label_); home(); say('at rest', zoom()); shot = d.screenshot()
    during('drawer', lambda: d.swipe(W // 2, int(H * .72), W // 2, int(H * .25), .15)); d.screenshot().resize((W // 3, H // 3)).convert('RGB').save(f'out/{label_}_drawer.jpg'); during('home again', lambda: d.press('home'))
    during('long press', lambda: d.long_click(W // 2, int(H * .45), 1.0)); d.screenshot().resize((W // 3, H // 3)).convert('RGB').save(f'out/{label_}_edit.jpg'); during('home again', lambda: d.press('home'))
say('android', sh('getprop ro.build.version.release').strip(), 'nova', sh(f'dumpsys package {N} | grep -E "versionName|targetSdk"').split(), 'policy', sh('settings get global hidden_api_policy').strip())
subprocess.run(['adb', 'root']); time.sleep(4); subprocess.run(['adb', 'wait-for-device'])
back_to_start(); subprocess.run(['adb', 'logcat', '-c']); step(lambda: look('as it comes'.replace(' ', '_')))
for l in hidden(): say('  log', l)
f = f'/data/data/{N}/shared_prefs/{N}_preferences.xml'; say('stored', [l for l in sh(f'grep -rh wallpaper_zoom /data/data/{N}/shared_prefs').splitlines()])
for v in ('false', 'true'):
    files = sh(f'grep -rl "<map" /data/data/{N}/shared_prefs').split(); main = f if f in files else max(files, key=lambda x: int(sh(f'stat -c %s {x}').strip() or 0)); say('file', main)
    sh(f"am force-stop {N}; sed -i '/wallpaper_zoom_effects/d; s#</map>#<boolean name=\\"wallpaper_zoom_effects\\" value=\\"{v}\\" /></map>#' {main}; kill -9 $(pidof {N}) 2>/dev/null"); time.sleep(3); d.press('home'); time.sleep(5)
    say('stored', sh(f'grep -h wallpaper_zoom {main}').strip()); subprocess.run(['adb', 'logcat', '-c']); step(lambda: look('switch_' + v))
    for l in hidden(): say('  log', l)
say('all hidden calls of Nova'); 
for l in sorted({re.sub(r'^\S+ +\S+ +', '', x)[:220] for x in subprocess.run(['adb', 'logcat', '-d'], capture_output=True, timeout=60).stdout.decode(errors='replace').splitlines() if 'Accessing hidden' in x and 'coil' in x})[:40]: say('  ', l)
say('minutes', round((time.time() - T0) / 60, 1))
