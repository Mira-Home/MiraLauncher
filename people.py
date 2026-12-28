"""One device test, with the version before the change, the one after it, and the one before it again, all with the same rights."""
import os, subprocess, sys, time
def adb(*a, **k): return subprocess.run(['adb', *a], capture_output=True, text=k.pop('text', True), timeout=600)
def rights(how): adb(how); time.sleep(4); adb('wait-for-device'); return adb('shell', 'id -u').stdout.strip()
result = []
for i, name in enumerate(('earlier', 'mira', 'earlier')):
    out = f'out/{i}-{name}'; os.makedirs(out, exist_ok=True); who = rights('unroot')
    for f in (name + '.apk', 'tests.apk'): print(f, adb('install', '-r', '-d', '-g', f).stdout)
    r = adb('shell', 'am instrument -w -e class app.miralauncher.LauncherTest#badgesGoWithTheirNotifications app.miralauncher.test/androidx.test.runner.AndroidJUnitRunner').stdout
    print(i, name, 'as', who, r, flush=True); open(out + '/tests.txt', 'w').write(f'as {who}\n' + r); open(out + '/log.txt', 'w').write(adb('logcat', '-d').stdout); adb('logcat', '-c')
    rights('root'); t = adb('exec-out', 'tar -c -C /data/data/app.miralauncher/files pictures', text=False).stdout; open(out + '/pictures.tar', 'wb').write(t); subprocess.run(['tar', '-x', '-C', out, '-f', out + '/pictures.tar'])
    adb('shell', 'rm -rf /data/data/app.miralauncher/files/pictures'); result.append((name, 'OK (1 test)' in r))
print('RESULT', result); sys.exit(0 if result[1][1] else 1)
