"""Reaches into Nova: its settings and its layout, as the emulator lets the test in."""
from common import *
import common
D = f'/data/data/{N}'; DB = f'{D}/databases/nova.db'; X = f'{D}/shared_prefs/nova.xml'
common.pic = lambda: (lambda p: p.resize((p.width // 2, p.height // 2)))(d.screenshot().convert('RGB'))
def home():
    """Pressing home while already there opens Nova's drawer, so it is only pressed when needed."""
    for _ in range(5):
        d.press('home'); time.sleep(1.5); r = tree()
        if N in focus() and find('search apps', r) is None and find('everything', r) is not None: return
    say('NOT AT HOME', texts(tree())[:20])
def adb_push(text, to): open('t.tmp', 'w').write(text); subprocess.run(['adb', 'push', 't.tmp', to], capture_output=True)
def swap(c): return sh(f'am force-stop {N}; {c}; kill -9 $(pidof {N}) 2>/dev/null; true')
def put(change):
    s = re.sub(r'>\s+<', '><', sh(f'cat {X}'))
    if '</map>' not in s: say('settings not readable', s[:200]); return
    for k, v in change.items():
        s = re.sub(r'<(\w+) name="%s"(?:[^>]*/>|[^>]*>.*?</\1>)' % re.escape(k), '', s)
        t = 'boolean' if isinstance(v, bool) else 'int' if isinstance(v, int) else 'string'
        s = s.replace('</map>', (f'<string name="{k}">{v}</string>' if t == 'string' else f'<{t} name="{k}" value="{str(v).lower()}" />') + '</map>')
    adb_push(s, '/data/local/tmp/n.xml')
    for _ in range(4):
        swap(f'cat /data/local/tmp/n.xml > {X}'); now = sh(f'cat {X}')
        if all(f'name="{k}"' in now for k in change): break
    d.press('home'); time.sleep(5); now = sh(f'cat {X}'); say('stored', {k: (re.search(r'name="%s"[^\n]*' % re.escape(k), now) or [''])[0] for k in change})
