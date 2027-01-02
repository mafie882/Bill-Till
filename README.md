# Bill Till

A free, open-source, offline point-of-sale app for Android — built as an
alternative to proprietary POS apps like Nexchar that lock features behind
a monthly subscription and an account login.

**No account. No login. No payment. No internet permission at all.**
Every feature in this app is unlocked from the moment you install it, and
all your data stays on your device, in a local database, forever. The app
doesn't even request the `INTERNET` permission — look at
`app/src/main/AndroidManifest.xml` and you'll see it isn't there. The only
permissions it asks for are the camera (to scan barcodes) and Bluetooth (to
reach a receipt printer you paired yourself).

## Features

### Selling

- **Sell screen** — product grid with photo, price per unit and stock;
  category filter chips; search by name / nickname / SKU / barcode (a product whose nickname is exactly what you typed comes first); scan a barcode with
  the camera (the icon at the top right) to add the item; tap a product to add it, long-press to edit it
- **Favourites** — long-press a product to open it, then tap the star at the
  top of its edit screen (beside the copy button) to make it a favourite. It
  takes effect at once, without tapping Save. Favourites are listed first on the
  Sell screen, under a *Favourites* heading, with the other products below them
  (it follows the search and category filter). Tap the star again to remove it.
  The star is not on the Sell grid, so it can't be hit by accident while
  selling. Starring needs the permission to add and edit products; a cashier
  without it still sees the Favourites section but can't change it. Editing a
  product keeps its star; a duplicate starts without one
- **Sold by weight or length** — tapping (or scanning) a product whose unit is
  kg, ft, m, litre or the like asks how much, in an empty box, and adds that.
  Pieces, boxes, packs, dozens and sheets still add one per tap. Turn it off
  with *Settings → Sell Screen → Quick pop-up to enter quantity*
- **Cart** — type the exact quantity in the box on each item (it empties when
  tapped; left empty, the quantity stays as it was), and remove an item with its
  bin button; tap an item's price to change its rate for this bill only (the
  product keeps its own price; a lowered rate counts as a discount in Reports,
  Outlets and the export, and the change is listed below the bill on screen,
  never on the customer's copies); a description per item
  that prints on the bill; an internal "sourced from another shop" note, with
  the amount owed to them, that never prints; extra charges, added on the
  checkout screen (on the cart for a quotation), such as labour, delivery or
  VAT, as a fixed amount, a %, or an amount for each unit (৳5 × 12 kg). A % or
  per-unit charge goes on all items or only the ones you tick. Tap a charge name in the
  scrolling row (Bkash/Nagad Charge, Delivery, Labour, Load, Unload, Cutting
  fee, Bending fee) or type your own, which is kept for next time (✕ takes it
  off the list); *Add additional
  information* for anything else the whole bill or quotation should say
  (warranty, delivery address, serial number, …), which is printed and shared
  with it
- **Hold orders** — park a cart with a label and customer (type a name, or
  search saved customers by name or phone number), then resume it
  later or delete it (deleting asks first). Search held orders by label, customer name or phone
  number, an item in the order, or the date, or filter by a date range
- **Checkout** — order-level discount, an editable amount due with
  *Round to 5 / Round to 10 / Exact* (the round-off is recorded), customer,
  payment by cash (with change due), card, bank transfer (with quick-pick
  bank chips), mobile payment (bKash, Nagad, …), cheque, other or your own
  methods, and *Paid in full* or *Due / credit*.
  A bill that leaves money due needs the customer's name. Invoice numbers are
  generated automatically, without leading zeros (`INV-123-482`)
- **Split payment** — switch it on at checkout to take one bill in as many
  payments as needed, say cash, bank, bKash and a cheque from different people,
  on one printed bill. *Add another payment* adds a line. Each shows on the bill
  and is counted under its own method in Reports and Outlets. Change is only
  given from cash. Update every shop's phone, or an older main shop counts the
  money under the wrong methods. A cheque is recorded as paid; the app doesn't
  track whether it clears
