"""Does Mira's main thread ever stand still while its own wallpaper comes and goes? If so, where does every thread stand?"""
import os, subprocess, sys, time, re
P = 'app.miralauncher'; part = sys.argv[1]; apk = 'earlier.apk' if 'old' in part else 'mira.apk'; glass = 'glass' in part; os.makedirs('out', exist_ok=True)
def adb(*a, t=120):
    try: return subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=t).stdout
    except subprocess.TimeoutExpired: return 'TIMEOUT'
sh = lambda c, t=120: adb('shell', c, t=t)
log = open('out/hang.txt', 'w')
def say(*a): print(*a, flush=True); print(*a, file=log, flush=True)
adb('root'); time.sleep(4); adb('wait-for-device'); say(adb('install', '-r', '-g', apk).strip(), adb('install', '-r', '-g', 'tests.apk').strip()); sh('logcat -G 8M')
if 'fill' in part:
    for i in range(3): say(part, sh(f'am instrument -w -e class {P}.WallpaperPhoneTest#aWallpaperThatWaitsStopsNothingElse {P}.test/androidx.test.runner.AndroidJUnitRunner', t=240)[-900:], sh('logcat -d -s MiraHang')[-400:])
    sys.exit()
begin = time.time(); hung = runs = 0
while time.time() - begin < 38 * 60:
    runs += 1; sh('logcat -c'); left = int((38 * 60 - (time.time() - begin)) / 60) + 1
    go = subprocess.Popen(['adb', 'shell', f'am instrument -w -e class {P}.HangProbe -e minutes {left} -e glass {str(glass).lower()} {P}.test/androidx.test.runner.AndroidJUnitRunner'], stdout=open(f'out/run-{runs}.txt', 'w'))
    while go.poll() is None:
        time.sleep(3); o = sh('logcat -d -s MiraHang')
        if 'HUNG' in o:
            hung += 1; say(f'run {runs}', re.findall(r'HUNG after \d+', o)[-1]); pid = sh(f'pidof {P}').split()[0]
            if hung < 6: open(f'out/threads-{hung}.txt', 'w').write(sh(f'debuggerd -b {pid}')); open(f'out/java-{hung}.txt', 'w').write(sh(f'debuggerd -j {pid}')); open(f'out/flinger-{hung}.txt', 'w').write(sh('dumpsys SurfaceFlinger') + sh('dumpsys window')); open(f'out/log-{hung}.txt', 'w').write(sh('logcat -d'))
            sh(f'am force-stop {P}'); break
    try: go.wait(60)
    except subprocess.TimeoutExpired: go.kill()
    o = sh('logcat -d -s MiraHang'); say(f'run {runs}', o.strip().splitlines()[-1] if o.strip() else '?')
    if 'END' in o: break
say(f'{part}: {hung} times still')
