"""Walk through the bill designer on an emulator."""
import re, time, io
exec(open('e2e/run.py').read().split("adb('wait-for-device')")[0])
from PIL import Image, ImageChops

ROWS = {}
KINDS = ['doc_kind_advance', 'doc_kind_due_payment', 'doc_kind_money_in', 'doc_kind_quotation', 'doc_kind_bill']
LAYOUTS = ['layout_classic', 'layout_compact', 'layout_due', 'layout_qr', 'layout_modern', 'layout_columns', 'layout_elegant']
SAMPLES = ['preview_paid', 'preview_due', 'preview_notes', 'preview_bangla', 'preview_refund', 'preview_void', 'preview_long']

def lit(s): return '^' + re.escape(s) + '$'

def screen():
    return Image.open(io.BytesIO(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)).convert('RGB')

def back():
    adb('shell', 'input', 'keyevent', '4'); time.sleep(1.2)

def hide_keyboard():
    if 'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        back()

def hfind(pattern, y):
    """Finds a chip in a sideways-scrolling row at height y."""
    for i in range(16):
        m = [n for n in matches(pattern) if abs(centre(n)[1] - y) < 70]
        if m:
            return m[0]
        a, b = (850, 300) if i < 7 else (300, 850)
        adb('shell', 'input', 'swipe', str(a), str(y), str(b), str(y), '350'); time.sleep(0.8)
    raise AssertionError('not in row: ' + pattern)

def row(name, key):
    tap_node(hfind(rx(key), ROWS[name]))

def open_designer():
    restart()
    tap('nav_settings', scroll=False)
    for _ in range(25):
        if matches(rx('open_bill_designer')): break
        swipe(True)
    tap('open_bill_designer', scroll=False)
    time.sleep(2)
    ROWS['kind'] = centre(find(rx('doc_kind_bill'), scroll=False))[1]
    ROWS['tools'] = centre(find(rx('undo'), scroll=False))[1]
    ROWS['bills'] = centre(find(rx('edit'), scroll=False))[1]

def chip_y():
    return centre(find(rx('add_block'), scroll=False))[1] + 131

def bar(pattern):
    tap_node(hfind(pattern, chip_y()))

def paper():
    """The preview area only, for comparing before and after."""
    bottom = centre(find(rx('add_block'), scroll=False))[1] - 90
    return screen().crop((0, ROWS['bills'] + 70, 1080, bottom))

def same(a, b):
    return a.size == b.size and ImageChops.difference(a, b).getbbox() is None

