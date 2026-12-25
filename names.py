"""Which stored setting belongs to which name in Nova's settings file: one name at a time is changed and imported, and Nova's own files are compared."""
import json, html
from common import *
D = f'/data/data/{N}'; subprocess.run(['adb', 'root']); time.sleep(5)
part, parts = map(int, PART.split('/'))
def prefs():
    out = {}
    for m in re.finditer(r'<(boolean|int|long|float|string|set) name="([^"]+)"(?: value="([^"]*)"\s*/>|\s*/>|>(.*?)</\1>)', sh(f'cat {D}/shared_prefs/{N}_preferences.xml'), re.S):
        out[m[2]] = html.unescape(m[3] if m[3] is not None else m[4] or '')
    return out
NOISE = re.compile('last_|_count$|timestamp|millis|session|_time$|agent|user_tier')
def downloads():
    """The file picker opens at the recent files, of which it may not know ours yet."""
    if find('Files in Downloads') is None:
        tap('Show roots'); time.sleep(1); tap('Downloads', last=True); time.sleep(1.2)
def export():
    sh('rm -f /sdcard/Download/*'); go(['Backup & restore', 'Export Nova settings']); time.sleep(1.5); tap('SAVE'); time.sleep(2)
    for f in sh('ls /sdcard/Download').split('\n'):
        if f.strip().endswith('.json'): return json.loads(sh(f'cat "/sdcard/Download/{f.strip()}"'))
turn = 0
def put(values, head, loud=False):
    """Imports these, and gives back what Nova said on the way."""
    global turn; turn += 1; name = f's{turn}.json'
    sh('rm -f /sdcard/Download/*'); open(name, 'w').write(json.dumps({**head, 'values': values})); subprocess.run(['adb', 'push', name, f'/sdcard/Download/{name}'], capture_output=True)
    if not go(['Backup & restore', 'Preview portable import']): return ['cannot reach the import']
    time.sleep(1.2); downloads()
    if not tap(re.escape(name)): return ['file not seen'] + texts(tree())[:20]
    said = []
    for i in range(5):
        time.sleep(1.6); r = tree(); t = texts(r)
        if N not in focus() and 'documentsui' in focus(): return said + ['still in the picker']
        said.append(t)
        if loud: record(f'import {turn} step {i}', r, wait=0)
        b = find(r'apply.*|import( now| settings| these.*)?|replace.*|continue|confirm|restore|yes|ok|done', r, last=True)
        if b is None or 'Backup or restore' in ' '.join(t) or 'Export Nova settings' in t: break
        d.click(*mid(box(b)))
    return said
back_to_start(); go(['Backup & restore']); time.sleep(1); whole = export(); say('EXPORT', json.dumps(whole))
base = whole['values']; head = {k: v for k, v in whole.items() if k != 'values'}
if part == 0: say('ALL AS IT WAS', put(base, head, loud=True)); say('PREFS', prefs())
T = ['true']
WORDS = {
  'padding': ['none', 'small', 'medium', 'xmedium', 'large', 'xlarge', 'auto'], 'page_indicator.style': ['line', 'dots', 'circle', 'none'], 'wallpaper.scrolling': ['off', 'reverse', 'on'],
  'corner_shape': ['top', 'all', 'cut', 'round'], 'drawer.style': ['horizontal', 'list', 'vertical'], 'tabs.position': ['bottom', 'none', 'top'], 'tabs.style': ['classic', 'colored', 'plain', 'scroll', 'material'],
  'icon.preview': ['first_item_icon', 'grid_9', 'disabled', 'fan_platform', 'none', 'grid'], 'icon.shape': ['none', 'folder_platform', 'custom', 'circle'], 'window.style': ['immersive', 'window'], 'scroll_direction': ['vertical', 'horizontal'],
  'desktop_bar.placement': ['none', 'widget', 'dock_above_icons', 'dock_below_icons', 'persistent', 'above_dock', 'below_dock', 'top', 'dock'], 'drawer_bar.position': ['bottom', 'none', 'top'], 'assistant': ['none', 'google_assistant', 'assistant', 'default', 'alexa', 'off'],
  'label.font': ['normal', 'light', 'medium', 'condensed'], 'palette.source': ['custom', 'seed', 'wallpaper', 'material_you'], 'palette.seed': ['#FF00AA11'], 'icons.shape': ['custom', 'circle', 'pebble', 'default'], 'reshape_legacy': ['off', 'on', 'auto'],
  'app_animation': ['reveal', 'marshmallow', 'zoom', 'blink', 'slide', 'system'], 'orientation': ['portrait', 'landscape', 'sensor', 'nosensor', 'unspecified', 'auto'], 'dark_icons': ['on', 'off', 'auto'],
  'nightmode.mode': ['never', 'auto', 'system', 'custom', 'schedule', 'always', 'default', 'off'], 'badges.type': ['dynamic', 'dots', 'numeric', 'countless'], 'badges.size': ['large', 'medium', 'small'], 'badges.position': ['top_left', 'bottom_left'],
  'weather.units': ['fahrenheit', 'celsius'], 'ai_mode': [], 'feed_transition': ['overlay', 'page'], 'background': ['#123456', 'palette:3'] }
def tries(k, v):
    if isinstance(v, bool): return [not v]
    if isinstance(v, (int, float)): return [v + 3 if v < 250 else v - 3]
    for w, l in WORDS.items():
        if k.endswith(w): return [x for x in l if x != v] + [v]
    return ['zzz'] # what is wrong may be answered with what is right
todo = [(k, x) for k, v in base.items() if not k.startswith(('novanow.cards', 'misc.media', 'misc.games', 'lookfeel.colors.night.nova', 'lookfeel.colors.day.nova')) for x in tries(k, v)]
# What follows the same setting stays in one part, as each starts from what the one before left.
keys = list(dict.fromkeys(k for k, _ in todo)); mine_ = {k for i, k in enumerate(keys) if i % parts == part}
before = prefs(); LIMIT = 80 * 60
for i, (k, x) in enumerate([t for t in todo if t[0] in mine_]):
    if time.time() - T0 > LIMIT: say('OUT OF TIME before', k); break
    try:
        said = put({k: x}, head, loud=i < 2); time.sleep(.6); now = prefs()
        diff = {p: (before.get(p, '-'), now.get(p, '-')) for p in {*before, *now} if before.get(p) != now.get(p) and not NOISE.search(p)}
        say('NAME', k, '=', json.dumps(x), '=>', diff or 'nothing stored', '' if diff else said); before = now
    except Exception: say('FAILED', k, x, traceback.format_exc()[-400:])
say('at last', prefs()); say('EXPORT', json.dumps(export())); say('minutes', round((time.time() - T0) / 60, 1))
