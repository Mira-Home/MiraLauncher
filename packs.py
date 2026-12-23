"""The same apps with each icon pack, first in Nova and then in Mira, side by side."""
from common import *
import glob, json
M = 'app.miralauncher'; names = json.load(open('names.json')) # package: name
subprocess.run(['adb', 'install', '-r', '-g', 'mira.apk'])
for f in glob.glob('packs/*.apk'): say(f, subprocess.run(['adb', 'install', '-r', '--bypass-low-target-sdk-block', f], capture_output=True, text=True).stdout.strip())
def own(b, img):
    """The icon in a cell: the first tall band that differs from the background, on grey."""
    c = img.crop(b); bg = c.getpixel((2, 2)); m = ImageChops.difference(c, Image.new('RGB', c.size, bg)).convert('L').point(lambda v: 255 if v > 14 else 0)
    row = [m.crop((0, y, m.width, y + 1)).getbbox() is not None for y in range(m.height)]; y = 0
    while y < len(row):
        if row[y]:
            e = y
            while e < len(row) and row[e]: e += 1
            if e - y > c.width * .22:
                x = m.crop((0, y, m.width, e)).getbbox(); k = (x[0], y, x[2], e); g = Image.new('RGB', c.size, (128, 128, 128)); g.paste(c, (0, 0), m); return g.crop(k)
            y = e
        y += 1
def grid(pkg):
    out = {}; drawer(); time.sleep(1.5)
    for _ in range(6):
        img = d.screenshot().convert('RGB'); k = len(out)
        for n in tree().iter('node'):
            b = box(n) if n.get('bounds') else None
            if n.get('package') != pkg or n.get('long-clickable') != 'true' or not label(n) or label(n) in out or b[3] > H - 60 or b[1] < 60 or b[2] - b[0] > W / 3: continue
            i = own(b, img)
            if i: out[label(n)] = i
        if len(out) == k: break
        d.swipe(W // 2, int(H * .75), W // 2, int(H * .45), .4); time.sleep(1.2)
    home(); return out
def far(a, b):
    a = a.resize((48, 48)); b = b.resize((48, 48)); return round(sum(i * n for i, n in enumerate(ImageChops.difference(a, b).convert('L').histogram())) / 2304, 1)
def use_mira(pack):
    sh(f'am force-stop {M}')
    x = f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name='onboarded' value='true' /><string name='icon_pack'>{pack}</string><string name='night_mode'>OFF</string></map>"
    subprocess.run(['adb', 'shell', f"run-as {M} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/mira.xml'"], input=x.encode()); home(); time.sleep(6)
back_to_start(); nova = {'': grid(N)}; say('apps in Nova', list(nova['']))
for p, name in names.items():
    try:
        if not go(['Look & feel', 'Icon style', 'Icon theme']): continue
        if p == next(iter(names)): record('Nova, choosing an icon theme')
        if not go(['Look & feel', 'Icon style', 'Icon theme', name]): record(f'no {name} here'); continue
        time.sleep(2)
        for ok in ('Apply', 'OK', 'Done'):
            if find(ok) is not None: tap(ok); time.sleep(1)
        record(f'Nova, chose {name}'); home(); time.sleep(5); nova[p] = grid(N)
    except Exception: say('FAILED', name, traceback.format_exc()[-500:])
sh(f'cmd role add-role-holder android.app.role.HOME {M}; cmd package set-home-activity {M}/.ui.LauncherActivity; logcat -c')
use_mira(''); mira = {'': grid(M)}; say('apps in Mira', list(mira[''])); record('Mira')
for p in names:
    try: use_mira(p); mira[p] = grid(M)
    except Exception: say('FAILED in Mira', p, traceback.format_exc()[-500:])
for p, name in names.items():
    if p not in nova or p not in mira: say('\n##', name, 'missing in', 'Nova' if p not in nova else 'Mira'); continue
    apps = [a for a in nova[p] if a in mira[p] and a in nova[''] and a in mira['']]; say('\n##', name, p, len(apps), 'apps')
    sheet = Image.new('RGB', (420, 84 * len(apps) + 20), 'white'); dr = ImageDraw.Draw(sheet); dr.text((4, 4), f'{name}: Nova plain, Nova pack, Mira pack, Mira plain', fill='black')
    for i, a in enumerate(apps):
        n0, n1, m1, m0 = nova[''][a], nova[p][a], mira[p][a], mira[''][a]; tn, tm, x = far(n0, n1) > 6, far(m0, m1) > 6, far(n1, m1)
        for j, im in enumerate((n0, n1, m1, m0)): sheet.paste(im.resize((im.width * 72 // max(im.size), im.height * 72 // max(im.size))), (110 + j * 78, 22 + 84 * i))
        dr.text((2, 40 + 84 * i), f'{a[:16]}\n{x}', fill='red' if tn != tm or x > 25 else 'black')
        say('  ', a, 'Nova', 'themed' if tn else 'plain', n1.size, 'Mira', 'themed' if tm else 'plain', m1.size, 'apart', x, '<<<' if tn != tm or x > 25 else '')
    sheet.save(f'out/pack_{p}.png')
crash = [l for l in sh('logcat -d').split('\n') if 'FATAL EXCEPTION' in l or f'Process: {M}' in l]; say('crashes', crash)
say('minutes', round((time.time() - T0) / 60, 1))
