from common import *
PAGES = {'all': ['home', 'home_grid', 'home_edges', 'home_widgets', 'home_cell', 'home_names', 'home_bar', 'home_scroll', 'home_indicator', 'home_feed', 'dock', 'dock_cell', 'dock_names', 'dock_corners', 'dock_space',
    'drawer', 'drawer_order', 'drawer_missing', 'drawer_tabs', 'drawer_rows', 'drawer_grid', 'drawer_cell', 'drawer_names', 'drawer_colours', 'drawer_search', 'drawer_scroll', 'drawer_open',
    'folders', 'folders_icon', 'folders_grid', 'folders_window', 'folders_name', 'folders_cell', 'folders_names', 'folders_animation', 'icons', 'icons_uncovered', 'icons_older', 'icons_move', 'packs', 'fill',
    'themes', 'themes_night', 'bars', 'gestures', 'search', 'menu', 'badges', 'cards', 'weather', 'wallpaper', 'permissions', 'backup', 'report', 'about', 'versions']}
AGAIN = set(json.load(open('walked.json'))) if sys.argv[1].startswith('again') else None # these have been seen to work
PART = sys.argv[1]; name, _, share = PART.partition(' '); K, M = map(int, share.split('/')) if share else (1, 1)
pack = {'icon_pack': 'me.iacn.mbestyle'}
# What has to be on for a setting to show, by the start of its key.
NEEDS = [('dock_landscape', {'orientation': 'SENSOR'}), ('icon_tile_color_', {'icon_style': 'GLYPH', 'icon_many_tiles': True}), ('icon_tile_color', {'icon_style': 'GLYPH', 'icon_many_tiles': False}), ('icon_many', {'icon_style': 'GLYPH'}), ('drawer_card_each', {'drawer_cards': True}), ('badge_text', {'badge_style': 'COUNT'}), ('badge_outline', {'badge_style': 'COUNT'}), ('drawer_cols_landscape', {'orientation': 'SENSOR'}), ('drawer_rows_landscape', {'orientation': 'SENSOR', 'drawer_style': 'HORIZONTAL'}), ('dock_label', {'dock_label': True}), ('dock_close', {'dock_overlay': True}), ('landscape_', {'landscape_grid': True, 'landscape_rows': 4, 'landscape_cols': 7, 'orientation': 'SENSOR'}), ('icon_tile', {'icon_style': 'GLYPH'}), ('icon_glyph', {'icon_style': 'GLYPH'}), ('search_corner', {'search_window': True}), ('badge_corner', {'badge_style': 'COUNT', 'badge_corner_radius': 100}), ('dock_corner', {'dock_background': 0xFF336699 - 2**32}), ('dock_rounded', {'dock_background': 0xFF336699 - 2**32, 'dock_corner_radius': 40}), ('dock_shadow', {'dock_background': 0xFF336699 - 2**32}), ('dock_behind', {'dock_background': 0xFF336699 - 2**32}), ('dock_padding', {'dock_background': 0xFF336699 - 2**32}),
    ('drawer_rows_landscape', {'drawer_style': 'HORIZONTAL'}), ('drawer_rows', {'drawer_style': 'HORIZONTAL'}), ('drawer_scroll_effect', {'drawer_style': 'HORIZONTAL'}), ('drawer_card_color', {'drawer_cards': True}), ('drawer_shortcuts', {'drawer_frequent_row': True}),
    ('folder_icon_match', {'folder_background': 0xFFCC3333 - 2**32}), ('folder_corner', {'folder_background': 0xFFCC3333 - 2**32}),
    ('search_bar_outline', {'search_bar_color': 0xFFFFFFFF - 2**32}), ('icon_frames', pack), ('icon_mask', pack), ('icon_fill', {**pack, 'icon_frames': 'CONTINUE'}), ('icon_shape_missing', {}),
    ('night_mode', {}), ('night_', {'night_mode': 'ALWAYS'}), ('search_background_night', {'night_mode': 'ALWAYS'}), ('badge_style', {}), ('badge_color', {'badge_style': 'COUNT', 'badge_auto_color': False}), ('badge_', {'badge_style': 'COUNT'}), ('icon_reshape', {'icon_shape': 'CIRCLE'}), ('icon_prefer', {'icon_reshape_legacy': False}), ('icon_style_own', {'icon_style': 'GLYPH'}), ('card_', {'card_places': ['DRAWER', 'SEARCH']})]
