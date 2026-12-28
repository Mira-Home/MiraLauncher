"""The device test that puts people with photos into the phone's contacts and looks for them in the search."""
import os, subprocess, sys
os.makedirs('out', exist_ok=True)
def adb(*a, **k): return subprocess.run(['adb', *a], capture_output=True, text=k.pop('text', True), timeout=600)
for f in ('mira.apk', 'tests.apk'): print(f, adb('install', '-r', '-g', f).stdout)
r = adb('shell', 'am instrument -w -e class app.miralauncher.LauncherTest#searchShowsPhotosOfPeople,app.miralauncher.LauncherTest#searchFindsEvents app.miralauncher.test/androidx.test.runner.AndroidJUnitRunner').stdout
print(r); open('out/tests.txt', 'w').write(r); open('out/log.txt', 'w').write(adb('logcat', '-d').stdout)
adb('root'); adb('wait-for-device'); t = adb('exec-out', 'tar -c -C /data/data/app.miralauncher/files pictures', text=False).stdout; open('out/pictures.tar', 'wb').write(t); subprocess.run(['tar', '-x', '-C', 'out', '-f', 'out/pictures.tar'])
sys.exit(0 if 'OK (2 tests)' in r else 1)
