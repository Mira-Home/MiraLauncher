import subprocess, time, re, os, xml.etree.ElementTree as E
os.makedirs('out', exist_ok=True)
N = 'com.teslacoilsw.launcher'
log = open('out/walk.txt', 'w'); T0 = time.time(); shots = 0
def say(*a):
    s = ' '.join(map(str, a)); print(s, flush=True); log.write(s + '\n'); log.flush()
def sh(c):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, timeout=60).stdout.decode(errors='replace')
    except subprocess.TimeoutExpired: return ''
def shot(name):
    with open(f'out/{name}.png', 'wb') as f: f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
def dump():
    for _ in range(4):
        sh('rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml')
        x = sh('cat /sdcard/w.xml')
        try: return E.fromstring(x[x.index('<'):])
        except Exception: time.sleep(.7)
    return E.Element('none')
def box(n): return list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
def tap(n):
    b = box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(.9)
def back(): sh('input keyevent BACK'); time.sleep(.8)
def label(n): return n.get('text') or n.get('content-desc') or ''
def texts(n): return [label(x) for x in n.iter('node') if label(x)]
def find(r, t): return next((n for n in r.iter('node') if re.fullmatch(t, label(n), re.I)), None)
def show(r, title):
    say(f'\n=== {title}  [{sh("dumpsys window | grep mCurrentFocus").strip()[-90:]}]')
    for n in r.iter('node'):
        if label(n) or n.get('checkable') == 'true' or n.get('clickable') == 'true':
            say('  ', n.get('class').split('.')[-1], '#' + n.get('resource-id').split('/')[-1], repr(label(n)), ''.join(k[0].upper() for k in ('clickable', 'checkable', 'checked', 'long-clickable') if n.get(k) == 'true'), n.get('bounds'))
sh('settings put global hide_error_dialogs 1; svc power stayon true; wm dismiss-keyguard')
print(subprocess.run(['adb', 'install', '-g', 'nova.apk'], capture_output=True))
sh(f'cmd package set-home-activity {N}/.NovaLauncher'); sh('input keyevent HOME'); time.sleep(12)
# First start: whatever it asks, step by step.
for i in range(12):
    r = dump(); show(r, f'start {i}'); shot(f'start{i}')
    b = next((b for b in (find(r, t) for t in ('next', 'continue', 'agree.*', 'accept.*', 'i agree', 'got it', 'skip', 'start.*', 'done', 'apply', 'finish', 'no thanks', 'not now', 'ok')) if b is not None), None)
    if b is None: break
    tap(b); time.sleep(2)
say('\nexported activities'); say(sh(f'dumpsys package {N} | grep -iE "settings|preference" | sort -u | head -40'))