# Settings that only appear once another has a certain value.
VARIANTS = {'icons': [{**pack}, {'icon_shape': 'CUSTOM'}, {'icon_shape': 'SQUIRCLE'}, {'icon_shape': 'ROUNDED'}, {'icon_style': 'GLYPH'}, {'icon_style': 'GLYPH', 'icon_many_tiles': True}], 'icons_uncovered': [{**pack}, {**pack, 'icon_frames': 'CONTINUE'}], 'fill': [{**pack, 'icon_frames': 'CONTINUE', 'icon_fill_paper': 'COLOR'}],
    'folders_icon': [{'folder_icon_shape': 'SQUIRCLE'}], 'home_grid': [{'landscape_grid': True, 'landscape_rows': 4, 'landscape_cols': 7}], 'dock': [{'dock_overlay': True}], 'dock_cell': [{'dock_label': True}], 'drawer_grid': [{'drawer_style': 'HORIZONTAL'}],
    'drawer_colours': [{'drawer_cards': True}], 'search': [{'search_provider': 'CUSTOM'}, {'search_window': True}], 'badges': [{'badge_style': 'COUNT'}, {'badge_style': 'COUNT', 'badge_auto_color': False}, {'badge_style': 'DYNAMIC'}, {'badge_style': 'COUNT', 'card_places': ['DRAWER', 'SEARCH']}], 'themes': [{'night_mode': 'TIME'}, {'night_mode': 'ALWAYS'}, {'night_mode': 'ALWAYS', 'night_pure_black': True}]}
SCENES = [('dock_landscape', 'sidehome'), ('own_icon', 'drawer'), ('weather_', 'home'), ('page_indicator_color', 'home'), ('landscape_', 'sidehome'), ('orientation', 'sidehome home'), ('settings_colors', 'settings'), ('popup_items_drawer', 'drawerpopup'), ('desktop_edge', 'home'), ('drag_', 'home'), ('dock_infinite', 'home'), ('desktop_scroll_effect', 'swipe'), ('desktop_pages', 'page2'), ('page_indicator', 'home swipe'), ('drawer_scroll_effect', 'drawerswipe'), ('drawer_label_', 'drawer'), ('drawer_icon_', 'drawer'), ('drawer_', 'drawer'), ('folder_', 'home folder'), ('popup_', 'popup'), ('search_bar', 'home'), ('search_background', 'search searched'), ('search_', 'search searched'), ('night_', 'home drawer folder searched popup'), ('dock_', 'home'), ('desktop_', 'home'), ('badge_', 'home drawer'), ('card_', 'drawer'), ('icon_', 'home drawer folder'), ('surface_glass', 'home drawer folder popup searched'), ('colors_from', 'home drawer folder popup'), ('widget_', 'home page2')]
def scenes(k):
    if k.endswith('_landscape'): return ['landscape']
    return next((s.split() for p, s in SCENES if k.startswith(p)), ['home'])
def first(c): return min(c, key=lambda k: (not needs(k), k))
def needs(k): return next((v for p, v in NEEDS if k.startswith(p)), {})
found = []; seen = set(); bases = {}
def write(): json.dump(found, open('out/found.json', 'w'), indent=1)

def rows(r):
    """The settings on this screen, each with its kind."""
    out = []; L = next((n for n in mine(r) if rid(n) == 'recycler_view'), None)
    if L is None: return out
    count = {}
    for n in L:
        t = next((x.get('text') for x in n.iter('node') if rid(x) == 'title'), ''); s = next((x.get('text') for x in n.iter('node') if rid(x) == 'summary'), ''); b = box(n)
        bar = next((x for x in n.iter('node') if rid(x) == 'seekbar'), None); sw = next((x for x in n.iter('node') if x.get('checkable') == 'true'), None)
        radio = [x for x in n.iter('node') if x.get('class', '').endswith('RadioButton')]
        if len(radio) > 1:
            t = next((x.get('text') for x in n.iter('node') if x.get('class', '').endswith('TextView') and x.get('text')), '') or 'choice'; count[t] = count.get(t, 0) + 1
            out.append(dict(title=t, summary='', kind='chips', b=b, nth=count[t], whole=b[3] < H * .93, node=n, on=None, value=next((label(x) for x in radio if x.get('checked') == 'true'), None))); continue
        if not t: # a row that Mira draws itself: a pack, a way to frame icons, a shelf of themes
            t = next((label(x) for x in n.iter('node') if label(x)), ''); go = any(x.get('clickable') == 'true' for x in n.iter('node'))
            if t and go: count[t] = count.get(t, 0) + 1; out.append(dict(title=t, summary='', kind='own', b=b, nth=count[t], whole=b[3] < H * .93, node=n, on=None, value=None))
            continue
        click = any(x.get('clickable') == 'true' for x in n.iter('node')); kind = 'slider' if bar is not None else 'switch' if sw is not None else 'row' if click else 'heading'
        count[t] = count.get(t, 0) + 1
        out.append(dict(title=t, summary=s, kind=kind, b=b, nth=count[t], whole=b[3] < H * .93, node=n, on=sw.get('checked') == 'true' if sw is not None else None, value=next((x.get('text') for x in n.iter('node') if rid(x) == 'seekbar_value'), None)))
    return out
