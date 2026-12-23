"""Does the real Sesame accept Mira, and do its shortcuts turn up in Mira's search and long-press menu?"""
import subprocess, time, re, os, sys, xml.etree.ElementTree as E
import uiautomator2 as u2
os.makedirs('out', exist_ok=True); Z = 'ninja.sesame.app.edge'; M = 'app.miralauncher'; n = 0
def say(*a):
    print(*a, flush=True)
    with open('out/log.txt', 'a') as f: f.write(' '.join(map(str, a)) + '\n')
def adb(*a): r = subprocess.run(['adb', *a], capture_output=True, text=True, errors='replace', timeout=300); return (r.stdout + r.stderr).strip()
def sh(c): return adb('shell', c)
say(adb('install', '-g', os.environ['RUNNER_TEMP'] + '/sesame.apk')); say(adb('install', '-g', 'mira.apk')); say(adb('root')); time.sleep(3); adb('wait-for-device')
sh('svc power stayon true; wm dismiss-keyguard; settings put global hide_error_dialogs 1')
d = u2.connect(); W, H = d.window_size()
def nodes(): return [x for x in E.fromstring(d.dump_hierarchy().encode()).iter('node') if x.get('package') != 'com.android.systemui' and (x.get('text') or x.get('content-desc'))]
def name(x): return (x.get('text') or x.get('content-desc')).strip()
def mid(x): b = list(map(int, re.findall(r'\d+', x.get('bounds')))); return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def look(what):
    global n; n += 1; d.screenshot().convert('RGB').resize((W // 3, H // 3)).save(f'out/{n:02d}_{what}.jpg'); L = nodes()
    say(f'== {n:02d} {what}', sh('dumpsys window | grep mCurrentFocus'))
    for x in L: say('    ', repr(name(x)[:200]), 'C' if x.get('clickable') == 'true' else '', x.get('checked') if x.get('checkable') == 'true' else '', x.get('bounds'))
    return [name(x) for x in L]
def tap(pattern, hold=False):
    for x in nodes():
        if re.fullmatch(pattern, name(x), re.I | re.S): (d.long_click if hold else d.click)(*mid(x)); say('   held' if hold else '   tapped', name(x)[:60]); time.sleep(2); return True
    say('   no', pattern); return False
def home(): d.press('home'); time.sleep(2)
for _ in range(8):
    if any('launcher' in name(x).lower() and 'respond' in name(x) for x in nodes()): tap('close app')
    time.sleep(2)
# Sesame first, as somebody who uses it has it: through its welcome, with what it asks for.
sh(f'cmd role add-role-holder android.app.role.HOME {M}; cmd package set-home-activity {M}/.ui.LauncherActivity')
sh(f'appops set {Z} GET_USAGE_STATS allow; appops set {Z} SYSTEM_ALERT_WINDOW allow; appops set {Z} MANAGE_EXTERNAL_STORAGE allow')
sh(f'monkey -p {Z} -c android.intent.category.LAUNCHER 1'); time.sleep(6)
sh(f'dumpsys package {Z} | grep -i NotificationWatch'); sh(f'cmd notification allow_listener {Z}/ninja.sesame.app.edge.behavior.NotificationWatchService')
idle = 0
for i in range(45):
    T = look(f'welcome{i}'); f = sh('dumpsys activity activities | grep -m1 -iE "topResumedActivity|mResumedActivity"'); say('front', f)
    # Signing in to Google is not needed for this. Whatever covers Sesame is left with the back button, and Sesame is opened again.
    if 'google.android.gms' in f: d.press('back'); time.sleep(3); continue
    if i > 3 and Z in f and 'Ftux' not in f: break
    if Z not in f and not any(x in ('Cancel', 'Allow') for x in T): sh(f'monkey -p {Z} -c android.intent.category.LAUNCHER 1'); time.sleep(5); continue
    if any('Add account' in x for x in T): tap('cancel'); continue
    if any(tap(p) for p in ['.*i understand.*', 'while using the app|only this time', 'allow', 'next', 'done|finish.*', 'skip.*|not now|no thanks|later|maybe later', 'got it.*|ok|continue|let.s go.*']): idle = 0; continue
    if any(re.match('open .* launcher', x, re.I) for x in T):
        sh('logcat -c'); tap('open .* launcher'); time.sleep(5); look('opened_by_sesame')
        if tap('turn on'): time.sleep(4); look('after_turning_on'); say('Sesame says:', sh(f'content query --uri "content://ninja.sesame.app.provider.config/integration?package={M}"'), '| bound:', sh(f'dumpsys activity services {Z} | grep -i SesameConnect'))
        say('what its button opened:', sh('logcat -d | grep -E "START u0|SSME" | cut -c1-400 | tail -20')); break
    idle += 1; time.sleep(4)
    if idle == 6: d.press('back')
    if idle > 10: break
home(); look('mira'); tap('start fresh'); home()
for _ in range(6):
    look('mira_setup')
    if not tap('start fresh|next|skip|not now|done|finish|ok|continue'): break
    if 'Apps' in [name(x) for x in nodes()]: break
def turn_on():
    if 'name="sesame" value="true"' in sh(f'cat /data/data/{M}/shared_prefs/mira.xml'): return say('on already')
    say(sh(f'am start -n {M}/.settings.SettingsActivity --es app.miralauncher.PAGE search')); time.sleep(3)
    for _ in range(5):
        if tap('shortcuts from sesame'): break
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .35), .3); time.sleep(1)
    time.sleep(2); look('question')
    for i in range(3):
        if 'sesame' not in sh('dumpsys window | grep mCurrentFocus'): break
        if not any(tap(p) for p in ['allow|yes|enable|accept|agree|ok|confirm', 'continue|next']): break
        look(f'answered{i}')
    time.sleep(2); return look('after')
