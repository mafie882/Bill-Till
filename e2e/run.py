"""Upgrade the old build to the new one on an emulator and walk through the pickup feature."""
import re, subprocess, time, os, traceback
import xml.etree.ElementTree as ET

PKG = None
OUT = 'out'
os.makedirs(OUT, exist_ok=True)
report = []
STR = {e.get('name'): ''.join(e.itertext()).replace("\\'", "'").replace('\\"', '"')
       for e in ET.parse('app/src/main/res/values/strings.xml').getroot()}
OLD_STR = STR

def rx(key):
    parts = re.split(r'%\d\$s', STR[key])
    return '^' + '.*'.join(re.escape(p) for p in parts) + '$'

def adb(*a, check=False):
    return subprocess.run(['adb', *a], capture_output=True, text=True, check=check).stdout

def nodes():
    for _ in range(6):
        adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml')
        x = adb('exec-out', 'cat', '/sdcard/u.xml')
        try:
            res = []
            for n in ET.fromstring(x).iter('node'):
                res.append(n.attrib)
            # An emulator's own "not responding" box is not the app's.
            wait = [n for n in res if n.get('resource-id') == 'android:id/aerr_wait']
            if wait:
                tap_node(wait[0]); continue
            return res
        except ET.ParseError:
            time.sleep(1)
    return []

def centre(n):
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', n['bounds']))
    return (x1 + x2) // 2, (y1 + y2) // 2

def tap_node(n):
    x, y = centre(n)
    adb('shell', 'input', 'tap', str(x), str(y))
    time.sleep(1.5)

def matches(pattern):
    return [n for n in nodes() if re.search(pattern, n.get('text', '')) or re.search(pattern, n.get('content-desc', ''))]

def swipe(down=True):
    a, b = (1700, 900) if down else (900, 1700)
    adb('shell', 'input', 'swipe', '540', str(a), '540', str(b), '400')
    time.sleep(1)

def find(pattern, scroll=True, last=False):
    for i in range(16 if scroll else 4):
        m = matches(pattern)
        if m:
            return m[-1] if last else m[0]
        if not scroll:
            time.sleep(1)
        elif i < 6:
            swipe(True)
        else:
            swipe(False)
    raise AssertionError('not on screen: ' + pattern)

def tap(key, **kw):
    tap_node(find(rx(key) if key in STR else key, **kw))

def type_in(key, value):
    tap(key)
    adb('shell', 'input', 'text', value)
    time.sleep(0.5)
    if 'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        adb('shell', 'input', 'keyevent', '4')
        time.sleep(1)

def shot(name):
    with open(f'{OUT}/{name}.png', 'wb') as f:
        f.write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)