def listing(p, tag=''):
    """Every setting of a page, with where to scroll to for it."""
    got = []; at = 0; head = ''; last = None
    for i in range(40):
        page(p, at); r = tree(); L = rows(r); pic = shot()
        if last is not None and differ(pic, last) < .001: break
        last = pic; save(pic, f'page {p}{tag} {i:02d}')
        # The list puts row number [at] first; headings are rows too.
        new = 0
        for x in L:
            if x['kind'] == 'heading': head = x['title']; continue
            key = (head, x['title'])
            if not x['whole'] or key in [(g['head'], g['title']) for g in got]: continue
            new += 1; got.append(dict(head=head, title=x['title'], summary=x['summary'], kind=x['kind'], at=at, nth=x['nth'], b=x['b']))
        at += max(1, min(4, len([x for x in L if x['whole']]) - 1))
    say(p, tag, len(got), 'settings'); return got
def reach(p, g):
    page(p, g['at'])
    for x in rows(tree()):
        if x['title'] == g['title'] and x['nth'] == g['nth'] and x['whole']: return x
    say('  LOST', p, g['title']); return None
def base(more, s):
    k = json.dumps([more, s], sort_keys=True)
    if k not in bases: reset(more); SEE[s](); bases[k] = SEE[s]()
    return bases[k]

def pickable(n): return any(n.get('class', '').endswith(k) for k in ('CheckedTextView', 'RadioButton', 'CheckBox'))
def called(n, r):
    """What stands next to a box to tick that has no name of its own."""
    y = mid(box(n))[1]; return label(n) or next((label(x) for x in mine(r) if x.get('class', '').endswith('TextView') and label(x) and box(x)[1] <= y <= box(x)[3]), '')
