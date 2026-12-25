"""Does hiding the clock change anything else on the status bar? With the build before the fix and the one after it, on a plain status bar."""
import subprocess, os, re, time, io
from PIL import Image
N = 'app.miralauncher'; os.makedirs('out', exist_ok=True); log = open('out/log.txt', 'w')
def say(*a): s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def adb(*a): r = subprocess.run(['adb', *a], capture_output=True, timeout=180); return r.stdout
def sh(c): return adb('shell', c).decode(errors='replace').strip()
bars = []
def look(name):
    time.sleep(2); p = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p'))).convert('RGB'); p = p.crop((0, 0, p.width, 130)); bars.append(p); say(name, '| list:', repr(sh('settings get secure icon_blacklist')))
adb('root'); time.sleep(3); say('Android', sh('getprop ro.build.version.release'))
def pref(v): # Mira's setting, as its page would store it, then a start and a stop of the home screen
    f = f'/data/data/{N}/shared_prefs/mira.xml'; sh(f'am force-stop {N}')
    s = sh(f'cat {f}'); s = re.sub(r'\s*<string name="status_bar_clock">.*?</string>', '', s).replace('</map>', f'<string name="status_bar_clock">{v}</string></map>')
    open('m.xml', 'w').write(s); adb('push', 'm.xml', '/data/local/tmp/m.xml'); sh(f'cat /data/local/tmp/m.xml > {f}'); sh('input keyevent HOME')
sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0')
for apk in ('before.apk', 'mira.apk'):
    sh(f'pm uninstall {N}'); sh('settings delete secure icon_blacklist'); adb('install', '-g', apk); sh(f'pm grant {N} android.permission.WRITE_SECURE_SETTINGS'); sh(f'cmd role add-role-holder android.app.role.HOME {N}; cmd package set-home-activity {N}/.ui.LauncherActivity')
    sh('input keyevent HOME'); time.sleep(5); sh('input keyevent HOME'); look(apk + ' before')
    pref('ALWAYS'); look(apk + ' clock hidden'); pref('SHOW'); look(apk + ' clock back')
o = Image.new('RGB', (bars[0].width, 134 * len(bars)), 'red')
for i, b in enumerate(bars): o.paste(b, (0, 134 * i))
o.save('out/bars.png'); say('crashes', adb('logcat', '-d', '-b', 'crash').decode(errors='replace')[:400])
