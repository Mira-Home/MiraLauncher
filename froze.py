"""Random input on the settings, again and again from a fresh start: how often does Mira stop responding?"""
import os, subprocess, sys, time
P = 'app.miralauncher'; os.makedirs('out', exist_ok=True); part = sys.argv[1]; first = 100 * int(part.split()[-1])
def sh(c, t=120):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, errors='replace', timeout=t).stdout
    except subprocess.TimeoutExpired: return 'TIMEOUT'
log = open('out/froze.txt', 'w')
def say(*a): print(*a, flush=True); print(*a, file=log, flush=True)
say(subprocess.run(['adb', 'install', '-r', '-g', 'mira.apk'], capture_output=True, text=True).stdout.strip())
import random
r = random.Random(first); begin = time.time(); PAGE = f'am start -n {P}/.settings.SettingsActivity --es app.miralauncher.PAGE themes_night -f 0x10008000'
def focus(): return ' '.join(x.strip() for x in sh('dumpsys window windows | grep mCurrentFocus').splitlines())
def keep(name, o=''): open(f'out/{name}.txt', 'w').write(o + sh('dumpsys window windows') + '\n\n' + sh('dumpsys activity activities') + '\n\n' + sh('logcat -d'))
sh(f'cmd package set-home-activity {P}/.ui.LauncherActivity'); sh('logcat -c')
def direct(minutes):
    """Opens the choice of dark mode, takes another and opens it again, faster than any hand."""
    end = time.time() + minutes * 60; n = stuck = leaks = 0; sh(PAGE); time.sleep(3); open('out/start.png', 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
    while time.time() < end:
        n += 1; keys = ' '.join(str(r.choice([19, 20, 20, 21, 22, 23, 23, 23, 23, 61])) for _ in range(30)); sh('input keyevent ' + keys); f = focus()
        if 'miralauncher' not in f or 'EXITING' in f:
            time.sleep(3); g = focus()
            if 'EXITING' in g or 'null' in g: stuck += 1; say('STUCK', n, g, keys); keep(f'stuck-{n}') if stuck < 4 else None
            sh('input keyevent 4 4'); sh(f'am force-stop {P}'); sh(PAGE); time.sleep(2)
        elif n % 25 == 0: sh(PAGE); time.sleep(1)
        w = sh('logcat -d').count('has leaked window')
        if w: leaks += w; keep(f'leak-{n}') if leaks < 4 else None; sh('logcat -c')
        elif n % 10 == 0: sh('logcat -c')
    say(f'{part}: direct {n} times, {stuck} stuck, {leaks} windows left behind')
direct(12)
begin = time.time(); rounds = frozen = crashed = 0; seed = first
while time.time() - begin < 25 * 60:
    # Every other round has the seed that showed it.
    s = 42 if rounds % 2 == 0 else seed; seed += 1; rounds += 1
    sh(f'pm clear {P}'); sh(f'cmd package set-home-activity {P}/.ui.LauncherActivity'); sh('settings put global animator_duration_scale 0'); sh('logcat -c'); sh('am start -W -a android.intent.action.MAIN -c android.intent.category.HOME')
    o = sh(f'monkey -p {P} -s {s} --throttle 40 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions --ignore-crashes --ignore-timeouts 700', 150)
    leak = sh('logcat -d').count('has leaked window')
    if leak: keep(f'left-{rounds}-{s}')
    if '// CRASH: ' + P in o: crashed += 1; open(f'out/crash-{rounds}-{s}.txt', 'w').write(o)
    if '// NOT RESPONDING: ' + P in o or o == 'TIMEOUT':
        frozen += 1; say('FROZEN', rounds, 'seed', s); open(f'out/frozen-{rounds}-{s}.txt', 'w').write(o + '\n\n' + sh('dumpsys window windows') + '\n\n' + sh('dumpsys activity activities') + '\n\n' + sh('logcat -d'))
    say('round', rounds, 'seed', s, 'leaked windows', leak)
say(f'{part}: {rounds} rounds, {frozen} frozen, {crashed} crashed')