def options(p, g, more):
    """What can be chosen: tap it once and look."""
    x = reach(p, g)
    if x is None: return []
    if x['kind'] == 'chips': return [('chips', label(n)) for n in x['node'].iter('node') if n.get('class', '').endswith('RadioButton') and n.get('checked') != 'true']
    if x['kind'] == 'own': return [('own', None)] if p in ('packs', 'icons_uncovered') else []
    if x['kind'] == 'switch': return [('switch', None)]
    if x['kind'] == 'slider':
        v = next((n for n in x['node'].iter('node') if rid(n) == 'seekbar_value'), None); tap(v); time.sleep(.9); r = tree()
        m = next((re.search(r'(-?\d+)\D+(\d+)\W*$', label(n)) for n in mine(r) if rid(n) == 'alertTitle'), None); save(shot(), f'dialog {p} {g["head"]} {g["title"]}')
        return [('slider', m[1]), ('slider', m[2]), ('step', None)] if m else [('step', None)]
    before = prefs(); f = focus(); tap_row(x); time.sleep(1.1); r = tree(); g['opens'] = save(shot(), f'dialog {p} {g["head"]} {g["title"]}'); now = focus()
    if 'SettingsActivity' not in now or N not in now: g['leads'] = now; d.press('back'); return []
    if not any(rid(n) in ('alertTitle', 'button1', 'button2') for n in mine(r)):
        t = next((label(n) for n in mine(r) if n.get('class', '').endswith('TextView') and box(n)[1] < H * .12), ''); g['leads'] = 'page ' + t if prefs() == before else 'changed at once'
        if differ(shot(), base_page.get('p', shot())) == 0: g['leads'] = 'NOTHING'
        return []
    L = [n for n in mine(r) if pickable(n)]
    if L:
        names = []; multi = False
        for _ in range(6):
            r = tree(); new = [called(n, r) for n in mine(r) if pickable(n) and called(n, r) not in names]; bare = any(pickable(n) and not label(n) for n in mine(r)); names += new
            if not new or bare: break
            d.swipe(W // 2, int(H * .65), W // 2, int(H * .42), .3); time.sleep(.5)
        multi = any(rid(n) == 'button1' for n in mine(r)); g['choices'] = names; return [('many' if multi else 'one', n) for n in (names[:3] if bare else names)]
    if any(n.get('class', '').endswith('EditText') and label(n).startswith('#') for n in mine(r)): return [('color', '#FFD02090'), ('color', '#8020C040')]
    g['leads'] = 'dialog: ' + ' / '.join(texts(r))[:200]; return []
def tap_row(x): b = x['b']; d.click(b[0] + (b[2] - b[0]) // 3, (b[1] + b[3]) // 2)
base_page = {}

def choose(p, g, kind, what):
    x = reach(p, g)
    if x is None: return False
    if kind in ('switch', 'own'): tap_row(x); return True
    if kind == 'chips': tap(next(n for n in x['node'].iter('node') if n.get('class', '').endswith('RadioButton') and label(n) == what)); return True
    if kind == 'step': n = next((n for n in x['node'].iter('node') if n.get('content-desc', '').lower().startswith(('more', 'increase', 'larger'))), None); n = n if n is not None else [n for n in x['node'].iter('node') if n.get('class', '').endswith('ImageView')][-1]; tap(n); return True
    if kind == 'slider':
        tap(next(n for n in x['node'].iter('node') if rid(n) == 'seekbar_value')); time.sleep(.7); fill(what); tap(find('ok')); return True
    tap_row(x); time.sleep(.8)
    if kind == 'color':
        fill(what); last = None
        for _ in range(12): # the keyboard may push the dialog up, and what was there is then a key
            time.sleep(.5); n = next((n for n in mine(tree()) if rid(n) == 'button1'), None); at = n is not None and box(n)
            if at and at == last: break
            last = at
        tap(n); return True
    for i in range(8):
        r = tree(); n = next((n for n in mine(r) if pickable(n) and called(n, r) == what), None)
        if n is not None:
            if kind == 'one' and n.get('checked') == 'true': return None
            tap(n); time.sleep(.3)
            if kind == 'many': tap(next(n for n in mine(tree()) if rid(n) == 'button1'))
            return True
        d.swipe(W // 2, int(H * .65), W // 2, int(H * .5), .3); time.sleep(.5)
    return False

def attempt(p, g, kind, what, more):
    reset(more); page(p, g['at']); time.sleep(.6); old = prefs(); done = choose(p, g, kind, what)
    if done is None: return None # already chosen
    e = dict(page=p, head=g['head'], title=g['title'], kind=kind, option=what, more=more); found.append(e)
    if not done: e['problem'] = 'could not be chosen'; save(shot(), f'lost {p} {g["title"]} {what}'); return e
    time.sleep(.9); r = tree(); dlg = [n for n in mine(r) if rid(n) in ('alertTitle', 'message')]
    if dlg: e['asks'] = ' / '.join(label(n) for n in dlg)[:300]; e['asks_pic'] = save(shot(), f'asks {p} {g["title"]} {what}'); d.press('back')
    elif N not in focus(): e['asks'] = focus(); e['asks_pic'] = save(shot(), f'asks {p} {g["title"]} {what}'); d.press('back')
    else:
        x = next((x for x in rows(r) if x['title'] == g['title']), None); e['shows'] = x and (x['summary'] or x['value'] or x['on'])
    new = prefs(); e['changed'] = {k: [old.get(k), new.get(k)] for k in {*old, *new} if old.get(k) != new.get(k)}
    if not e['changed']: e['problem'] = 'nothing was stored'; e['pic'] = save(shot(), f'unstored {p} {g["title"]} {what}'); return e
    return e
def judge(e, g, more):
    """Looks at the places the setting is about: at once, then after a restart."""
    key = first(e['changed']); e['key'] = key; e['scenes'] = {}; S = scenes(key)
    live = {s: SEE[s]() for s in S}; stop()
    for s in S:
        SEE[s]() if s in ('drawer', 'search') else None; after = SEE[s](); b = None; b = base_cached(more, s)
        x = dict(effect=round(differ(b, after), 4), live=round(differ(live[s], after), 4)); e['scenes'][s] = x; t = f'{e["page"]} {e["title"]} {e["option"] or ""} {s} {len(found)}'
        x['pic'] = save(after, t); x['before'] = f'base_{abs(hash(json.dumps([more, s], sort_keys=True))) % 10**8}.jpg'
        if not os.path.exists('out/' + x['before']): small(b).save('out/' + x['before'], quality=72)
        if x['live'] > .003: x['live_pic'] = save(live[s], t + ' live')
    kept = prefs(); e['stuck'] = all(kept.get(k) == v[1] for k, v in e['changed'].items())
def base_cached(more, s): return bases[json.dumps([more, s], sort_keys=True)]

def one(p, g, more):
    if g['kind'] == 'row' and p in ('themes', 'packs', 'backup', 'report'): pass
    reset(more); page(p, g['at']); base_page['p'] = shot(); O = options(p, g, more); info = {k: g.get(k) for k in ('head', 'title', 'summary', 'kind', 'opens', 'leads', 'choices')}; found.append(dict(page=p, setting=info, more=more))
    say(p, '/', g['head'], '/', g['title'], g['kind'], O, g.get('leads', ''))
    mode = more
    for kind, what in O:
        if time.time() - T0 > LIMIT: say('OUT OF TIME at', p, g['title']); return
        try:
            e = attempt(p, g, kind, what, mode)
            if e is None or 'problem' in e: say('   ', what, e and e['problem']); continue
            key = first(e['changed']); want = {**needs(key), **more}
            if want != mode: # now that its key is known, once more with everything it needs
                found.pop(); mode = want
                if want.get(key) is not None and kind == 'one' and want[key] == e['changed'][key][1]: continue
                e = attempt(p, g, kind, what, mode)
                if e is None or 'problem' in e: say('   ', what, e and e['problem'], 'with', mode); continue
                key = first(e['changed'])
            missing = [s for s in scenes(key) if json.dumps([mode, s], sort_keys=True) not in bases]
            if missing: # pictures of how it was; then choose again
                for s in missing: base(mode, s)
                found.remove(e); e = attempt(p, g, kind, what, mode)
            judge(e, g, mode); say('   ', what, e['changed'], {s: (x['effect'], x['live']) for s, x in e['scenes'].items()}, '' if e['stuck'] else 'NOT KEPT')
        except Exception: say('   FAILED', what, traceback.format_exc()[-700:]); found.append(dict(page=p, title=g['title'], option=what, problem='script: ' + traceback.format_exc()[-300:]))
        c = crashes()
        if c: say('CRASH', c); found.append(dict(page=p, title=g['title'], option=what, crash=c))
        write()

begin(); turn = 0
WHOLE = {'icons_uncovered': pack, 'fill': {**pack, 'icon_frames': 'CONTINUE'}, 'dock_names': {'dock_label': True}, 'dock_corners': {'dock_background': 0xFF336699 - 2**32, 'dock_corner_radius': 40}, 'folders_names': {'folder_label': True}}
def mine_to_do(p, g): return turn % M == K - 1 if AGAIN is None else f'{p}|{g["head"]}|{g["title"]}' not in AGAIN
for i, p in enumerate(PAGES['all'] if AGAIN is not None else PAGES.get(name, [name])):
    if AGAIN is not None and i % M != K - 1: continue
    try:
        w = WHOLE.get(p, {}); reset(w); L = listing(p)
        for g in L:
            seen.add((p, g['head'], g['title'])); turn += 1
            if mine_to_do(p, g): one(p, g, w)
        for j, v in enumerate(VARIANTS.get(p, [])):
            turn += 1
            if AGAIN is None and turn % M != K - 1: continue
            reset(v)
            for g in listing(p, f' variant{j}'):
                if (p, g['head'], g['title']) not in seen:
                    seen.add((p, g['head'], g['title']))
                    if AGAIN is None or mine_to_do(p, g): one(p, g, v)
    except Exception: say('PAGE FAILED', p, traceback.format_exc()[-900:])
    write()
say('done in', int(time.time() - T0), 's')
