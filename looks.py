from common import *
# Every page and place on different screens: (name, size, density, font scale, night).
SCREENS = [('normal', None, None, 1, False), ('night', None, None, 1, True), ('small', '720x1280', 320, 1, False), ('small large text', '720x1280', 320, 1.6, False), ('large text', None, None, 2, True), ('tablet', '1600x2560', 320, 1, False)]
PAGES = [None, 'home', 'dock', 'drawer', 'folders', 'look', 'packs', 'themes', 'night', 'gestures', 'search', 'badges', 'cards', 'permissions', 'backup', 'report', 'about', 'versions']
import common
begin()
for name, size, dpi, font, night in SCREENS:
    try:
        sh(f'wm size {size or "reset"}; wm density {dpi or "reset"}; settings put system font_scale {font}; cmd uimode night {"yes" if night else "no"}'); time.sleep(2); sh('pkill -f com.android.systemui'); time.sleep(12); sh('wm dismiss-keyguard')
        w, h = map(int, size.split('x')) if size else (1080, 2400); common.W, common.H = w, h
        reset({'night_mode': 'ALWAYS' if night else 'OFF'})
        for s in ('home', 'page2', 'drawer', 'folder', 'popup', 'search', 'searched'): save(SEE[s](), f'{name} place {s}')
        home(.4); say(name, 'bars', sh('dumpsys window | grep -E "type=navigationBars|mNavigationBar|Taskbar" | head -12'), [(label(n), box(n)) for n in mine(tree()) if box(n)[1] > h * .85]); d.long_click(w // 2, int(h * .42), .8); time.sleep(1.2); save(shot(), f'{name} place editor'); d.press('back')
        for p in PAGES:
            old = None
            for i in range(9 if len(sys.argv) < 3 else 2):
                if i == 0: sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity ' + (f'--es app.miralauncher.PAGE {p}' if p else '')); time.sleep(1)
                else: d.swipe(w // 2, int(h * .85), w // 2, int(h * .2), .6); time.sleep(.8)
                x = shot()
                if old is not None and differ(old, x) < .001: break
                old = x; save(x, f'{name} page {p or "main"} {i}')
        d.set_orientation('l'); time.sleep(2); sh(f'am start -W --activity-clear-task -n {N}/.settings.SettingsActivity --es app.miralauncher.PAGE home'); time.sleep(1.5); save(shot(), f'{name} landscape page home')
        inject_ok = True; reset({'orientation': 'SENSOR'}); home(); save(shot(), f'{name} landscape home'); d.set_orientation('n'); time.sleep(1.5); d.freeze_rotation(False)
    except Exception: say('FAILED', name, traceback.format_exc()[-800:])
    c = crashes(); say(name, 'done', c and 'CRASH ' + c)
