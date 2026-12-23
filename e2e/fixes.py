"""Walk through the quotation, held order, cart bar and checkout fixes on an emulator."""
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


def add_product():
    tap('add_product', scroll=False)
    type_in('product_name', 'TestSheet')
    type_in('sell_price', '500')
    tap('save_product')
    find('^TestSheet$', scroll=False)

def back():
    adb('shell', 'input', 'keyevent', '4')
    time.sleep(1.5)

def gone(key):
    time.sleep(1)
    assert not matches(rx(key)), key + ' still on screen'

def open_cart():
    tap('items_in_cart', scroll=False)

def add_to_cart():
    tap('^TestSheet$', scroll=False)

def quotation_mode_can_be_left():
    tap('new_quotation', scroll=False)
    find(rx('switch_to_sale'), scroll=False)          # offered on an empty cart too
    back()
    add_to_cart()
    tap('items_in_quotation', scroll=False)
    shot('01-quotation-mode')
    tap('switch_to_sale', scroll=False)
    find(rx('proceed_checkout'), scroll=False)
    find('^TestSheet$', scroll=False)                 # the item is kept
    shot('02-back-to-sale')

def decimal_in_cart_bar():
    tap(r'^1 pcs$', scroll=False)
    find(rx('quantity'), scroll=False)
    tap_node([n for n in nodes() if n.get('class') == 'android.widget.EditText'][0])
    adb('shell', 'input', 'keyevent', '123')
    for _ in range(4): adb('shell', 'input', 'keyevent', '67')
    adb('shell', 'input', 'text', '2.5')
    tap('^Set$', scroll=False)
    back()
    find(r'^2\.5 item\(s\) in cart$', scroll=False)
    shot('03-cart-bar-decimal')

def rotate(n):
    adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
    adb('shell', 'settings', 'put', 'system', 'user_rotation', str(n))
    time.sleep(4)

def checkout_survives_turning():
    open_cart()
    tap('proceed_checkout', scroll=False)
    tap('^Bank transfer$')
    type_in('bank_name', 'TestBank')
    tap('^Due / credit$')
    def amount():
        for _ in range(4): swipe(True)
        return [n.get('text') for n in nodes() if n.get('class') == 'android.widget.EditText'][-1]
    def key(c):
        adb('shell', 'input', 'text', c)
        time.sleep(2)
    type_in('received_now_optional', '-')             # minus first, on an empty field
    time.sleep(2)
    seen = [amount()]
    tap_node([n for n in nodes() if n.get('class') == 'android.widget.EditText'][-1])
    for c in ('5', '0', '-'):                         # digits after it, then minus again
        key(c)
        seen.append([n.get('text') for n in nodes() if n.get('class') == 'android.widget.EditText'][-1])
    report.append('INFO  amount after keys - 5 0 - : ' + repr(seen))
    if 'mInputShown=true' in adb('shell', 'dumpsys', 'input_method'):
        back()
    assert seen == ['', '5', '50', '50'], 'typing one key at a time gave ' + repr(seen)
    shot('04-before-turning')
    rotate(1)
    shot('05-turned')
    rotate(0)
    find('^TestBank$')                                # bank transfer and name kept
    find('^50$')                                      # amount kept
    find(rx('due_after_sale'))                        # still Due / credit
    shot('06-after-turning')
    back()
    find(rx('proceed_checkout'), scroll=False)

def held_order_delete_asks():
    restart()
    add_to_cart()
    open_cart()
    tap('^Hold$', scroll=False)
    find(rx('hold_order_title'), scroll=False)
    tap('^Hold$', scroll=False, last=True)
    time.sleep(2)
    add_to_cart()
    open_cart()
    tap('held_orders', scroll=False)
    tap('discard', scroll=False)
    find(rx('delete_held_explain'), scroll=False)
    shot('07-delete-held-asks')
    tap('^Cancel$', scroll=False)
    find(rx('discard'), scroll=False)                 # still there
    tap('discard', scroll=False)
    tap('^Delete$', scroll=False, last=True)
    find(rx('no_held_orders'), scroll=False)

def quotation_load_and_delete_ask():
    restart()
    tap('new_quotation', scroll=False)
    back()
    add_to_cart()
    tap('items_in_quotation', scroll=False)
    tap('save_quotation', scroll=False)
    time.sleep(2)
    add_to_cart()
    tap('saved_quotations', scroll=False)
    tap('load_into_cart', scroll=False)
    find(rx('replace_cart_title'), scroll=False)
    shot('08-load-asks')
    tap('^Cancel$', scroll=False)
    tap('^Delete$', scroll=False)
    find(rx('delete_quote_explain'), scroll=False)
    shot('09-delete-quotation-asks')
    tap('^Cancel$', scroll=False)
    tap('load_into_cart', scroll=False)
    tap('^Replace$', scroll=False)
    find(rx('proceed_checkout'), scroll=False)
    back()
    back()
    tap('saved_quotations', scroll=False)
    tap('^Delete$', scroll=False)
    tap('^Delete$', scroll=False, last=True)
    find(rx('no_quotations'), scroll=False)

adb('wait-for-device')
print(adb('install', 'new.apk'))
PKG = next(l.split(':')[1].strip() for l in adb('shell', 'pm', 'list', 'packages').splitlines() if 'openpos' in l)
launch()
add_product()
step('Quotation mode can be left and keeps the items', quotation_mode_can_be_left)
step('Cart bar shows a decimal quantity', decimal_in_cart_bar)
step('Checkout keeps the choices when turned; no minus sign', checkout_survives_turning)
step('Deleting a held order asks first', held_order_delete_asks)
step('Loading and deleting a quotation ask first', quotation_load_and_delete_ask)
crashes = adb('logcat', '-d', '-b', 'crash')
open(f'{OUT}/crash-log.txt', 'w').write(crashes or 'no crashes\n')
report.append('FAIL  app crashed, see crash-log.txt' if PKG in crashes else 'PASS  no crashes logged')
open(f'{OUT}/report.txt', 'w').write('\n'.join(report) + '\n')
print('\n'.join(report))
