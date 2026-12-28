"""An icon pack for the 340 apps of many.py: three of four have an icon of their own in it, the others get its background and mask."""
import os, subprocess, glob, colorsys, random
from PIL import Image, ImageDraw
A = os.environ['ANDROID_HOME']; T = sorted(glob.glob(A + '/build-tools/*'))[-1]; J = sorted(glob.glob(A + '/platforms/android-*/android.jar'))[-1]; r = random.Random(9); n = 256; O = 'o/pack'
for x in ('drawable-nodpi', 'xml', 'values'): os.makedirs(f'{O}/res/{x}', exist_ok=True)
def tint(h, s, v): return tuple(int(255 * x) for x in colorsys.hsv_to_rgb(h % 1, s, v))
def plate(h):
    """A round plate that goes from one colour to another."""
    a, b = tint(h, .7, .95), tint(h + .12, .8, .6); im = Image.new('RGBA', (n, n)); p = Image.linear_gradient('L').resize((n, n)); g = Image.composite(Image.new('RGBA', (n, n), b), Image.new('RGBA', (n, n), a), p); m = Image.new('L', (n, n)); ImageDraw.Draw(m).ellipse((8, 8, n - 8, n - 8), fill=255); im.paste(g, (0, 0), m); return im
rows = []
for i in range(340):
    if i % 4 == 3: continue
    im = plate(r.random()); d = ImageDraw.Draw(im)
    for _ in range(3): x, y, z = r.randint(60, 150), r.randint(60, 150), r.randint(24, 80); [d.ellipse, d.rectangle][r.randint(0, 1)]((x, y, x + z, y + z), fill=(255, 255, 255, 235))
    im.save(f'{O}/res/drawable-nodpi/p{i}.png'); rows.append(f'<item component="ComponentInfo{{many.apps/many.apps.A{i}}}" drawable="p{i}"/>')
plate(.6).save(f'{O}/res/drawable-nodpi/back.png'); plate(.6).save(f'{O}/res/drawable-nodpi/icon.png')
m = Image.new('RGBA', (n, n), 'black'); q = Image.new('L', (n, n), 255); ImageDraw.Draw(q).ellipse((8, 8, n - 8, n - 8), fill=0); m.putalpha(q); m.save(f'{O}/res/drawable-nodpi/mask.png')
open(O + '/res/xml/appfilter.xml', 'w').write('<resources><iconback img1="back"/><iconmask img1="mask"/><scale factor="0.7"/>' + ''.join(rows) + '</resources>')
open(O + '/res/xml/drawable.xml', 'w').write('<resources><category title="All"/>' + ''.join(f'<item drawable="p{i}"/>' for i in range(340) if i % 4 != 3) + '</resources>')
acts = ''.join(f'<intent-filter><action android:name="{a}"/><category android:name="android.intent.category.DEFAULT"/></intent-filter>' for a in ('com.novalauncher.THEME', 'org.adw.launcher.THEMES', 'com.gau.go.launcherex.theme'))
open(O + '/AndroidManifest.xml', 'w').write(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="loaded.pack" android:versionCode="1"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/><application android:hasCode="false" android:label="Loaded pack" android:icon="@drawable/icon"><activity android:name="android.app.Activity" android:exported="true">{acts}</activity></application></manifest>')
for c in (f'{T}/aapt2 compile --dir {O}/res -o {O}/r.zip', f'{T}/aapt2 link -I {J} --manifest {O}/AndroidManifest.xml {O}/r.zip -o {O}/u.apk', f'{T}/zipalign -f 4 {O}/u.apk {O}/a.apk', f'{T}/apksigner sign --ks k.jks --ks-pass pass:walking --out packs/pack.apk {O}/a.apk'): subprocess.run(c.split(), check=True)