def handles():
    """Screen places of the red delete handle and the resize dot, or None."""
    top, bottom = ROWS['bills'] + 60, centre(find(rx('add_block'), scroll=False))[1] - 80
    img = screen(); px = img.load()
    red = [(x, y) for x in range(0, 1080, 2) for y in range(top, bottom, 2)
           if abs(px[x, y][0] - 179) < 25 and abs(px[x, y][1] - 38) < 25 and abs(px[x, y][2] - 30) < 25]
    if len(red) < 40:
        return None
    cx = sum(p[0] for p in red) // len(red); cy = sum(p[1] for p in red) // len(red)
    blue = [y for y in range(cy + 24, bottom) for x in range(cx - 8, cx + 9, 4)
            if px[x, y][2] > 140 and px[x, y][0] < 110]
    corner = (cx, sum(blue) // len(blue)) if blue else None
    return (cx, cy), corner

def drag(a, b):
    adb('shell', 'input', 'swipe', str(a[0]), str(a[1]), str(b[0]), str(b[1]), '900'); time.sleep(1.5)

def add(key):
    tap('add_block', scroll=False)
    tap(rx(key))
    time.sleep(1)

def close_sheet(marker):
    """A scrolled-up sheet takes one Back to shrink and another to close."""
    for _ in range(3):
        if not matches(marker):
            return
        back()

def blocks_has(text):
    row('tools', 'blocks_list')
    found = False
    for _ in range(8):
        if matches(lit(text)):
            found = True
            break
        swipe(True)
    close_sheet(rx('move_up'))
    return found

def undo_all(n=15):
    u = hfind(rx('undo'), ROWS['tools'])
    for _ in range(n): tap_node(u)

def same_but_clock(a, b):
    """Equal apart from at most one line of text: the sample bill prints the time now."""
    box = ImageChops.difference(a, b).getbbox()
    print('difference', box, flush=True)
    return box is None or box[3] - box[1] <= 45

def top():
    """Scrolls the preview back to the start of the bill (nothing may be selected)."""
    for _ in range(6):
        adb('shell', 'input', 'swipe', '540', '1100', '540', '1850', '200')
        time.sleep(0.5)
    time.sleep(1)

def clear_of_nav(pattern):
    """A list item fully above Android's navigation buttons, scrolled there the way a person would."""
    n = find(pattern)
    for _ in range(4):
        if centre(n)[1] < 2150:
            return n
        swipe(True)
        n = find(pattern)
    raise AssertionError(f'{pattern} stays behind the navigation buttons')

# ---- steps ----
def setup():
    restart()
    add_product()
    sell()
    find(rx('receipt'), scroll=False)
    shot('00-bill-before')

def papers():
    open_designer()
    for k in KINDS:
        row('kind', k); time.sleep(1)
        shot('paper-' + k)

def layouts():
    open_designer()
    start = paper()
    seen = []
    for k in LAYOUTS:
        row('tools', 'ready_layouts')
        tap_node(clear_of_nav(rx(k))); time.sleep(1.5)
        img = paper()
        seen.append(img)
        shot('layout-' + k.split('_')[1])
    assert sum(not same(a, b) for a, b in zip(seen, seen[1:])) == len(seen) - 1, 'two layouts look the same'
    undo_all()
    top()
    assert same(start, paper()), 'undo did not get back to the start'

def samples():
    open_designer()
    for k in SAMPLES:
        row('bills', k); time.sleep(1.5)
        find(rx('preview_hint'), scroll=False)
        shot('sample-' + k.split('_')[1])
    row('bills', 'edit')
    find(rx('add_block'), scroll=False)

def every_block():
    open_designer()
    start = paper()
    for k in ['block_custom_text', 'logo', 'block_customer', 'block_payment', 'block_counts',
              'block_qr', 'block_barcode', 'block_divider', 'block_spacer']:
        add(k)
        if not matches(rx('add_block')):  # the photo picker for a logo
            back()
        assert handles(), 'nothing selected after adding ' + k
        shot('add-' + k)
    undo_all()
    top()
    shot('after-undo-all'); assert same_but_clock(start, paper()), 'undo did not remove every added block'
    tap_node(hfind(rx('redo'), ROWS['tools']))
    time.sleep(1)
    top()
    assert not same(start, paper()), 'redo did nothing'

def edit_and_gestures():
    open_designer()
    add('block_custom_text')
    bar(rx('edit_text'))
    tap_node([n for n in nodes() if n.get('class') == 'android.widget.EditText'][0])
    adb('shell', 'input', 'keyevent', '123')
    adb('shell', 'input', 'keyevent', *(['67'] * 30))
    adb('shell', 'input', 'text', 'HELLOTEST')
    time.sleep(1); hide_keyboard()
    tap('ok', scroll=False)
    shot('edit-1-text')
    for pat, label in [(r'^Align: ', 'align'), (r'^Font: ', 'font'), (rx('inverted'), 'inverted'), (r'^Shape: ', 'shape')]:
        before = paper(); bar(pat); time.sleep(1)
        assert not same(before, paper()), label + ' changed nothing on screen'
    shot('edit-2-styled')
    bar(rx('style_more')); shot('edit-3-style-sheet'); back()

    h = handles(); assert h and h[1], 'no handles'
    mid = (540, (h[0][1] + h[1][1]) // 2)
    drag(mid, (540, mid[1] - 250))
    moved = handles(); assert moved and moved[0][1] < h[0][1] - 100, f'drag did not move it: {h} {moved}'
    shot('edit-4-dragged')
    drag(moved[1], (moved[1][0] - 300, moved[1][1]))
    sized = handles(); assert sized and sized[0][0] < moved[0][0] - 150, f'resize failed: {moved} {sized}'
    shot('edit-5-resized')
    bar(rx('position'))
    before = paper(); tap(rx('move_right'), scroll=False)
    assert not same(before, paper()), 'Position arrow did nothing'
    bar(rx('position'))
    bar(rx('lock_block'))
    assert handles() is None, 'locked block still has handles'
    bar(rx('lock_block'))
    h = handles(); assert h, 'unlock did not bring handles back'
    tap_node({'bounds': f'[{h[0][0]},{h[0][1]}][{h[0][0]},{h[0][1]}]'})
    assert handles() is None, 'the X did not delete'
    tap_node(hfind(rx('undo'), ROWS['tools']))
    assert blocks_has('HELLOTEST'), 'undo did not bring the block back'
    tap('save', scroll=False)

def saved_and_on_the_bill():
    open_designer()
    assert blocks_has('HELLOTEST'), 'saved block gone after restart'
    restart()
    tap('sales_history', scroll=False)
    tap(r'^INV-', scroll=False)
    time.sleep(2); shot('bill-after-save')
    swipe(True); shot('bill-after-save-lower')

def share_bill():
    restart()
    tap('sales_history', scroll=False)
    tap(r'^INV-', scroll=False)
    for name, key in [('pdf', 'fixed_pdf'), ('text', 'text_option')]:
        tap('share', scroll=False)
        tap(key, scroll=False)
        time.sleep(5); shot('share-' + name)
        focus = adb('shell', 'dumpsys', 'window')
        assert re.search(r'mCurrentFocus=.*(Chooser|Resolver|intentresolver)', focus), name + ': no share sheet opened'
        back()

def my_designs():
    open_designer()
    row('tools', 'my_designs')
    type_in('design_name', 'T1')
    tap('save_design', scroll=False)
    find('^T1$'); close_sheet(lit('T1'))
    tap('reset_to_default', scroll=False)
    tap('reset', scroll=False)
    assert not blocks_has('HELLOTEST'), 'reset kept the added block'
    shot('designs-1-after-reset')
    row('tools', 'my_designs')
    tap('use_design')
    time.sleep(1.5)
    assert blocks_has('HELLOTEST'), 'saved design did not come back'
    tap('back', scroll=False)
    find(rx('discard_changes_q'), scroll=False)
    shot('designs-2-unsaved-warning')
    tap('keep_editing', scroll=False)
    row('kind', 'doc_kind_quotation')
    find(rx('discard_changes_q'), scroll=False)
    tap('keep_editing', scroll=False)
    tap('save', scroll=False)
    row('tools', 'my_designs')
    tap('delete'); tap('delete', scroll=False, last=True)
    assert not matches('^T1$'), 'design not deleted'

def paper_width():
    open_designer()
    tap_node(hfind(rx_paper('80'), ROWS['tools'])); time.sleep(1.5)
    shot('paper-80mm')
    tap('save', scroll=False)
    open_designer()
    hfind(rx_paper('80'), ROWS['tools'])
    shot('paper-80mm-after-restart')
    tap_node(hfind(rx_paper('58'), ROWS['tools'])); time.sleep(1)
    tap('save', scroll=False)

def rx_paper(mm):
    return lit(STR['paper_mm_n'].replace('%1$s', mm))

def rotate():
    open_designer()
    add('block_divider')
    try:
        adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
        adb('shell', 'settings', 'put', 'system', 'user_rotation', '1'); time.sleep(3)
        shot('rotated')
        find(rx('add_block'), scroll=False)
    finally:
        adb('shell', 'settings', 'put', 'system', 'user_rotation', '0'); time.sleep(3)
    find(rx('add_block'), scroll=False)
    tap('back', scroll=False)
    find(rx('discard_changes_q'), scroll=False)  # the unsaved block survived the turn
    tap('discard', scroll=False)

def export_import():
    open_designer()
    row('tools', 'my_designs')
    tap('export_design')
    time.sleep(3)
    tap('(?i)^save$', scroll=False); time.sleep(3)
    files = adb('shell', 'ls', '/sdcard/Download')
    assert 'OpenPOS-bill-design' in files, 'no file written: ' + files
    add('block_divider')
    before = paper()
    row('tools', 'my_designs')
    tap('import_design')
    time.sleep(3); shot('import-picker')
    tap(r'^OpenPOS-bill-design.*', scroll=False); time.sleep(3)
    find(rx('add_block'), scroll=False)
    shot('imported')
    assert not same(before, paper()), 'import did not replace the design on screen'

adb('wait-for-device')
print(adb('install', 'new.apk'))
PKG = 'com.openpos.app'
launch()
step('Set up: a product and a sale', setup)
step('Every kind of block can be added; undo and redo', every_block)
step('Edit text, styles, drag, resize, position, lock, delete, save', edit_and_gestures)
step('Saved design survives a restart and shows on the bill', saved_and_on_the_bill)
step('My designs, reset, unsaved-changes warnings', my_designs)
crashes = adb('logcat', '-d', '-b', 'crash')
open(f'{OUT}/crash-log.txt', 'w').write(crashes or 'no crashes\n')
report.append('FAIL  app crashed, see crash-log.txt' if PKG in crashes else 'PASS  no crashes logged')
open(f'{OUT}/report.txt', 'w').write('\n'.join(report) + '\n')
print('\n'.join(report))