- **Payment charges** — set what a customer pays extra for bKash, Nagad, a
  bank, card and so on (*Settings → Payment charges*), as a percentage or a
  fixed amount. At checkout the charge is added on top of only the amount paid
  that way, never on cash; it can be changed or set to 0 for one sale. It prints
  on the bill as its own line and stays out of sales and profit. The same
  charge applies to due payments received later, advance orders and money in:
  it prints on their receipts, is paid on top of the amount (so it never counts
  against a due or an advance) and is listed with the extra charges in Reports.
  It is not handed back with a returned advance. The main shop can send its
  rates to the outlets in the catalog, and backups keep them
- **Stock** — a sale deducts stock for products that track it; a return puts
  it back
- **Goods left in the shop** — if a customer pays and will collect later, switch
  on *Customer will collect later* at checkout (or open the bill afterwards and
  tap *Customer left the goods here*). The bill shows *Goods still in the shop*
  until someone taps *Customer received*, which records the date, the staff
  member and, if you like, who collected. Sales history has a *Waiting for
  pickup* filter, and the return screen shows the same status before any money
  is given back. A wrong mark can be undone by whoever may void sales. It is for
  the till only: it isn't printed on the bill. A whole bill is received at once,
  not item by item, and stock is still deducted at the sale

### Offers

- *Bill amount* offers take a percentage or a fixed sum off the whole bill once
  the goods (after item offers, without VAT or charges) reach an amount. Only
  the biggest one applies; it comes on top of item offers, and the manual
  discount on top of that
- *Settings → Offers* (admin only): a percentage off, or an amount off each
  unit, on one product or a whole category, between two dates. On one product
  there are also *Buy some, get some free* (buy 2 get 1) and *Several for one
  price* (3 for ৳100). They count only full groups on one cart line, the free
  items are rung up too, and there is no mixing of different products. Switch on
  *Apply offers at the till* to use them (off by default)
- The cart applies them by itself and names them. When two offers fit a line,
  only the bigger one is given. The manual order discount still works on top,
  with its permission
- Offers show in the bill's discount line and in Reports. They are part of a
  backup (with the products). A held order or quotation gets the offers running
  when it is opened, not those of the day it was saved
- Each phone has its own offers: the catalog doesn't send them to outlets yet

### Barcode and QR code labels

- *Print barcodes / QR codes* in the Sell screen's ⋮ menu (needs the permission
  to add and edit products). Choose barcode (Code 128) or QR code, whether to
  show the name and price, and how many labels of each product, up to 200 at once.
  *Select all* gives one label to every product in the list (search first to
  pick a group)
- Print them on the Bluetooth receipt printer (one under another, with a dashed
  line to cut along) or in rows on A4 pages / "Save as PDF". Labels are 48 mm wide
- A product without a barcode is given a new one, after asking, so that scanning
  its label on the Sell screen adds it to the cart. Long or non-English codes
  print as QR codes only
- Made for ESC/POS receipt printers; sticker label printers that use another
  language aren't supported over Bluetooth

### Quotations

- Start one from *New quotation* in the Sell screen's ⋮ menu, save it for a customer,
  share it as text, load it into the cart to turn it into a real sale, or
  delete it. Loading one over a cart that has items, or deleting one, asks
  first. *Sell instead* at the top of the cart leaves quotation mode and keeps
  the items. Quotations never touch stock, payments or reports

### Bills & receipts

