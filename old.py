"""Makes three apps with icons as they were before Android 8: a picture to its edges, one with a border, and one that is only a shape."""
import os, subprocess, glob
from PIL import Image, ImageDraw
A = os.environ['ANDROID_HOME']; T = sorted(glob.glob(A + '/build-tools/*'))[-1]; J = sorted(glob.glob(A + '/platforms/android-*/android.jar'))[-1]; n = 192
def icon(name):
    b = Image.new('RGBA', (n, n)); d = ImageDraw.Draw(b)
    if name == 'picture': d.rectangle((0, 0, n, n), fill='#f08020'); d.rectangle((0, 140, n, n), fill='#101014'); d.line((96, 90, 192, 30), fill='#2050c0', width=26); d.ellipse((50, 50, 120, 120), fill='white')
    if name == 'border': d.rectangle((0, 0, n, n), fill='#d02828'); d.rounded_rectangle((8, 8, n - 9, n - 9), 26, fill='#2050c0'); d.polygon([(96, 40), (150, 96), (96, 150), (42, 96)], fill='#ffd030')
    if name == 'shape': d.polygon([(96, 6), (186, 184), (6, 184)], fill='#20a060')
    return b
subprocess.run(['keytool', '-genkeypair', '-keystore', 'k.jks', '-storepass', 'walking', '-keypass', 'walking', '-alias', 'k', '-keyalg', 'RSA', '-validity', '99', '-dname', 'CN=walk'], check=True)
for name in ('picture', 'border', 'shape'):
    os.makedirs(f'o/{name}/res/mipmap-xxxhdpi', exist_ok=True); icon(name).save(f'o/{name}/res/mipmap-xxxhdpi/i.png')
    open(f'o/{name}/AndroidManifest.xml', 'w').write(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="walk.old.{name}"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/><application android:hasCode="false" android:label="Old {name}" android:icon="@mipmap/i"><activity android:name="android.app.Activity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>')
    for c in (f'{T}/aapt2 compile --dir o/{name}/res -o o/{name}/r.zip', f'{T}/aapt2 link -I {J} --manifest o/{name}/AndroidManifest.xml o/{name}/r.zip -o o/{name}/u.apk', f'{T}/zipalign -f 4 o/{name}/u.apk o/{name}/a.apk', f'{T}/apksigner sign --ks k.jks --ks-pass pass:walking --out packs/walk.old.{name}.apk o/{name}/a.apk'): subprocess.run(c.split(), check=True)
