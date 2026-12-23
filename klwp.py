"""Does a tap on the home screen reach a wallpaper made with KLWP? One whose whole face is a button that turns it from red to green."""
import subprocess, time, re, os, sys, json, zipfile, glob, xml.etree.ElementTree as E
import uiautomator2 as u2
os.makedirs('out', exist_ok=True); K = 'org.kustom.wallpaper'; M = 'app.miralauncher'; n = 0
def say(*a):
    print(*a, flush=True)
    with open('out/log.txt', 'a') as f: f.write(' '.join(map(str, a)) + '\n')
def adb(*a): r = subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=300); return (r.stdout + r.stderr).strip()
def sh(c): return adb('shell', c)
preset = {'preset_info': {'version': 11, 'title': 'Button', 'description': '', 'author': 'Mira', 'email': '', 'width': 1080, 'height': 2400},
  'preset_root': {'internal_type': 'RootLayerModule', 'background_type': 'COLOR', 'background_color': '#FF0000C0', 'globals_list': {'on': {'type': 'SWITCH', 'title': 'on', 'index': 1, 'value': '0'}},
    'viewgroup_items': [{'internal_type': 'ShapeModule', 'internal_title': 'Button', 'shape_type': 'RECT', 'shape_width': 3000, 'shape_height': 5000, 'paint_color': '#FFC00000',
      'internal_toggles': {'paint_color': 10}, 'internal_formulas': {'paint_color': '$if(gv(on)=1, #FF00C000, #FFC00000)$'},
      'internal_events': [{'type': 'SINGLE_TAP', 'action': 'SWITCH_GLOBAL', 'switch': 'on'}]}]}}