turn_on()
say('asked Sesame:', sh(f'content query --uri "content://ninja.sesame.app.provider.config/integration?package={M}"'))
say('stored by Mira:', sh(f"grep -r '\"sesame\"' /data/data/{M}/shared_prefs"))
home(); time.sleep(4); say('bound:', sh(f'dumpsys activity services {Z} | grep -E "ServiceRecord|ConnectionRecord|{M}" | head -20'))
# What Sesame lets its user decide, and what it offers every launcher.
sh(f'am start -a ninja.sesame.app.action.OPEN_SETTINGS -p {Z}'); time.sleep(4); look('sesame_settings')
for i in range(3): d.swipe(W // 2, int(H * .8), W // 2, int(H * .3), .3); time.sleep(1); look(f'sesame_settings_{i}')
def explore(what):
    for k in range(6):
        T = look(f'{what}_{k}'); d.swipe(W // 2, int(H * .75), W // 2, int(H * .35), .4); time.sleep(1.5)
        if [name(x) for x in nodes()] == T: break
for t in ('Setup', 'Settings'):
    sh(f'am start -a {Z.rsplit(".", 1)[0]}.action.OPEN_SETTINGS -p {Z}'); time.sleep(4)
    if tap(t): time.sleep(2); explore('tab_' + t)
    for w in ('.*integrat.*', '.*launcher.*'):
        if tap(w): time.sleep(4); explore('tab_' + t + '_launcher'); say('front', sh('dumpsys activity activities | grep -m1 -iE "topResumedActivity|mResumedActivity"')); d.press('back'); time.sleep(2)
turn_on(); say('asked Sesame after its setup:', sh(f'content query --uri "content://ninja.sesame.app.provider.config/integration?package={M}"'))
sh(f'am start -a ninja.sesame.app.action.OPEN_SEARCH -p {Z} --es query set'); time.sleep(4); look('sesame_search'); home()
say('for any launcher:', sh('cmd package query-activities --brief -a android.intent.action.CREATE_SHORTCUT | grep -i sesame'))
found = {}
for q in ('set', 'wifi', 'chr', 'cast', 'watch', 'tip', 'storage'): # the last four are Sesame's own
    home(); tap('search'); time.sleep(1); d.send_keys(q, clear=True) if q else None; time.sleep(3); found[q] = look('search_' + q); d.press('back'); d.press('back')
menus = {}
for a in ('Chrome', 'Messages', 'Phone', 'Camera'):
    home(); tap(a, hold=True); time.sleep(1); menus[a] = look('menu_' + a); d.press('back')
home(); tap('Chrome', hold=True); time.sleep(1)
if tap('.*make a shortcut.*|.*more shortcuts.*'): time.sleep(3); look('maker')
say('MIRA AND SESAME:'); say(sh('logcat -d -s Sesame:V | tail -60'))
with open('out/logcat.txt', 'w') as f: f.write(adb('logcat', '-d')[-6000000:])
