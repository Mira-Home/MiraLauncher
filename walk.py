from common import *
import common
def touch():
    empty = (W // 2, int(H * .3))
    def first(): record('home at first')
    def empty_tap(): home(); d.click(*empty); record('home, tap an empty spot')
    def empty_hold(): home(); d.long_click(*empty, .9); record('home, hold an empty spot')
    def from_hold():
        for t in ('wallpapers?|wallpaper & style', 'settings|nova settings', 'effects?', 'edit|edit home screen'):
            home(); d.long_click(*empty, .9); time.sleep(1.2)
            if tap(t): record(f'home, hold, then {t}', wait=2.5)
    def sheet():
        """Holding an empty spot brings the widgets up from the bottom, only just in view. Pull them all the way up."""
        home(); d.long_click(*empty, .9); time.sleep(1.5); d.swipe(W // 2, int(H * .87), W // 2, int(H * .2), .3); time.sleep(1.2)
    def widget_open():
        for t in ('Nova Launcher', 'Clock', 'Calendar'):
            sheet()
            if tap(t): record(f'widgets, tap {t}', wait=2); d.swipe(W // 2, int(H * .8), W // 2, int(H * .4), .4); record(f'widgets of {t}, scrolled')
    def widget_place():
        sheet(); tap('Clock|Calendar|Nova Launcher', last=True); time.sleep(1.5)
        n = next((n for n in mine(tree()) if re.search('widget_preview|widget_image|widget_cell|preview', n.get('resource-id')) and box(n)[1] > H * .1), None)
        if n is None: say('no widget preview to drag'); return
        drag(mid(box(n)), (W // 2, int(H * .35)), shots='dragging a widget'); record('a widget was dropped', wait=2)
    def widget_hold():
        home(); d.long_click(W // 2, int(H * .35), .9); record('hold the widget')
    def gestures():
        for name, f in {'swipe down': lambda: d.swipe(W//2, int(H*.3), W//2, int(H*.7), .12), 'swipe up': lambda: d.swipe(W//2, int(H*.7), W//2, int(H*.3), .12),
                        'slow swipe up, stopped half way': None, 'swipe left': lambda: d.swipe(int(W*.9), int(H*.3), int(W*.1), int(H*.3), .1), 'swipe right': lambda: d.swipe(int(W*.1), int(H*.3), int(W*.9), int(H*.3), .1),
                        'double tap': lambda: d.double_click(*empty, .1), 'pinch in': lambda: d(packageName=N, className='android.widget.FrameLayout').pinch_in(80, 20), 'pinch out': lambda: d(packageName=N, className='android.widget.FrameLayout').pinch_out(80, 20),
                        'home button while at home': lambda: d.press('home')}.items():
            home()
            if f: f(); record('home, ' + name)
            else:
                d.touch.down(W//2, int(H*.75))
                for i in range(20): d.touch.move(W//2, int(H*.75) - i * H // 60); time.sleep(.03)
                record('home, ' + name, wait=0); d.touch.up(W//2, int(H*.4)); time.sleep(1)
    def icons():
        home(); names = [label(n) for n in mine(tree()) if 'TextView' in n.get('class') and 'L' in ''.join(k[0].upper() for k in ('long-clickable',) if n.get(k) == 'true') and label(n)]
        say('icons at home', names)
        for t in names[:2] + names[-1:]:
            home(); hold(re.escape(t)); r = record(f'home, hold {t}')
            for m in ('edit', 'widgets', 'app info'):
                if find(m, r) is not None and t == names[0]: tap(m); record(f'home, hold {t}, {m}', wait=1.5); d.press('back'); time.sleep(.6); home(); hold(re.escape(t)); time.sleep(1)
    def move_icon():
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
        if not names: return
        drag(mid(box(names[0])), (W // 2, int(H * .45)), shots='dragging an icon at home'); record('icon dropped on an empty spot')
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
        drag(mid(box(names[0])), mid(box(names[1])), shots='dragging an icon onto another'); record('icon dropped on another')
        home(); names = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n)]
        if names: drag(mid(box(names[0])), (W - 4, H // 2), pause=2.2, shots='dragging an icon to the right edge'); record('icon dropped on the next page')
    def make_folder():
        """There is none on a fresh start: drop one icon on another."""
        for _ in range(2):
            home()
            if any('folder' in (n.get('resource-id') + label(n)).lower() for n in mine(tree())): return True
            L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class') and box(n)[1] < H * .75]
            if len(L) < 2: L = [n for n in mine(tree()) if n.get('long-clickable') == 'true' and label(n) and 'TextView' in n.get('class')]
            if len(L) < 2: return False
            drag(mid(box(L[0])), mid(box(L[1])), pause=1.2); time.sleep(1)
        return False
    def folder():
        make_folder(); home(); n = next((n for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()), None)
        if n is None: say('no folder at home'); return
        p = mid(box(n)); d.click(*p); r = record('home folder, tapped')
        kids = [k for k in mine(r) if k.get('long-clickable') == 'true' and 'TextView' in k.get('class') and label(k)]
        if kids: d.long_click(*mid(box(kids[0])), .9); record('home folder, hold an app in it'); d.press('back')
        home(); d.long_click(*p, .9); r = record('home folder, held')
        if find('edit', r) is not None: tap('edit'); record('home folder, edit', wait=1.5); d.press('back')
        home(); d.swipe(p[0], p[1], p[0], p[1] - H // 6, .1); record('swipe up on a home folder')
    def in_drawer():
        drawer(); r = record('drawer'); L = [n for n in mine(r) if n.get('long-clickable') == 'true' and 'TextView' in n.get('class') and label(n)]
        d.swipe(W//2, int(H*.8), W//2, int(H*.3), .3); record('drawer, scrolled')
        d.swipe(W//2, int(H*.35), W//2, int(H*.9), .1); time.sleep(.6); d.swipe(W//2, int(H*.35), W//2, int(H*.9), .1); record('drawer, swiped down from the top')
        drawer(); d.swipe(int(W*.9), H//2, int(W*.1), H//2, .1); record('drawer, swipe left')
        for t in ('Calendar', 'Settings'):
            drawer(); hold(t); r = record(f'drawer, hold {t}')
            if t == 'Calendar' and find('edit', r) is not None: tap('edit'); record('drawer, hold Calendar, edit', wait=1.5); d.press('back')
        drawer()
        for n in mine(tree()):
            if 'ImageView' in n.get('class') and n.get('clickable') == 'true': 
                b = box(n); d.click(*mid(b)); record(f'drawer, tap picture button {label(n)} {b}'); d.press('back'); drawer()
        n = find('Calendar')
        if n is not None: drag(mid(box(n)), (W // 2, int(H * .5)), pause=1.2, shots='dragging an app out of the drawer'); record('app dropped from the drawer')
    def search():
        drawer(); tap('Search apps'); record('drawer search, empty', wait=1.5); d.send_keys('set', clear=True); record('drawer search, set', wait=1.5)
        for q in ('5 km', '12*8', 'example.com', 'zzzz'): d.send_keys(q, clear=True); record(f'drawer search, {q}', wait=1.5)
        d.send_keys('cal', clear=True); time.sleep(1.2); hold('Calendar'); record('drawer search, hold a result'); d.press('back'); d.press('back')
    def previews():
        home(); d(packageName=N, className='android.widget.FrameLayout').pinch_in(90, 40); r = record('page previews')
        for n in mine(r):
            if n.get('clickable') == 'true' and 'Image' in n.get('class'): say('  button', label(n), n.get('bounds'))
        d.long_click(W // 4, H // 3, .9); record('page previews, hold a page'); d.press('back')
    def rotate():
        home(); d.set_orientation('l'); record('home, turned sideways', wait=2); d.swipe(H//2, int(W*.7), H//2, int(W*.2), .12); record('drawer, turned sideways', wait=1.5); d.set_orientation('n'); time.sleep(1.5)
    def badge():
        home(); sh("cmd notification post -S bigtext -t 'Hello' tag 'A test'"); record('after a notification', wait=2)
    def every_menu():
        """Hold each app in the drawer, and tap each entry of its menu."""
        for t in ('Calendar', 'Chrome', 'Gmail', 'Phone', 'Nova Settings'):
            drawer(); 
            if not hold(t): continue
            time.sleep(1); r = tree(); rows = row_list(r); say('\nMENU of', t, [x[1] for x in rows]); record(f'drawer menu of {t}', wait=0)
            for x in rows[:12]:
                if re.search('uninstall|disable', x[1], re.I): continue
                drawer(); hold(t); time.sleep(.9); d.click(*mid(x[2])); record(f'drawer menu of {t}, tap {x[0]}', wait=2); d.press('back')
    def app_editor():
        for t in ('Calendar',):
            drawer(); hold(t); time.sleep(.9)
            if not tap('edit'): continue
            r = record('app editor', wait=1.5); rows = row_list(r)
            for x in rows:
                if re.fullmatch('(?i)cancel|done|ok|save', x[0]): continue
                drawer(); hold(t); time.sleep(.9); tap('edit'); time.sleep(1.4); d.click(*mid(x[2])); r = record(f'app editor, tap {x[1][:40]}', wait=2)
                for k in range(6):
                    a = texts(r); d.swipe(W//2, int(H*.75), W//2, int(H*.4), .3); time.sleep(.6); r = tree()
                    if texts(r) == a: break
                    say('   more', texts(r))
                for y in row_list(tree())[:4]: say('     could tap', y[1])
                d.press('back'); d.press('back')
    def folder_editor():
        def on():
            make_folder(); home(); n = next((n for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()), None)
            if n is None: return False
            d.long_click(*mid(box(n)), .9); time.sleep(1); return tap('edit')
        if not on(): say('no folder editor'); return
        r = record('folder editor', wait=1.5)
        for x in row_list(r):
            if on(): time.sleep(1.4); d.click(*mid(x[2])); record(f'folder editor, tap {x[1][:40]}', wait=2); d.press('back'); d.press('back')
    def first_start():
        """Each step of the first start, and each choice on it."""
        def begin(n):
            sh(f'am force-stop {N}; pm clear {N}'); time.sleep(1); d.press('home'); time.sleep(14)
            for _ in range(n):
                b = find('next|get started|continue|done|apply|go home|skip')
                if b is None: return False
                d.click(*mid(box(b))); time.sleep(2.5)
            return True
        for n in range(7):
            if not begin(n): break
            r = record(f'first start, step {n}'); rows = row_list(r)
            if N not in focus() or len(rows) > 14: break
            for x in rows:
                if re.fullmatch('(?i)next|previous|go home|get started|continue|done|apply|skip|skip setup', x[0]) or 'restore' in x[1].lower(): continue
                d.click(*mid(x[2])); record(f'first start, step {n}, tap {x[1][:40]}', wait=1.5)
                if texts(tree()) != texts(r): begin(n)
        back_to_start(); record('home after the first start')
    def ways_out():
        """What the keys do in each place."""
        for name, f in {'drawer': drawer, 'folder': lambda: (home(), [d.click(*mid(box(n))) for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()][:1]), 'menu': lambda: (home(), hold('Phone|Messages|Chrome')), 'previews': lambda: (home(), d(packageName=N, className='android.widget.FrameLayout').pinch_in(80, 20))}.items():
            for key in ('back', 'home'): f(); time.sleep(1); d.press(key); record(f'{name}, then the {key} key')
            f(); time.sleep(1); d.click(W // 2, int(H * .1)); record(f'{name}, then a tap near the top')
    def make_backup():
        """A backup of a fresh start, as a sample of the format, and what restoring it asks."""
        if go(['Backup & restore']):
            r = record('backup page')
            for x in row_list(r):
                if go(['Backup & restore', x[1]]): record(f'backup page, tap {x[1][:50]}', wait=2.5); d.press('back')
    groups = dict(start=[first, first_start], home=[empty_tap, empty_hold, from_hold, gestures, previews, ways_out], icons=[icons, folder, folder_editor, move_icon, badge],
        drawer=[in_drawer, every_menu, app_editor], search=[search], widgets=[make_backup, widget_open, widget_place, widget_hold, rotate])
    for f in groups[re.split('[- ]', PART)[1]]: step(f)


def settings(start):
    """Every page below start: tap each row, try each choice, and compare what the launcher looks like with how it was."""
    def folder_at(): return next((mid(box(n)) for n in mine(tree()) if 'folder' in (n.get('resource-id') + label(n)).lower()), None)
    def look():
        """Home, an open drawer, the menu of an icon, and an open folder."""
        out = []; home(); out.append(pic()); f = folder_at()
        drawer(); out.append(pic()); home(); hold('Phone|Messages|Chrome|Gmail'); time.sleep(.9); out.append(pic()); home()
        if f: d.click(*f); time.sleep(1); out.append(pic()); home()
        return out
    def differ(a, b):
        a = a.crop((0, 30, a.width, a.height)); b = b.crop((0, 30, b.width, b.height))
        if a.size != b.size: return 100.
        h = ImageChops.difference(a, b).convert('L').point(lambda v: 255 if v > 24 else 0).histogram(); return 100. * h[255] / (a.width * a.height)
    base = []
    def compare(name):
        now = look(); D = [round(differ(x, y), 1) for x, y in zip(base, now)]; say('    ', name, '-> changed %: home, drawer, menu, folder =', D)
        if max(D) > .3 or len(now) != len(base):
            common.num += 1; k = min(len(base), len(now)); w, h = base[0].size; sheet = Image.new('RGB', (w * 2 * k, h + 20), 'white')
            for i, (x, y) in enumerate(zip(base, now)): sheet.paste(x, (2 * i * w, 20)); sheet.paste(y, ((2 * i + 1) * w, 20))
            ImageDraw.Draw(sheet).text((5, 4), f'{name}   before | after, for home, drawer, menu, folder   {D}', fill='black'); sheet.save(f'out/{common.num:03d}_{re.sub(r"[^A-Za-z0-9]+", "_", name)[:80]}.jpg', quality=60)
            return True
        return False
    def undo(changed):
        """Trust nothing to be as it was: start afresh whenever something could be seen."""
        if changed: back_to_start()
    SKIP = re.compile(r'(?i)back|navigate up|more options|clear query|.*(reset|erase|contact support|thanks|discord|default launcher|purchase|upgrade|sign in|rate |share nova|restart).*')
    def title(T):
        for k in ('Back', 'Navigate up'):
            if k in T[:-1]: return T[T.index(k) + 1]
        return None
    done = set()
    def crawl(path):
        key = path[-1].split(' / ')[0]
        if tuple(path) in done or len(path) > 5: return
        done.add(tuple(path))
        if not go(path): return
        here = title(texts(tree())); say('\n######## PAGE', ' > '.join(p.split(' / ')[0] for p in path), '| title', here)
        rows, slides, last = [], [], None
        for k in range(16):
            r = tree()
            for x in row_list(r):
                if x[1] not in [s[1] for s in rows] and x[2][1] > 60: rows.append(x)
            for n in r.iter('node'):
                if 'SeekBar' in n.get('class', ''):
                    b = box(n); near = [label(m) for m in mine(r) if label(m) and box(m)[3] <= b[3] + 10 and box(m)[1] >= b[1] - 220 and label(m) not in ('Decrease', 'Increase')]
                    if near and tuple(near[-2:]) not in slides: slides.append(tuple(near[-2:]))
            t = texts(r)
            if t == last: break
            if k == 0 or t != last: record('page ' + ' '.join(p.split(' / ')[0] for p in path) + f' screen {k}', r, wait=.2)
            last = t; d.swipe(W//2, int(H*.75), W//2, int(H*.42), .4); time.sleep(.6)
        for x in rows: say('  row', repr(x[1]), {'true': 'ON', 'false': 'OFF', None: ''}[x[3]])
        for x in slides: say('  slider', x)
        pages = []
        for t, whole, b, ck in rows:
            if time.time() - T0 > LIMIT: say('OUT OF TIME before', path, t); continue
            if SKIP.fullmatch(whole) or t in ('Decrease', 'Increase', 'Settings', 'Style') or whole in path: continue
            try:
                if not go(path + [whole]): continue
                r = tree(); T = texts(r); f = focus()
                if any('Upgrade to Nova Launcher Prime' in x or 'Get Prime' in x for x in T) or title(T) == 'Nova Launcher Prime': say('  *', t, '=> LOCKED (Prime)'); continue
                if N not in f: say('  *', t, '=> OPENS', f); record(f'{key}, {t}', r, wait=0); d.press('back'); continue
                now = next((x for x in row_list(r) if x[0] == t), None)
                if now and now[3] is not None and ck is not None and now[3] != ck:
                    new = [x for x in T if x not in ' '.join(s[1] for s in rows)]
                    say('  *', t, '=> SWITCH, now', now[3], 'new on the page', new[:6]); undo(compare(f'{key} - {t} = {now[3]}') or not go(path + [whole])); continue
                if title(T) and title(T) != here: say('  *', t, '=> PAGE', title(T)); pages.append(path + [whole]); continue
                known = {s[1] for s in rows}; opts = [x for x in row_list(r) if x[1] not in known and x[3] is not None]
                if not [x for x in T if x not in ' '.join(known)]: say('  *', t, '=> nothing to see'); continue
                record(f'{key}, {t}', r, wait=0)
                if not opts or len(opts) > 24:
                    say('  *', t, '=> OPENS', [x[1] for x in row_list(r)][:40])
                    for _ in range(8):
                        a = texts(tree()); d.swipe(W//2, int(H*.7), W//2, int(H*.45), .3); time.sleep(.6); c = texts(tree())
                        if c == a: break
                        say('     more', [x for x in c if x not in a])
                    # Choices without a mark: tiles, colours and lists. Try each one.
                    go(path + [whole]); tiles = [x for x in row_list(tree()) if x[1] not in known and not re.fullmatch('(?i)cancel|ok|done|back', x[0])][:14]
                    for o in tiles:
                        if time.time() - T0 > LIMIT: break
                        if go(path + [whole, o[1]]):
                            q = texts(tree())
                            if N not in focus(): say('     ', o[1], '=> OPENS', focus()); d.press('back'); continue
                            for ok in ('OK', 'Done', 'Apply', 'Select'):
                                if find(ok) is not None: tap(ok); time.sleep(.6)
                            undo(compare(f'{key} - {t} = {o[1][:40]}'))
                    continue
                was = next((x[1] for x in opts if x[3] == 'true'), None); say('  *', t, '=> CHOICES', [x[1] for x in opts], 'was', was)
                for o in opts:
                    if o[1] == was or time.time() - T0 > LIMIT: continue
                    if go(path + [whole, o[1]]):
                        for ok in ('OK', 'Done'):
                            if find(ok) is not None: tap(ok); time.sleep(.5)
                        go(path); say('     page now', [x for x in texts(tree()) if x not in ' '.join(known)][:8]); undo(compare(f'{key} - {t} = {o[1]}') or was is None)
                if was: go(path + [whole, was])
            except Exception: say('FAILED', t, traceback.format_exc()[-500:])
        for s in slides:
            for side in ('least', 'most'):
                if time.time() - T0 > LIMIT: break
                try:
                    if not go(path): break
                    for _ in range(16):
                        r = tree(); m = [n for n in r.iter('node') if 'SeekBar' in n.get('class', '')]; hit = None
                        for n in m:
                            b = box(n); near = [label(x) for x in mine(r) if label(x) and box(x)[3] <= b[3] + 10 and box(x)[1] >= b[1] - 220]
                            if s[0] in near or s[-1] in near and len(m) == 1: hit = b; break
                        if hit: break
                        d.swipe(W//2, int(H*.75), W//2, int(H*.42), .3); time.sleep(.5)
                    if not hit: say('  slider lost', s); break
                    y = mid(hit)[1]; d.swipe(mid(hit)[0], y, hit[0] + 2 if side == 'least' else hit[2] - 2, y, .5); d.click(hit[0] + 4 if side == 'least' else hit[2] - 4, y); time.sleep(.6)
                    say('  *', s, side, '=>', [x for x in texts(tree()) if re.search(r'\d', x)][:14]); undo(compare(f'{key} - {s[0]} {side}') or True)
                except Exception: say('FAILED', s, traceback.format_exc()[-400:])
        for p in pages: crawl(p)
    back_to_start(); base = look(); say('settling', [round(differ(x, y), 1) for x, y in zip(base, look())])
    crawl(start)
back_to_start()
if 'onboarding' in focus(): sys.exit('Nova would not get past its first questions')
if PART.startswith('touch'): touch()
else: settings(PART.split(' > '))
say('minutes', round((time.time() - T0) / 60, 1))