- The receipt in the app (right after checkout and from Sales history) is your
  bill design, drawn the way it prints; below it are the things for the till
  (reprint a due payment's receipt, returns, receive a due payment, void). Share
  it as a PDF or as text (the same lines as your design), print it on a full A4
  page or on any printer or "Save as PDF" (the classic A4 invoice is still
  offered), or print it on a Bluetooth thermal printer (58 mm or 80 mm, ESC/POS)
- **Bill designer** (Settings → Open bill designer) — a live preview of the
  bill. Tap a block to select it, drag it (it snaps to the centre), pull the
  corner to resize, or tap ✕ to remove it. Change text size, font, alignment,
  outline shape and inverted (white on black), and add custom text, the logo,
  customer info, payment / due, a QR code or a divider. Text can use fields
  such as `{{invoice_no}}` or `{{grand_total}}`, and `||` pushes the rest of a
  line to the right (choosing *Center* or *Right* for such a line brings its two
  parts together and aligns them as one). A block can be duplicated, or moved a little at a time
  with *Position* (which also puts it against either margin or across the
  whole paper), and changes can be undone and redone. Start from one of seven
  *Ready-made layouts* (classic, compact, due and credit, with QR code, modern,
  item columns with a barcode, elegant), switch between 58 and 80 mm paper, and
  look at the design as a paid bill, a due bill, a bill with notes and tax, a
  Bangla bill, a bill with a refund, a voided bill or a long bill before saving
  it. A sample bill shows the logo in black and white, as the thermal printer
  gets it. The paper width is the printer's, shared by every paper and the
  labels, so saving a design on the other width asks first.
  *Reset to default* brings back the starting layout
  - **More blocks** — a Code 128 *barcode* of the bill number (so a bill can be
    scanned; it needs a plain English invoice number), a *spacer* for blank
    space, and an *item count* line
  - **Text styling** (*Style* on a selected block) — typeface (standard, serif,
    condensed, handwriting, casual, typewriter, small capitals, heavy), narrow,
    normal or wide letters, extra-dark printing, underline, strikethrough, letter spacing, line
    spacing, UPPERCASE / lowercase / Title Case, and top / middle / bottom
    position inside the block. Dividers can be solid, dashed, dotted, double or
    a cut line with scissors
  - **Items table** — the original list, or Item | Qty | Price | Amount
    columns (large amounts print a little smaller so the columns stay; it falls
    back to the list only when they still can't fit), with optional item numbers
    and a header row
  - **Print only when** — a block can wait for a condition: a paid bill, a due
    bill, a discount, a refund, a customer name or a voided bill. For example, a
    "please pay soon" note that prints on due bills only. In the editor a block
    waiting for its condition shows faded; pick a sample bill to see the result
  - **More fields** — `{{subtotal}}`, `{{discount}}`, `{{tax}}`,
    `{{item_count}}`, `{{total_qty}}`, `{{date_only}}` and `{{time}}`. The text
    editor shows what the text will print as, and offers fields and symbols
  - **Page** — a border around the whole bill, up to 40 mm of extra blank paper
    after it (so it clears the printer's tear bar), and a grid that blocks snap
    to (they also snap to the centre and the side margins)
  - **Blocks list and Lock** — every block from top to bottom: tap one to
    select it, or move it up or down a place. A locked block can't be dragged,
    resized or nudged by accident
  - **My designs** — keep up to 12 designs under names (backed up with the
    settings) and use one later, or export a design as a file and import it on
    another phone, for example to send the main shop's layout to its outlets. A
    file holds only the layout, not the shop's details or logo. Using a design
    changes only what is on screen until you tap Save
  - **Same bill everywhere** — screen, thermal, PDF, full-page A4 and shared text
    all follow the saved design, so editing it changes them all
  - **Every paper** — the chips at the top of the designer switch between the
    sale bill, advance receipt, due payment receipt, money in receipt and
    quotation. Each has its own design, its own fields and its own sample data
    (including a Bangla sample), and every line is a block you can edit. A
    block's Style sheet shows the block itself and a sample line in its typeface
    so you can check fonts and Bangla letters on your phone. Money receipts always print on the
    thermal printer as a picture
  - **Additional information** — what was typed in the cart is a block of its
    own, apart from the items table, so it can be moved and styled like any
    text. Designs saved earlier get the block above the footer
  - **Easier editing** — *Zoom* on the toolbar magnifies the preview (it scrolls
    sideways), the grid's lines are the places blocks snap to (also when
    resizing), and a block's right edge snaps to the margin
  - **Copy style / Paste style** — give one block the look of another (text
    style, outline, inverted colours, or a divider's line) without changing its
    place, words or conditions
  - **Items table** follows *Align*, letter case, line spacing and letter spacing
    like a text block (alignment applies to the item names)
  - **Turning the phone** no longer closes the designer's sheets or loses what
    was typed in the text editor
- The design is what prints on the thermal printer and goes into the PDF. The
  items table grows with the number of items and pushes everything below it
  down; empty or switched-off fields close up. Thermal bills are printed as a
  picture, so the logo, ৳ and Bangla text print as shown
- Optional amount in words, staff name, customer name and item notes
- **Due payments on the bill** — every payment received later against a due
  bill is listed on it (date, payment method, receipt number and who took
  it), on screen and on the printed and shared copies, under "Paid at sale"
  and above "Total paid". Tap one to reprint its money receipt. A due bill
  has a *Receive due payment* button
- **Return / refund / exchange** — open a bill and tap *Return / Refund /
  Exchange*. Choose what is coming back (and untick *Put back into stock* for
  damaged goods), then refund it in full, a partial amount, or with a
  percentage deducted. The refund is worked out from what was actually paid
  (discounts, tax and round-off included; extra charges only if you tick
  them, and never more than once). An unpaid amount on the bill is cleared
  first. Then either finish and hand the money back, or let the customer buy something else: add the new
  items and check out, and the refund comes off the new bill. Nothing is saved
  and no stock moves until you complete it. Each bill lists its returns
- **Void sale** — open a bill and tap *Void this sale* to cancel the whole of
  it, with a reason. Its stock goes back, and the bill and the payments taken
  on it drop out of sales, profit, dues and reports. It stays in sales history
  marked VOID (search "void" to find them) and prints and shares with a VOID
  mark. If a payment charge was taken with a later due payment, it asks whether
  to give that back too. A bill with returns on it, or one part-paid with exchanged goods, is
  returned instead
- **Sales history** (in the Sell screen's ⋮ menu) — every past sale, tap
  through to its receipt. Search bills by invoice number, customer name, phone
  number or date, or filter by a date range. Saved quotations can be searched
  the same way

### Customers

- A customer list with search by name, phone or email; add and edit (editing
  is for admins when the PIN lock is on) with name, phone, email and note; a customer page with their sales and total spent
- A search picker on checkout and on new quotations to find a saved customer
  by name or phone number
- **New customers are saved from checkout** — type a name (and, if you like, a
  phone number) on the payment screen and completing the sale saves them. A
  number that is already saved puts the bill under that customer, and a saved
  customer with no number gets the one typed

### Products & inventory

- **Add a product** — *Add product* in the Sell screen's ⋮ menu (needs the
  permission to add and edit products)
- **Nickname** — an optional short name your shop uses, like *1A3* or *S*, in
  Bangla, English or both. It shows on the Sell screen, in the size you pick, with the full name
  under it, and search finds it. Bills still print the product name. A copy of a
  product starts without one
- **Products** — name, SKU and barcode (made automatically when left blank, and
  shown under the empty box before you save; or typed or scanned. Saved products
  that had none are given them when the app starts, except on an outlet), sell and cost price,
  tax %, photo from the gallery, category, a unit (pcs, kg, g, l, … or your
  own), and optional stock tracking with a low-stock alert level. A product
  can't take a barcode another product already has. Deleting a product,
  customer, category or expense asks first
- **Weight and size** — a product can hold optional details of the goods
  (shape, material, thickness or gauge, size, your own weight figure); the app
  works out the weight per foot and metre from them
- **Duplicate product** — on a product's edit screen, make 1 to 50 copies
  (same price, cost, tax, unit, category and photo) instead of retyping them.
  Each copy gets its own new SKU and barcode, and stock starts at 0 unless
  you switch on "also copy the stock quantity"
- **Categories** — create and delete product categories (in the Sell
  screen's ⋮ menu)
- **Inventory** — stock-on-hand per product, an *All stock* and a *Low stock*
  tab, and restock entries with a note that are logged as stock movements
- **Correct a stock count** — *Count* on an Inventory row sets the quantity
  actually on the shelf, with a reason (stock count, damaged, lost / stolen,
  expired, other) and a note; the difference is logged as a stock movement
- **Stock history** — the Inventory *History* tab lists the latest 200 stock
  movements: opening stock of new products and copies, sales, returns, restocks
  and count corrections, including a count changed on a product's edit screen

### Money

The **Money** tab in the bottom bar has five sections:

- **Due** — credit / due sales. Receive a full or partial payment with its
  method (cash, card, bank transfer with the bank, mobile payment, other) and a
  note; a money receipt (bill total, paid before, received now, balance due)
  opens straight away to print on the thermal printer, print on A4 / save as
  PDF, or share. *Payments received* lists every due payment, including ones
  that cleared a bill, to reprint its receipt
- **Borrow → Money** — money borrowed or owed to a person, supplier, landlord
  or another shop, with partial payments
- **Borrow → Items from outside** — items taken from other shops. A cart item
  marked "sourced from another shop" is listed here once sold (with its bill
  number), and others can be added by hand. Enter what is owed for an item,
  record full or partial payments, or mark that the same item was given back.
  Money already paid on a given-back item is recorded as an expense
- **Advance** — take a deposit for stock that isn't in yet, print an advance
  receipt (thermal or A4) or share it. Type the customer's name, or search
  saved customers by name or phone number. When the goods are sold, *Use an
  advance* at checkout takes it off the bill and the customer pays the rest;
  anything left over stays held for them and can be given back. An order that
  is called off is closed by giving the money back. Voiding the bill holds the
  advance for the customer again. Needs the manage-money permission
- **Expenses** — categorized expense tracking with custom categories. To delete
  a category, open an expense, select it and tap *Delete category*; saved
  expenses keep the name
- **Deleting mistakes** — borrowed-money entries, items from outside, money in
  and advance orders have a *Delete* button that asks first (admins only when
  the PIN lock is on)
- **Money in** — money that comes in without any bill or sale: amount, what it
  is for, who it came from and their phone, date, how it was received and a
  note, with a money receipt to print or share

### Reports

- Today / 7 / 30 / 90 / 365 days, or a custom number of days (1–365); the
  figures are worked out again each time you open Reports
- Sales and profit count the goods alone: VAT and extra charges (delivery,
  bKash, …) are shown separately. Items taken from another shop cost what you
  owe for them, including a price entered later
- The period's round-off is shown under *Transaction details*. A round-off that
  takes more than 10 off a bill is counted as a discount instead (in Reports,
  Outlets and the export; the bill itself still says round off)
- Sales vs. expenses bar chart with the dates underneath; sales (with the
  discounts shown on the way down to them), cost of goods, gross and net
  profit; top 5 products
- Returns come off sales on the day the goods came back, and goods put back
  into stock come off the cost, so an exchange isn't counted twice. Damaged
  goods that aren't put back stay as a cost
- **Transaction details** — money taken at the till by payment method (cash
  net of change given back); the total of due payments received in the period,
  counted on the day the money came in (even for an older bill; which bills
  they were is on the Money screen); advance payments received, advance money
  given back, and advances used on the period's bills; money given
  back for returns, by method; extra charges by name; money received without a
  bill, by method (kept out of sales and profit); amounts still due
- **Export** the period's sales as an Excel or Word file, optionally wrapped
  in a password-protected zip. In Excel the amounts are real numbers, so a
  column can be added up and sorted. When the file is saved the app says so
  (with the file's name); if it can't be saved it says why and leaves no empty
  file behind, and turning the phone while the save screen is open no longer
  loses the report

### Staff & permissions

- Optional PIN lock (off by default). Staff accounts have a name, their own
  PIN of 4+ digits (two accounts can't share one), an active switch and a
  role: **Admin** or **Cashier**
- With the lock on, an admin can do everything. A cashier can sell (cart,
  checkout, held orders, quotations), pick or add customers, look up past
  bills and see stock levels. The admin areas of Settings (business details,
  bill layout, staff, backup) need an admin PIN
- An admin can grant each cashier extra permissions: view reports; give
  discounts, change rates in the cart and change the amount due at checkout; process refunds; void
  sales; manage
  money (due, borrow, advance orders and money in; this also covers receiving a
  due payment from a bill); add, edit and duplicate products and manage
  categories (a saved stock count can only be changed there with *correct
  stock counts*, and opening stock typed with that or *restock*);
  restock inventory; correct stock counts; view and record expenses; delete
  customers. A change applies straight away, even to a cashier who is logged in
- **Lockout protection** — turning the lock on asks for an admin PIN, and
  while it's on the last active admin can't be deleted, switched off or made
  a cashier. If the lock is ever found on with no active admin (after a
  restore, or set up by an older version), it switches itself off
- **Wrong PINs** — after 5 wrong PINs the app makes you wait 30 seconds before
  the next try, then longer each time, up to 5 minutes. It never locks for good,
  and *Forgot admin PIN?* still works during the wait
- **Recovery code** — when the lock is turned on, the app shows a 12-character
  recovery code once, to write down. If every admin PIN is forgotten,
  *Forgot admin PIN?* on the lock screen takes that code and lets you set a
  new PIN for an admin account; nothing is deleted. Only a scrambled (hashed)
  copy is stored, so the code can't be read back from the phone or a backup.
  An admin can make a new code in Settings, which stops the old one working.
  Restoring a backup keeps this phone's current code
- **Locks itself** — with the lock on, the admin's screens close when nobody
  touches the phone: an admin's own login goes back to the PIN screen after 5
  minutes on Settings, Staff or the bill designer; Settings unlocked with an
  admin PIN on a cashier's login locks again after 1 minute. Anything not saved
  in the bill designer or an open dialog is lost then
- **Lock now / switch user** from Settings

### Main shop and outlets

For a business with a main shop and outlets, each on its own phone. There is
still no internet and no server: the shops swap plain files that you move
yourself (WhatsApp, Bluetooth, a cable, a cloud folder).

- **Shops** (Settings → Shops, admin only) — set each phone as a *Single
  shop* (the default, nothing changes), the *Main shop* or an *Outlet*, with a
  short code (like `OUT1`) and a name. The code starts that shop's bill
  numbers (`OUT1-123-482`), so bills from different shops never clash.
  Bills already made keep their numbers
- **Send day to main shop** (on an outlet) — one file for a chosen day: its
  bills, refunds, due payments received, expenses and new customers, plus what
  customers owe and the stock of every tracked product at that moment. Send it
  even on a day with no sales, so the main shop can tell it wasn't missed
- **Outlets** (Settings → Outlets, on the main shop; needs the *view reports*
  permission) — import the day files, then see each shop and all shops added
  together for today, yesterday, 7 or 30 days: sales, cost, gross and net
  profit, expenses, discounts, refunds, due payments received, what customers
  owe, money taken by method and top products. Each outlet shows which days
  still have no file, who owes it money and its stock as of its latest file.
  Figures are worked out the same way as Reports
- Importing the same day again replaces it, and an older file never replaces a
  newer one, so nothing is counted twice. The outlets' files are kept apart
  from the main shop's own sales and stock, and are part of its backup
- **Send catalog to outlets** (Settings → Shops, on the main shop, admin only)
  — one file with whatever you tick: *products and prices* (nicknames included), *stock counts*,
  *customers*, *staff accounts*. Send it to every outlet by hand. Products are
  recognised by a permanent id every product now has (so a renamed product is
  still the same one), then by barcode, SKU and name; a product that only
  matches by name is flagged. Nothing is ever deleted on an outlet, photos
  aren't sent, and an outlet keeps its own barcode when the catalog's is
  already used by another product there. Customers are added or have blanks
  filled (matched by phone number); staff are added or updated by name, the
  outlet's own staff stay, and an account is skipped if its PIN is taken or if
  it would leave the PIN lock on with no admin. **Staff PINs travel in the file
  as plain numbers**, so send that part only to people you trust
- **Receive catalog from the main shop** (Settings → Shops, on an outlet) —
  shows exactly what the file would change, and only changes anything after
  you confirm, all in one go or not at all. A catalog older than the last one
  taken is refused
- **One shared stock count** (when the catalog is sent with *stock counts*): the
  main shop's count is the real one. Each outlet day file also says what that
  day's sales, returns, restocks and corrections did to every product, and
  importing it (Outlets screen) adds that to the main shop's count, once —
  importing a re-sent file adds only the difference. The catalog carries the
  main shop's count and which day files it has already counted, so an outlet
  shows the main count less what it has done since and the main shop hasn't
  been told. This only works if each outlet sends its day file every evening
  and the main shop imports it, and counts are only as current as the last file
  swap. Importing the files needs the *adjust stock* permission to change counts
  (and the stock history shows "From outlet" / "Catalog" entries). Sales of a
  product the main shop can't match, or doesn't keep a count for, stay on the
  outlet's own count. Once stock is shared, changing a shop's type or code asks
  first, because it can count sales twice. Update the app on every phone
- Restoring a backup never changes which shop a phone is

### Languages (English / বাংলা)

- **Language** (Settings → Appearance; anyone can change it) — the app's screens
  in English or Bangla, or following the phone's language (the default)
- **Bill language** (Settings, admin only) — what customers get: bills,
  receipts, shared messages and the total in words. It follows the app by
  default, or can be fixed to English or Bangla, so a shop can run the app in
  one language and print in the other
- Digits are 0-9 in both languages. Bangla digits typed into amount, quantity,
  PIN and search fields are understood
- A money receipt with ৳, Bangla or any other character beyond plain English
  letters, digits and punctuation prints on the thermal printer as a picture,
  like a bill, because the printer's built-in font doesn't have them. With a
  currency symbol like Tk and nothing else of that kind on it, it prints as text
- A bill design you saved keeps its own wording. Tap *Reset to default* in the
  bill designer to get the standard labels in the bill language

### Settings & customization

- **Currency symbol** — defaults to ৳; change it to whatever you need
- **Business details** — name, address and phone
- **Payment options** — switch payment methods on or off (cash stays on), add
  your own, and edit the list of mobile payment services (bKash, Nagad, …)
- **Bank names** — an editable list of the quick-pick chips shown at checkout
- **Payment charges** — a percentage or fixed charge for each bank name and
  payment method
- **Appearance** — light, dark or follow-the-system; 12 color themes (including
  one taken from your wallpaper), each shown as a small preview; a pure black
  dark mode; a high-contrast mode for bright shops; larger text; the size of
  product nicknames on the Sell screen (small, medium or large); and rounded or
  square corners. None of it changes what prints on bills
- **Printer** — thermal paper width, 58 mm or 80 mm
- **Bill design** — the bill designer (above); its *Fields* button shows or
  hides staff name, customer name, address, phone, item notes and amount in
  words, and sets the footer message (it can be left empty). These also apply to money receipts
- **Backup & restore** — save everything in the app to a single .zip file you
  choose where to keep: sales and refunds (with credit/due details and the
  due payments received), products,
  categories and stock history, the product photos and shop logo themselves,
  customers, expenses, held orders, quotations, advance orders, borrowed money
  and items, money received without a bill, staff accounts, and every setting (currency, business details, bank list,
  bill layout, printer, theme, PIN lock). "Everything" is ticked by default;
  you can untick parts for a smaller file. Importing first shows what the file
  holds and when it was saved, then replaces only the parts that are in the
  file, all at once (if anything fails, nothing is changed). *Protect with a
  password* (off unless you tick it, 6 characters or more) encrypts everything in
  the zip with AES-256; restoring asks for it, and a forgotten password can't be
  recovered. Older .json
  backups still import, with paid bills staying paid; an older file only
  replaces the parts it holds records of, so one saved with parts left out
  doesn't empty them on this phone. This is the only "sync" the app has — it's a file you
  move yourself, never a server
- Android's own backup to a Google account is turned off, so the shop's data
  (staff PINs included) isn't copied there. If the phone is lost or broken, an
  exported backup kept somewhere off the phone is the way to get the data back
- **Backup history** — Settings shows when the last backup was exported, and
  *Backup history* lists every export and import made on this phone (newest
  first, the last 50): when, the file name, what it held or restored, and any
  error. The list stays on this phone: it isn't inside backups, and restoring
  a backup doesn't change it

## What's not included (yet)

This is not a byte-for-byte clone of every Nexchar feature. These aren't
built:

- Live sync between shops, cloud sync, online ordering, or email / SMS (on
  purpose — the app has no internet access). Shops swap files by hand: the
  outlets' day files go to the main shop and its catalog comes back. Stock is
  shared only as often as you swap files, so two shops can briefly sell the
  last item. Product photos aren't sent in a catalog
- Money received without a bill, and advances taken or given back, are not in
  an outlet's day file or on the Outlets screen
- A discount typed by hand on one line (only offers discount single lines),
  and mix-and-match offers across different products
- Languages other than English and Bangla. What you type yourself (product,
  category and customer names, nicknames, notes, the footer message) is shown as typed,
  and unit names (pcs, kg, …) and bank names are not translated

The architecture (Room database + repository pattern) is set up so any of
these can be added later without a rewrite.

## Tech stack

- Kotlin, Jetpack Compose (Material 3), Navigation Compose
- Room (local SQLite database) — the *only* place data lives. Schema changes
  ship as real migrations so existing shop data is kept on update
- Gson, used only to read/write the data inside your own local backup file
- kotlinx.serialization for the saved bill design
- zxing-android-embedded for the barcode scanner — a self-contained camera
  screen, no Google Play Services or network call involved
- zip4j for password-protected report exports
- MVVM: `data/` (entities, DAOs, repository) → `ui/<feature>/` (ViewModel + Composable screens)

No networking library is included anywhere in this project, on purpose.

## How to build it

**Just want the app?** Every push builds a release APK on GitHub Actions and
publishes it on the repository's **Releases** page (the newest one is the latest
build; its notes say which commit it came from). Every build is signed with the same
checked-in debug key, so a new APK installs over the old one without losing
your data. Each build is numbered, and Android won't install an older one
over a newer one.

**To build it yourself:**

1. Install [Android Studio](https://developer.android.com/studio) (free).
2. Open this folder (`billtill-app/`) as a project — **File → Open**.
3. Let Android Studio sync Gradle (first sync downloads dependencies and
   can take a few minutes). If it asks about the Gradle wrapper, let it
   regenerate `gradle-wrapper.jar` automatically — that one small binary
   file wasn't included in this delivery since it couldn't be downloaded
   from this environment, but Android Studio creates it for you on sync.
4. Press **Run ▶** with a device or emulator selected (minimum Android 7.0 / API 24).
5. To get an installable APK without Android Studio's Run button:
   **Build → Build Bundle(s) / APK(s) → Build APK(s)**, then find it in
   `app/build/outputs/apk/debug/`.

## Project layout

```
app/src/main/java/com/billtill/app/
  data/
    entity/          Room entities (Product, Sale, Customer, Quotation, ...)
    dao/             Room DAOs
    AppDatabase.kt   Database + migrations
    repository/      PosRepository — the single source of truth
    BackupManager.kt Backup .zip export/import (tables, settings, photos)
    BackupHistory.kt This phone's log of backup exports and imports
    ShopIdentity.kt  Which shop this phone is (single, main, outlet) + code
    outlets/         Files between shops: the day file (format, builder,
                     store, per-shop figures) and the main shop's catalog
                     (CatalogFile, CatalogSync, and CatalogLogic: the pure
                     matching / stock / merge rules, unit-tested)
    SettingsPrefs.kt Local preferences (currency, bill design, theme, ...)
    Permissions.kt   Cashier permissions
    HeldOrderCodec.kt, ChargeCodec.kt   Small JSON codecs for held orders,
                                        quotations and extra charges
  receipt/           Bill template (JSON), layout, renderer (preview, thermal
                     bitmap, PDF) and the saved/default design; DesignRules
                     and DesignLibrary are plain Kotlin with unit tests
  ui/
    receipt/         The bill designer screen
    products/        Sell screen + product editor (incl. duplicate)
    categories/      Category manager
    cart/            Cart + checkout + held orders + the shared CartViewModel
    sales/           Sales history + receipt + refunds, and the Money screen's
                     due, borrowed-money and advance-order lists
    money/           Money tab: borrowed items and money in
    customers/       Customer list/detail + the customer search picker
    quotations/      Saved quotations
    inventory/       Stock view + restock + count correction + history
    expenses/        Expense list (on the Money tab) + editor
    reports/         Charts, profit/loss and export
    staff/           PIN lock + staff accounts
    outlets/         Main shop's Outlets screen (import day files, all shops)
    settings/        Business details, theme, backup/restore, shops + catalog
    navigation/      Bottom nav + NavHost wiring
    common/          Shared pieces (search bar, permission gate, images)
    theme/           Material 3 theme
  i18n/              English / Bangla: which language, and how stored
                     English values are shown (text is in res/values*/strings.xml)
  util/              Printing (ESC/POS, Bluetooth, A4, money receipts),
                     barcode scanner, report export, search, formatters
  MainActivity.kt
  BillTillApp.kt      Tiny manual DI container (repository + backup manager)
```

## License

Public domain / Try the app if you find any bugs contact us and feel free to suggest anything (equivalent to CC0 / Unlicense) —
it's open and free for all.Share this project with friends 👍😊