def launch():
    adb('shell', 'monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(6)

def restart():
    adb('shell', 'am', 'force-stop', PKG)
    launch()

def step(name, fn):
    try:
        fn()
        report.append('PASS  ' + name)
    except Exception as e:
        report.append(f'FAIL  {name}: {e}')
        traceback.print_exc()
        shot('fail-' + re.sub(r'\W+', '-', name)[:40])
        with open(f'{OUT}/fail-screen-texts.txt', 'a') as f:
            f.write(name + ': ' + repr([n.get('text') or n.get('content-desc') for n in nodes() if n.get('text') or n.get('content-desc')]) + '\n')
    print(report[-1], flush=True)

def sell(collect_later=False):
    tap('^TestSheet$', scroll=False)
    tap('items_in_cart', scroll=False)
    tap('proceed_checkout')
    tap('^Card$')
    if collect_later:
        find(rx('pickup_later'))
        swipe(True)
        switch = [n for n in nodes() if n.get('checkable') == 'true']
        assert switch, 'no switch'
        tap_node(switch[-1])
        assert any(n.get('checked') == 'true' for n in nodes() if n.get('checkable') == 'true'), 'switch did not turn on'
        shot('04-checkout-collect-later')
    tap('complete_sale')
    time.sleep(3)

def add_product():
    tap('add_product', scroll=False)
    type_in('product_name', 'TestSheet')
    type_in('sell_price', '500')
    tap('save_product')
    find('^TestSheet$', scroll=False)

def old_build():
    add_product()
    sell()
    find(rx('receipt'), scroll=False)
    shot('01-old-build-sale')

def upgrade():
    out = adb('install', '-r', 'new.apk')
    assert 'Success' in out, out
    restart()
    find('^TestSheet$', scroll=False)
    assert not matches('^Quote calculator$'), 'calculator button still there'
    shot('02-new-build-sell-screen')

def open_old_bill():
    restart()
    tap('sales_history', scroll=False)
    tap(r'^INV-', scroll=False)
    find(rx('mark_left_in_shop'))

def mark_and_receive():
    tap('mark_left_in_shop')
    for _ in range(4): swipe(False)
    find(rx('goods_still_here'), scroll=False)
    shot('03-marked-left-in-shop')
    tap('confirm_received', scroll=False)
    type_in('collected_by_optional', 'Karim')
    tap('confirm_received', scroll=False, last=True)
    find(rx('goods_received_on'), scroll=False)
    find('^Karim$', scroll=False)
    shot('03b-received')

def undo():
    tap('marked_by_mistake', scroll=False)
    tap('undo_mark', scroll=False)
    find(rx('goods_still_here'), scroll=False)
    tap('marked_by_mistake', scroll=False)
    tap('undo_mark', scroll=False)
    time.sleep(1)
    assert not matches(rx('goods_still_here')), 'mark not removed'
    find(rx('mark_left_in_shop'))

def new_sale_collect_later():
    restart()
    sell(collect_later=True)
    find(rx('goods_still_here'), scroll=False)
    shot('05-new-bill-waiting')

def history_filter():
    restart()
    tap('sales_history', scroll=False)
    find(r'^Waiting for pickup \(1\)$', scroll=False)
    tap(r'^Waiting for pickup', scroll=False)
    assert len(matches(r'^INV-')) == 1, 'filter did not leave exactly one bill'
    shot('06-history-filter')

def refund_shows_status():
    tap(r'^INV-', scroll=False)
    tap('return_refund_exchange')
    find(rx('goods_still_here'), scroll=False)
    shot('07-return-screen-status')
    tap('everything')
    tap('finish_return')
    tap('finish_return', scroll=False, last=True)
    time.sleep(3)
    for _ in range(5): swipe(False)
    assert not matches(rx('goods_still_here')), 'still waiting after everything was returned'
    shot('08-after-full-return')

def weight_fields():
    restart()
    adb('shell', 'input', 'swipe', *map(str, (*centre(find('^TestSheet$', scroll=False)),) * 2), '1200')
    time.sleep(2)
    find(rx('edit_product'), scroll=False)
    type_in('thickness_mm', '1')
    type_in('^Width.*', '4')
    type_in('^Length of one sheet.*', '8')
    find(rx('calculated_weight'))
    shot('09-weight-and-size')

adb('wait-for-device')
print(adb('install', 'old.apk'))
PKG = next(l.split(':')[1].strip() for l in adb('shell', 'pm', 'list', 'packages').splitlines() if 'openpos' in l)
launch()
step('Old build: add a product and make a sale', old_build)
step('Upgrade over the old build keeps data and opens', upgrade)
step('Old bill survives the upgrade and can be opened', open_old_bill)
step('Mark an old bill as left, then confirm received with a name', mark_and_receive)
step('Undo received, then undo the left mark', undo)
step('New sale with "Customer will collect later"', new_sale_collect_later)
step('Sales history "Waiting for pickup" filter', history_filter)
step('Return screen shows the status; a full return clears it', refund_shows_status)
step('Product weight and size still works', weight_fields)
crashes = adb('logcat', '-d', '-b', 'crash')
open(f'{OUT}/crash-log.txt', 'w').write(crashes or 'no crashes\n')
report.append('FAIL  app crashed, see crash-log.txt' if PKG in crashes else 'PASS  no crashes logged')
open(f'{OUT}/report.txt', 'w').write('\n'.join(report) + '\n')
print('\n'.join(report))
