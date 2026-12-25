"""Does hiding the clock change anything else on the status bar? With the build before the fix and the one after it, on a plain status bar."""
import subprocess, os, re, time, io
from PIL import Image
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); log = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a): r = subprocess.run(['adb', *a], capture_output=True, timeout=180); return r.stdout
def sh(c): return adb('shell', c).decode(errors='replace').strip()
bars = []
def look(name, want=None): # want: whether the clock should be on the list; given ten seconds, then the picture, as the status bar follows the list
    end = time.time() + 10; v = lambda: sh('settings get secure icon_blacklist')
    while want is not None and ('clock' in v().split(',')) != want and time.time() < end: time.sleep(.5)
    time.sleep(3); p = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p'))).convert('RGB'); p = p.crop((0, 0, p.width, 130)); bars.append(p)
    ok = want is None or ('clock' in v().split(',')) == want; say(len(bars), name, '| list:', repr(v()), '' if ok else 'NOT AS IT SHOULD BE', '| note:', re.findall(r'clock_hidden" value="(.*?)"', sh(f'cat /data/data/{N}/shared_prefs/mira.xml')))
adb('root'); time.sleep(3); say('Android', sh('getprop ro.build.version.release'))
def pref(v): # Mira's setting, as its page would store it, then a start and a stop of the home screen
    f = f'/data/data/{N}/shared_prefs/mira.xml'; sh(f'am force-stop {N}')
    s = sh(f'cat {f}'); s = re.sub(r'\s*<string name="status_bar_clock">.*?</string>', '', s).replace('</map>', f'<string name="status_bar_clock">{v}</string></map>')
    open('m.xml', 'w').write(s); adb('push', 'm.xml', '/data/local/tmp/m.xml'); sh(f'am force-stop {N}; cat /data/local/tmp/m.xml > {f}; am force-stop {N}'); time.sleep(1); sh('input keyevent HOME')
sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0')
for apk in ('before.apk', 'mira.apk'):
    sh(f'pm uninstall {N}'); sh('settings delete secure icon_blacklist'); adb('install', '-g', apk); sh(f'pm grant {N} android.permission.WRITE_SECURE_SETTINGS'); sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity')
    sh('input keyevent HOME'); time.sleep(5); sh('input keyevent HOME'); look(apk + ' before', False)
    pref('ALWAYS'); look(apk + ' always hidden', True); pref('SHOW'); look(apk + ' shown again', False)
    pref('HOME'); look(apk + ' hidden on the home screen', True); sh('am start -a android.settings.SETTINGS'); look(apk + ' same, in another app', False)
    sh('input keyevent HOME'); look(apk + ' same, at home again', True); pref('SHOW'); look(apk + ' shown again', False)
# Without Mira: does Android's demo status bar draw signs twice by itself when the list changes?
sh(f'am force-stop {N}; pm uninstall {N}; settings delete secure icon_blacklist; input keyevent HOME'); time.sleep(3)
def demo(c): sh(f'am broadcast -a com.android.systemui.demo -e command {c}')
sh('settings put global sysui_demo_allowed 1'); demo('enter'); demo('clock -e hhmm 1000'); demo('notifications -e visible false'); look('no Mira, demo')
sh('settings put secure icon_blacklist rotate,headset,clock'); look('no Mira, demo, all three left out'); sh('settings delete secure icon_blacklist'); look('no Mira, demo, nothing chosen again')
demo('exit'); look('no Mira, demo over')
o = Image.new('RGB', (bars[0].width, 134 * len(bars)), 'red')
for i, b in enumerate(bars): o.paste(b, (0, 134 * i))
o.save('out/bars.png'); say('crashes', adb('logcat', '-d', '-b', 'crash').decode(errors='replace')[:400])
