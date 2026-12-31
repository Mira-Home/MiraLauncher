"""Random input on the settings, again and again from a fresh start: how often does Mira stop responding?"""
import os, subprocess, sys, time
P = 'app.miralauncher'; os.makedirs('out', exist_ok=True); part = sys.argv[1]; first = 100 * int(part.split()[-1])
def sh(c, t=120):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return 'TIMEOUT'
log = open('out/froze.txt', 'w')
def say(*a): print(*a, flush=True); print(*a, file=log, flush=True)
say(subprocess.run(['adb', 'install', '-r', '-g', 'mira.apk'], capture_output=True, text=True).stdout.strip())
begin = time.time(); rounds = frozen = crashed = 0; seed = first
while time.time() - begin < 40 * 60:
    # Every other round has the seed that showed it.
    s = 42 if rounds % 2 == 0 else seed; seed += 1; rounds += 1
    sh(f'pm clear {P}'); sh(f'cmd package set-home-activity {P}/.ui.LauncherActivity'); sh('settings put global animator_duration_scale 0'); sh('logcat -c'); sh('am start -W -a android.intent.action.MAIN -c android.intent.category.HOME')
    o = sh(f'monkey -p {P} -s {s} --throttle 40 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions --ignore-crashes --ignore-timeouts 700', 150)
    leak = sh('logcat -d').count('has leaked window')
    if '// CRASH: ' + P in o: crashed += 1; open(f'out/crash-{rounds}-{s}.txt', 'w').write(o)
    if '// NOT RESPONDING: ' + P in o or o == 'TIMEOUT':
        frozen += 1; say('FROZEN', rounds, 'seed', s); open(f'out/frozen-{rounds}-{s}.txt', 'w').write(o + '\n\n' + sh('dumpsys window windows') + '\n\n' + sh('dumpsys activity activities') + '\n\n' + sh('logcat -d'))
    say('round', rounds, 'seed', s, 'leaked windows', leak)
say(f'{part}: {rounds} rounds, {frozen} frozen, {crashed} crashed')
