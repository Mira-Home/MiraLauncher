"""One device test, with the version before the change and the one after it."""
import os, subprocess, sys
def adb(*a, **k): return subprocess.run(['adb', *a], capture_output=True, text=k.pop('text', True), timeout=600)
good = True
for name in ('earlier', 'mira'):
    out = 'out/' + name; os.makedirs(out, exist_ok=True)
    for f in (name + '.apk', 'tests.apk'): print(f, adb('install', '-r', '-g', f).stdout)
    r = adb('shell', 'am instrument -w -e class app.miralauncher.LauncherTest#badgesGoWithTheirNotifications app.miralauncher.test/androidx.test.runner.AndroidJUnitRunner').stdout
    print(name, r); open(out + '/tests.txt', 'w').write(r); open(out + '/log.txt', 'w').write(adb('logcat', '-d').stdout); adb('logcat', '-c')
    adb('root'); adb('wait-for-device'); t = adb('exec-out', 'tar -c -C /data/data/app.miralauncher/files pictures', text=False).stdout; open(out + '/pictures.tar', 'wb').write(t); subprocess.run(['tar', '-x', '-C', out, '-f', out + '/pictures.tar'])
    adb('shell', 'rm -rf /data/data/app.miralauncher/files/pictures'); good = 'OK (1 test)' in r
sys.exit(0 if good else 1)