with zipfile.ZipFile('Button.klwp', 'w') as z: z.writestr('preset.json', json.dumps(preset))
say(adb('install', '-g', 'klwp.apk')); say(adb('root')); time.sleep(3); adb('wait-for-device')
# Its own folder, as anyone using it has one, with the wallpaper in it. It may also read the copy that is handed over: this is about taps, not files.
sh('mkdir -p /sdcard/Kustom/wallpapers'); adb('push', 'Button.klwp', '/sdcard/Kustom/wallpapers/Button.klwp'); adb('push', 'Button.klwp', '/data/local/tmp/Button.klwp'); F = '/data/local/tmp/Button.klwp'
sh(f'chmod 644 {F}; setenforce 0; svc power stayon true; wm dismiss-keyguard; settings put global hide_error_dialogs 1')
d = u2.connect(); W, H = d.window_size()
def nodes(): return [x for x in E.fromstring(d.dump_hierarchy().encode()).iter('node') if x.get('package') != 'com.android.systemui' and (x.get('text') or x.get('content-desc'))]
def name(x): return (x.get('text') or x.get('content-desc')).strip()
def look(what):
    global n; n += 1; i = d.screenshot().convert('RGB'); i.resize((W // 3, H // 3)).save(f'out/{n:02d}_{what}.jpg')
    say(f'== {n:02d} {what}', sh('dumpsys window | grep mCurrentFocus'))
    for x in nodes(): say('    ', name(x)[:200], x.get('clickable'), x.get('bounds'))
    return i
def tap(pattern):
    for x in reversed(nodes()): # a button comes after the title that has the same words
        if re.fullmatch(pattern, name(x), re.I):
            b = list(map(int, re.findall(r'\d+', x.get('bounds')))); d.click((b[0] + b[2]) // 2, (b[1] + b[3]) // 2); say('   tapped', name(x)); time.sleep(2); return True
    return False
STEPS = ["let.s go!?", 'use this folder', 'allow', 'kustom', 'select folder', 'ok|got it|done|continue|next|skip|accept|agree|yes', 'import|load']
def through(what, rounds=12):
    for i in range(rounds):
        time.sleep(2.5); look(f'{what}{i}'); f = sh('dumpsys window | grep mCurrentFocus')
        # Its list of wallpapers and its editor are where this is meant to end.
        if any('use this folder' in name(x) and 'Can' in name(x) for x in nodes()): tap('kustom'); continue # Android shares only a folder of its own, not all of the storage
        if 'LoaderActivity' in f or 'Editor' in f or not any(tap(p) for p in STEPS if p != 'kustom'): return
# The phone's own launcher is slow to start and then complains about itself. Anything of Mira's that does not respond stays on screen.
for _ in range(10):
    if any('Pixel Launcher' in name(x) for x in nodes()): tap('close app')
    time.sleep(3)
sh(f'monkey -p {K} -c android.intent.category.LAUNCHER 1'); time.sleep(6); through('first')
tap('import'); time.sleep(3); through('folder'); d.press('back')
say(sh(f'am start -a android.intent.action.VIEW -t application/octet-stream -d file://{F} -p {K}')); time.sleep(8); through('open', 4)
# The test advertisement of the free version never offers a way to close it, so the phone is offline from here on.
sh('svc wifi disable; svc data disable; cmd connectivity airplane-mode enable'); time.sleep(4); say('online:', sh('ping -c1 -W2 8.8.8.8 | tail -2'))
if 'Editor' not in sh('dumpsys window | grep mCurrentFocus'):
    sh(f'am force-stop {K}; monkey -p {K} -c android.intent.category.LAUNCHER 1'); time.sleep(6); tap('library'); time.sleep(4); look('library'); tap('button'); time.sleep(8); look('chosen')
    # The free version shows a full-screen advertisement first. It is watched to its end and then closed, as anyone would.
    for i in range(8):
        f = sh('dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity"'); say(f)
        if K + '/org.kustom' in f and 'Loader' not in f: break
        if tap('got it'): continue
        if 'Loader' in f: tap('edit|load|open') or tap('button'); time.sleep(8)
        else: time.sleep(20); tap('close|skip.*|x') or d.press('back'); time.sleep(3)
        look(f'ad{i}')
    tap('got it'); time.sleep(5); look('chosen2')
say(sh(f'find /data/data/{K}/files /sdcard/Kustom | head -60'))
for _ in range(4): # its welcome, and that the wallpaper has been loaded
    if not tap('ok'): break
if any(name(x) == 'Load Preset' for x in nodes()): d.click(int(W * .95), int(H * .6)); time.sleep(2) # beside the drawer closes it
look('editor'); tap('save.*') or d.click(int(W * .7), int(H * .079)); time.sleep(6); look('saved'); tap('ok|set|set wallpaper|yes'); time.sleep(3); look('after_saving')
say(sh(f'am start -a android.service.wallpaper.CHANGE_LIVE_WALLPAPER --ecn android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT {K}/{K}.WpGLService')); time.sleep(5); look('chooser')
tap('set wallpaper|set|apply|use this wallpaper'); time.sleep(2); look('chooser2'); tap('home screen'); time.sleep(3)
say('wallpaper', sh('dumpsys wallpaper | grep -i mWallpaperComponent'))
def colour(i): r, g, b = i.getpixel((W // 2, int(H * .62))); return 'green' if g > 120 and r < 80 else 'red' if r > 120 and g < 80 else f'{r},{g},{b}'
seen = {}; sh('setenforce 1')
for which in ('old', 'new'): # the version before taps were passed on must not work, or this proves nothing
    adb('uninstall', M); say(which, adb('install', '-g', glob.glob(which + '/*.apk')[0])); sh(f'cmd role add-role-holder android.app.role.HOME {M}'); d.press('home'); time.sleep(5)
    for _ in range(12):
        look(which + '_setup')
        if not tap('skip|next|later|not now|start|start empty|done|finish|go to the home screen|ok|continue'): break
    d.press('home'); time.sleep(3); seen[which] = [colour(look(which + '_before'))]
    for i in range(3): d.click(W // 2, int(H * .45)); time.sleep(3); seen[which].append(colour(look(f'{which}_tap{i}')))
    say('RESULT', which, seen[which])
with open('out/logcat.txt', 'w') as f: f.write(adb('logcat', '-d')[-3000000:])
sys.exit(0 if len(set(seen['new'])) == 2 and len(set(seen['old'])) == 1 else 'A tap did not turn the wallpaper from one colour to the other')
