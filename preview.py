from common import *
"""Does the preview on the fine-tuning page follow its settings? With each of the packs."""
begin()
for pack in ('me.iacn.mbestyle', 'com.mookie.circo', 'de.moooon.acrylicons'):
    reset({'icon_pack': pack, 'icon_frames': 'CONTINUE'}); home(3); page('fill'); time.sleep(4); old = shot(); save(old, f'preview {pack} at first'); say(pack, texts(tree()))
    top = lambda p: p.crop((0, int(H * .08), W, int(H * .36)))
    for size in ('75', '100', '80'):
        n = next((n for n in mine(tree()) if rid(n) == 'seekbar_value'), None)
        if n is None: say('no slider', texts(tree())); break
        tap(n); time.sleep(1); d.send_keys(size, clear=True); time.sleep(.3); tap(find('ok')); time.sleep(3.5); new = shot(); say(pack, 'size', size, 'stored', prefs().get('icon_fill_size'), 'preview changed by', round(differ(top(old), top(new)), 5)); save(new, f'preview {pack} {size}'); old = new
    # Dragged, as a finger does.
    b = next((box(n) for n in mine(tree()) if rid(n) == 'seekbar'), None)
    if b: d.swipe(b[0] + 60, mid(b)[1], b[2] - 60, mid(b)[1], .8); time.sleep(3.5); new = shot(); say(pack, 'dragged to', prefs().get('icon_fill_size'), 'changed by', round(differ(top(old), top(new)), 5)); old = new
    for row, words in (('An icon.s own border', 'remove.*'), ('Grain.*|.*grain', 'off|none')):
        n = find(row)
        if n is None: say('no', row); continue
        tap(n); time.sleep(1); o = find(words); tap(o) if o is not None else say('no', words, texts(tree())); time.sleep(3.5); new = shot(); say(pack, row, 'changed by', round(differ(top(old), top(new)), 5)); save(new, f'preview {pack} {row}'); old = new
    say(crashes())
