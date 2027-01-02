# Bill Till — notes for Claude

Offline Android POS app (Kotlin, Jetpack Compose, Room). `README.md` says what
it does and shows the project layout; this file holds the rules for working
on it.

## Workflow

- The cloud sandbox has no Android SDK, so nothing can be compiled locally.
  GitHub Actions (`.github/workflows/build.yml`, runs `./gradlew assembleRelease`)
  is the only compile check. The only automated tests are plain-Kotlin unit
  tests in `app/src/test` (the catalog rules in `CatalogLogic.kt`; the bill
  designer's `ReceiptTemplate`, `DesignRules.kt` and `DesignLibrary.kt`; the
  money sums: `ReturnMath`, `SaleMoney`, `SaleTotal`, `ShopFigures`; and
  `DocumentNumbers`; `LabelRules` and `ProductCodes`), run by
  the separate `test` job in the same workflow: it never blocks the APK, so
  check BOTH jobs before merging. Say plainly what was NOT run on a real device.
  Keep new money rules in plain Kotlin like these (no `PosRepository`, no
  `str()`) so they can be tested: `PosRepository.saleTotal` only calls
  `SaleTotal.of`.
- `.github/workflows/emulator.yml` runs the app on an Android emulator
  (`app/src/androidTest`, `SmokeTest`): cash sale, order discount, and an expense
  form across a screen restart. It publishes nothing. The tests write to the
  app's database, so never run them on the shop's phone.
- Make changes on a branch and push it. Check the run's result once, when it
  has finished; don't stream or poll it (owner, 2 Jan: it wastes time and
  tokens). One quiet `timeout 580 gh run watch <id> --exit-status >/dev/null`
  does that (a build takes about 4 to 6 minutes). Merge to `master` only when
  both jobs are green, and for a database change only when the emulator tests
  are green too. Never merge a failed build.
- Every push builds, and a successful build publishes the APK as a GitHub
  pre-release tagged `latest-<branch>` (`/` becomes `-`), replacing that
  branch's previous one. The APK is NOT committed to git any more: committing
  an ~18.8 MB file per build had grown the repo past 1 GB (the old APKs are
  still in history; shrinking it means rewriting history, which needs the
  owner's agreement). A deleted branch leaves its release behind.
- Fetch before merging, merge with `git merge --no-ff <branch>`, then check
  `git diff --quiet HEAD <branch>` so the merged tree is identical to what CI
  built. A merge that changes the app has NO `[skip ci]`: pushing it builds
  `master` and updates `latest-master` by itself. Don't start a rebuild by hand,
  and don't watch that run (owner, 2 Jan): the same tree already passed on the
  branch. Check it only if the owner says the release page didn't update.
- The owner shares this page with users:
  https://github.com/mafie882/Bill-Till/releases/tag/latest-master (not the
  Releases list, which also holds untested branch builds).
- Put `[skip ci]` in the message of docs-only commits to avoid a pointless rebuild.
- `git merge` has no `-F`; use several `-m` paragraphs. The clone is shallow and
  single-branch, so fetch another branch with an explicit refspec
  (`+refs/heads/X:refs/remotes/origin/X`).
- Send the owner the APK file only when asked; they have the release page. To
  get it, download the branch's release APK. `gh release` needs GraphQL, which the sandbox blocks; use the
  REST API: `id=$(gh api repos/mafie882/Bill-Till/releases/tags/latest-<branch> --jq '.assets[0].id')`
  then `gh api -H "Accept: application/octet-stream" repos/mafie882/Bill-Till/releases/assets/$id > BillTill-debug.apk`
  (checked: the full file comes down). Check its size against the asset's
  `size` and that `file` calls it an Android package. Don't rename `build.yml`
  without reading the versionCode note below.
- Before the owner installs a build that changes the database, tell them to
  export a backup first (Settings → Backup & restore).
- Since nothing compiles locally, read the diff as the compiler would before
  pushing: every `when` over an enum that gained entries (grep the whole repo,
  not only the files you touched), every `R.string.*` exists in both strings
  files, and every caller of a function whose signature changed. The big
  bill-designer upgrade built green first time this way. A review sub-agent
  can be refused (usage limit); then do the same read yourself.
- The local `master` can be stale. After fetching both refs, sync it with
  `git checkout master && git reset --hard origin/master` before merging (work
  lives on branches, so nothing local is lost).

## Money rules

- Every amount a bill is built from goes through `money()` (`data/Amounts.kt`:
  whole paisa, halves up): lines, tax, charges, discount and total. A new sum
  that is saved or printed must too, or the printed lines stop adding up.
- Sales and profit are the goods alone. VAT and extra charges are shown apart
  (`data/SaleSplit.kt`, owner's rule, 25 Dec).
- A round-off that takes more than 10 off a bill counts as a discount in
  Reports, Outlets and the export; adding is never a discount and nothing limits
  the amount (owner's rule, 26 Dec; `Sale.discountGiven` / `roundOffShown`). The
  saved bill and its print keep the round-off. Total the figures through those.
- A rate lowered in the cart is a discount in Reports, Outlets and the export
  (owner's rule, 1 Jan; `data/RateChange.kt`, tested). `SaleItem.listPrice`
  (schema 24) is set only when the rate was changed. The change is listed below
  the bill on screen and never on the customer's copies. A raised rate is no
  discount.
- A split payment (`data/SplitPayment.kt`, tested; schema 18 and 20) keeps the
  second method in `Sale.splitMethod` / `splitBankName` / `splitAmount` and any
  further ones as JSON in `Sale.moreSplits`; `amountPaid` holds them all, and
  cash is always `paymentMethod` so change comes off it. Count money by method
  through `Sale.paymentParts`, never `paymentMethod` alone.
- Payment methods (`data/PaymentOptions.kt`, tested) are stored as English
  words. The owner can switch built-in ones off (never cash) and add others.
  `bankName` holds the bank for a bank transfer or cheque and the service
  (bKash, Nagad) for a mobile payment; ask `PaymentOptions.takesDetail`, don't
  compare with "Bank transfer".
- A payment charge (`data/PaymentCharge.kt`, tested; rates the owner sets, in
  `SettingsPrefs`) is paid by the customer on top of only the amount paid by
  bKash, Nagad, a bank etc., percent or fixed (owner's rule, 26 Dec). Amounts
  typed at checkout are before the charge. It is saved as an extra charge, kept
  out of the cart's charge list so it doesn't void a round-off.
- Due payments, advance orders and money in carry the charge in their own
  `charge` column (schema 19), on top of `amount` / `advanceAmount`, so it never
  counts against a due or an advance. Money taken is `received()`; Reports and
  `ShopFigures` count the charge with extra charges. An advance handed back
  doesn't include it. A saved receipt design with no charge line gets one when
  there is a charge (`ReceiptTemplate.withChargeLines`). The catalog's rates
  replace same-named ones on the outlet and never remove any
  (`PaymentCharge.merge`).
- A line sourced from another shop costs what is owed for it (`soldUnitCost`,
  and `recostSoldLine` when the price is entered later).
- Typed amounts are read only through `toAmountOrNull()`. It accepts thousands
  and lakh commas and refuses anything else; never treat its null as 0 for
  money without telling the person.

## Data safety (the owner's real shop data lives in this DB)

- A schema change means bumping `version` in `AppDatabase.kt` AND adding a
  `Migration` (see `MIGRATION_13_14`; the version is currently 25). A new
  table's `CREATE TABLE` must match what Room generates for the entity,
  or Room's schema check fails on first open.
  Room writes each version's tables to `app/schemas/…/<version>.json`; commit
  the new one with the change (the `test` job fails if it differs). Nothing
  can be compiled here, so to get the file, temporarily add
  `app/schemas/*/*.json` to the files in `gh release create` in `build.yml`,
  and download it from the branch's release.
  Destructive fallback is limited to versions 1–4
  (`fallbackToDestructiveMigrationFrom`). Never widen it: it wipes every
  sale and product. A database newer than the app stops the app instead.
- `versionCode` is 100 + the GitHub Actions run number, so Android won't
  install an older APK over a newer one. Don't hard-code it or lower the 100.
  Run numbers start again if `build.yml` is renamed or recreated: then raise
  the 100 past the last code that shipped.
- Two different schemas must never ship under one version: a phone on one
  would fail Room's schema check on the other. The old `void-sale` branch
  claims version 7 with a different schema: never merge it.
- New columns must be nullable or have a default, and stay nullable in the
  entity: `BackupManager` serialises entities straight through Gson, which
  ignores Kotlin defaults when it restores an older backup. The four older
  non-null fields with a default (`Product.unit`, `SaleItem.unit`,
  `Sale.isPaid`, `StaffUser.permissions`) are covered by the instance creators
  in `BackupJson`; keep the backup on `BackupJson.create()`, never a plain `Gson()`.
- A backup without a `parts` list (made before 10 Dec) can't say which parts
  were left out; those from 6–9 Dec wrote them as empty lists. `oldFormatPartsIn`
  therefore restores only the parts the file holds records of. Don't make an old
  file replace everything again: it would empty the phone's customers, staff, etc.
- The backup must keep holding everything. A new table goes into a
  `BackupPart` in `BackupManager` (export, `restoreFrom`, `describe`) and into
  `PosRepository.replaceTables`; tables linked by a foreign key must share one
  part. A new stored file (like product photos) needs adding to the zip and to
  `PHOTO_ENTRY`. New `SettingsPrefs` keys are backed up automatically.
- `BackupManager.exportTo` / `restoreFrom` write the `BackupHistory` entry
  themselves and expose `busy`: they run to the end when the screen is turned,
  and the screen's coroutine is cancelled then, so a log written by the screen
  would call a finished backup failed. Files shared out of the app (`cache/backups`)
  are emptied before each write and swept at start-up (`ShareCache`): they hold
  customers and staff PINs.
- A backup's password is optional (owner's choice, 22 Dec) and never stored.
  `BackupZip` writes and reads the zip; without a password it must stay a plain
  zip, so older app versions can restore it.
- Wrong PINs make the next try wait (`PinThrottle`, stored by `PinGuard`); it
  must only ever delay, never lock for good. Only an admin getting in clears the
  count, so a cashier's own PIN can't reset it. A new place that checks a PIN
  must use it (turning the lock on doesn't: with it off, everything is open).
- `BackupHistory` (the export/import log) lives in its own prefs file,
  `billtill_backup_history`, on purpose: outside `SettingsPrefs` (a restore
  replaces every setting) and outside backups (it describes this phone).
  Don't move it into `SettingsPrefs`.
- Outlet day files the main shop imports are plain files under
  `files/outlet_days/<CODE>/<yyyy-MM-dd>.json` (`OutletStore`), NOT database
  tables, on purpose: they are copies of what each outlet holds, and keeping
  them out of Room means they can't touch the shop's data or claim a schema
  version. They are the `OUTLET_FILES` backup part (zip entries
  `outlet_days/…`, only paths matching `OutletStore.ENTRY` are ever written).
  `OLD_FORMAT_PARTS` must keep excluding that part, or restoring an old
  `.json` backup would wipe them. If outlet data ever moves into Room, it
  needs the next free schema version.
- The PIN lock must never be on without an active admin: only an admin PIN
  opens Settings, the only place to turn the lock off, and the way out would
  be a reinstall that wipes the data. `lastAdminProblem` (Permissions.kt),
  the admin-PIN dialog that turns the lock on, `BackupManager.guardPinLock`
  and the startup check in `NavGraph` enforce this; keep any new way of
  changing staff or settings behind the same check.
- The admin-PIN recovery code (`RecoveryCode`) is stored only as a salted
  hash in `SettingsPrefs` and shown once, when it's made. A restore keeps
  this phone's hash when it has one (`BackupManager.restoreSettings`), so
  the code on the owner's paper keeps working. Never store or log the code
  itself. A new code is only made in memory (`RecoveryCode.newCode`); its hash is
  stored (`store`) when the owner ticks "written down", because a screen turned
  while the code is showing would lose it, and the old code must still work then.
- Admin screens lock after no use (owner's rule, 29 Dec; `data/IdleLock.kt`,
  tested): 5 minutes on an admin's login (to the PIN screen), 1 minute where an
  admin's PIN unlocked Settings on another login. A new dialog or sheet on those
  screens needs `Modifier.countsAsUse()`, and a text field or file picker there
  calls `AdminIdle.touch()`, or the admin is locked out in the middle of it.
- `android:allowBackup` is `false`, agreed with the owner: Android's Auto Backup
  copied the database, staff PINs included, into the phone's Google account.
  Don't turn it back on. The in-app export is the backup.
- Never add the `INTERNET` permission or a networking library. The only
  permissions are camera (barcode scanning) and Bluetooth (receipt printer).
  Printing needs only `BLUETOOTH_CONNECT`, which the printer picker asks for;
  `BtPrinter` must keep working without `BLUETOOTH_SCAN` (declared in the
  manifest as `neverForLocation`, but never requested at runtime), or
  every print fails on Android 12+.
- The published APK is the release build (not debuggable, so much faster),
  signed with the checked-in key, under the old name `BillTill-debug.apk` so
  the shared link keeps working (owner's choice, 26 Dec). Code shrinking stays
  off: Gson reads fields by name. The emulator tests still run the debug build.
- Don't touch the signing config or `keystore/billtill-debug.keystore`. The fixed
  key is what lets a new APK install over the old one without losing data.

## Behaviours decided with the owner

- Don't translate product names (owner, 2 Jan: staff mix Bangla and English and
  have shorthand, "১A৩" = 1" angle 3mm, "S" = plain sheet). They type it in
  `Product.nickname` (schema 25; rules in `data/ProductSearch.kt`, tested),
  which is searched and shown on the Sell tile (size is the owner's to pick,
  `ThemeState.nicknameSize`, default medium), never on the customer's
  bill. The catalog carries it; a catalog without one leaves the outlet's alone.
- New numbers have no leading zeros (owner, 2 Jan): `P-1`, `INV-1-482`,
  `ADV-1`, `PAY-1`, `IN-1`. Saved numbers are never rewritten.
- Saved products lacking a SKU or barcode are filled in at start-up
  (`fillMissingCodes`), but not on an outlet: a made-up code there would stop a
  blank product being matched to the main shop's by name.
- A blank SKU or barcode is filled in when a product is saved or duplicated
  (owner asked, 24 Dec; `PosRepository.fillCodes`, SKU rules in
  `data/ProductCodes.kt`, tested). A typed or scanned code is never replaced.
- Duplicating a product gives each copy its own SKU and barcode (a barcode
  scan must stay unambiguous), starts stock at 0 unless asked, and copies the photo file
  (`ImageStore.duplicate`). Replacing one product's photo deletes the old file,
  so two products must never share one.
- Favourite products (`Product.isFavorite`, schema 14, nullable: null means not
  starred): the Sell screen lists starred products first under a "Favourites"
  heading. The star is set only through `PosRepository.setFavorite` (a one-column
  UPDATE); `saveProduct` copies the saved value onto the edited product because
  the edit screen builds a `Product` without it, and a duplicate starts
  un-starred. The star button is in the app bar of the product edit screen,
  beside Duplicate, and shows only for a saved product; that screen already
  needs `MANAGE_PRODUCTS`. It acts at once, not on Save. It used to sit on the
  Sell tiles and was tapped by accident while selling, so don't put it back
  there. A catalog never carries it, so each phone keeps its own stars.
- Search (`util/SearchUtil.kt`): every typed word must match, and phone numbers
  compare by digits only. Quotations remember their customer via `customerId`;
  an older quotation, or a free-typed name, has no phone to search.
- Staff permissions (`Permission` in Permissions.kt) are keys in
  `StaffUser.permissions`, so a new one needs no migration. Check them
  with `cartViewModel.can(...)` or the `RequiresPermission` route wrapper;
  both follow the live lock state. A cashier with no permissions can only
  sell. The owner confirmed which areas need a permission (17 Dec).
- Shops (`ShopIdentity`, Settings → Shops): *Single shop* is the default and
  changes nothing (invoices stay `INV-…`). A main shop or outlet has a 2–6
  character code that prefixes its invoices (`PosRepository.invoicePrefix`).
  Reports and the Outlets screen both take sales and profit from
  `ShopFigures`, so they can't disagree. Money at the till is cash net of
  change minus what was paid later. A restore
  keeps this phone's shop identity, like the recovery code, and also its
  place in the stock sharing below (`stock_share_from`, `catalog_imported_at`).
- Catalog from the main shop to the outlets (`outlets/CatalogFile.kt`,
  `CatalogSync.kt`; the rules, as plain Kotlin with unit tests, are in
  `CatalogLogic.kt`). `Product.uid` is a permanent id (32 hex, schema 13): new
  products and duplicates get one (`newProductUid`), `saveProduct` keeps the
  saved one (the edit screen builds a `Product` without it), a restore fills
  blanks (`AppDatabase.FILL_PRODUCT_UIDS_SQL`). Matching is uid, then barcode,
  SKU, name, and a weaker key never overrides two different filled-in barcodes
  (or SKUs, for names). A catalog never deletes anything, never sends photos,
  never overwrites a filled-in customer field, keeps the outlet's own staff,
  and is applied in one transaction (the preview and the apply both run
  `CatalogSync.execute`). Staff are skipped for a PIN under 4 characters, a PIN
  held by another account, or when it would leave the PIN lock with no admin
  (`StaffMerge`, plus a last check that rolls the import back).
- Shared stock (only when the catalog was sent with stock): the main shop's
  count is the real one. An outlet day file carries `movements` (net change per
  product per day, every stock reason except "Sync" and "Outlet", which are the
  sync's own entries and must never travel, and "Opening stock", which is
  history only: opening stock has never been part of the shared count). The main shop adds them once:
  `StockSync.applyStored` works from the stored files from `stock_share_from`
  on, and the ledger is its own stock history, entries with reason "Outlet" and
  note "CODE yyyy-MM-dd", so it adds only the part not yet added and is safe to
  run again. An outlet taking a catalog sets each count to the main count plus
  its own movements the main shop hasn't applied (`SharedStock.pendingByProduct`,
  using the catalog's `applied` list), logged as "Sync". An `applied` entry
  covers its whole day EXCEPT the lines in `missed` (no matching product on the
  main shop, or one that doesn't track stock; `SharedStock.missedLines`). Never
  drop a whole file from `applied` for one missed line: the outlet would count
  every other sale of that day twice. Changing a shop's mode or code after
  sharing has started asks first (`shopChangeNeedsWarning`). A day file's
  `exportedAt` is taken BEFORE the data is read: movements up to that moment
  count as covered. Don't change a reason string without updating
  `SharedStock.counts`.
- The default currency symbol is ৳ (`SettingsPrefs`). The owner's shop is in
  Bangladesh, and the bank quick-pick chips are local banks; bKash and Nagad are under Mobile payment.
- Offers (`data/Offers.kt`, tested; schema 21, quantity offers 22) set `lineDiscount`;
  a bill amount offer (schema 23) is saved inside `Sale.discountAmount`, and
  held orders and quotations keep it in `billOffer`, apart from `orderDiscount`; no screen
  types one by hand. The biggest offer on a line wins, they never add up
  (owner's rule, 31 Dec), and the manual order discount still works on top. A
  sum over lines must take `lineDiscount` off. Bills show offers and the order
  discount as one discount line, with item amounts before it.
- Void sale (`PosRepository.voidSale`, the button under a bill, `VOID_SALES`
  permission) keeps the bill, its lines and its due payments and sets
  `isVoided`. Anything that sums money must skip voided bills AND their due
  payments (`SaleDao.getBetween`, `DuePaymentDao.getCounted`). A bill with
  returns, or with `exchangeCredit`, can't be voided, and a voided bill takes
  no returns or payments. The reason is internal and never printed.
- A payment against a due bill goes through `PosRepository.receiveDuePayment`,
  which updates the sale AND writes a `DuePayment` row (receipt number,
  method, staff). Don't change `Sale.amountPaid` / `dueAmount` any other way,
  or the payment won't show on the bill or in reports. Payments recorded
  before v7 have no row, so they only show inside "Paid". The one other thing
  that lowers `dueAmount` is a return (`PosRepository.recordReturn`), which
  writes `Refund.dueCancelled`; it isn't a payment, so `amountPaid` stays.
- Returns, refunds and exchanges: the sums are in `data/ReturnMath.kt` (plain
  Kotlin, no Android types). A refund's credit clears the bill's unpaid due
  first, then pays for the exchange's new items, and the rest is handed back.
  It is based on what was paid (discount, tax, round-off); extra charges only
  when ticked. An exchange is a `PendingExchange` in `CartViewModel` until
  checkout, where `completeExchange` saves the return and the new bill in one
  transaction. The new bill's `exchangeCredit` is part of its `amountPaid`
  but is NOT money at the till: take it off wherever takings are counted.
  Reports and Outlets take `Refund.amount` off sales on the day of the return
  and `Refund.costBack` (cost of the lines put back into stock) off the cost
  of goods. `costBack` is null only in day files from outlets older than v11,
  and those returns aren't deducted; a restore fills it in
  (`AppDatabase.costBackSql`). Refunds made before v8 have no `cashBack` and
  show as "Method not recorded".
  Extra charges are given back once in total: each refund saves the running
  figure in `chargesBackToDate`, counted as what its credit goes beyond the
  price of the goods.
- Deleting a product, customer, category or expense asks first
  (`ConfirmDeleteDialog`).
- Borrowed money and advance orders can be deleted (owner asked, 22 Dec),
  after a confirmation, by an admin only when the PIN lock is on. The same
  holds for Money in and Items from outside, and for editing a saved customer
  (owner's rule, 28 Dec). Deleting an
  expense category leaves saved expenses as they are.
- "Gave item back" on a part-paid outside item records what was paid as an
  expense (owner's rule, 28 Dec; `markBorrowedReturned`).
- Voiding a due bill asks whether to give back the payment charges taken with
  later due payments (owner's rule, 28 Dec). The answer isn't stored.
- The bill footer may be left empty: a stored "" stays empty, only a missing
  setting gives "Thank you!".
- A long bill is shrunk to fit one A4 page (owner's choice, 28 Dec).
- Invoice numbers are checked to be unused (`DocumentNumbers.nextInvoiceNo`).
  There is deliberately no unique index: old data or a backup holding a repeat
  would then fail to upgrade or restore.
- A cart round-off applies only while the total is the one it was made for.
- On the product edit screen, a saved product's stock count needs
  `ADJUST_STOCK` and is logged as an `Adjustment` ("Product edit"); a new
  product's opening stock and "copy stock" on duplicates need `RESTOCK` or
  `ADJUST_STOCK`. Saving without touching the count leaves it as it is.
- Reports' summary card: a bill's total already has the order discount taken
  off, so the discount is shown on the way down to "Sales", never subtracted
  again after it (gross profit is Sales minus returns minus cost). Report exports build
  `ReportCell`s: an amount carries its number, so Excel gets real numbers
  (shown as 1,234.50, no currency symbol) and Word keeps the formatted text.
  While the "save as" screen is open the finished file waits in the app's cache
  (`report-export-pending`), not in a Compose variable: the screen restarts
  when the phone is turned, and a variable would be gone, leaving the empty
  file the picker already made. The save callback always deletes it, shows a
  "saved" or "could not be saved" toast, and deletes the picker's file if the
  copy fails. A password export puts only the .zip there, never the plain report.
- Reports → Transaction details: the per-method lines are money taken at the
  till for sales in the period (cash net of change, minus later due
  payments and exchange credit); due payments are one total line, counted on
  the day received. The owner does not want the due bills listed in Reports:
  that list is on the Money screen.
- The bottom bar's Money tab (`ui/money/MoneyScreen.kt`) holds Due, Borrow
  (Money / Items from outside), Advance, Expenses and Money in. The owner asked
  for this layout; Settings no longer has a Money section.
- Advances (`data/AdvanceMath.kt`, tested; schema 17): an advance is money held
  for the customer, not a sale. It is money at the till on the order day;
  checkout puts it on the bill as `Sale.advanceCredit`, which is part of
  `amountPaid` but NOT money at the till (`Sale.nonTillCredit()` takes it and
  `exchangeCredit` off wherever takings are counted). The used amount is never
  stored on the order: it is summed from the non-voided bills with that
  `advanceOrderNo`. One hand-back per order (`givenBackAmount`/`At`), so a bill
  whose leftover was handed back can't be voided. Not offered in an exchange.
- Money in (`MoneyIn`) is money received without a bill or sale. Reports show
  it on its own line and leave sales and profit alone (confirmed by the owner,
  17 Dec). Outlet day files don't carry it.
- A sold line with a "sourced from" shop makes a `BorrowedItem`, linked by
  invoice number only. The `MONEY_IN` and `BORROWED_ITEMS` backup parts stay
  out of `OLD_FORMAT_PARTS`; restoring sales from a file without borrowed items
  re-lists them with `AppDatabase.BORROWED_FROM_BILLS_SQL`. Such a sale still
  deducts our own stock, as it did before the list existed.
- `Sale.note` / `Quotation.note` is the cart's "additional information". It is
  printed and shared (unlike "sourced from"). It is a block of its own
  (`{{note}}`); `ReceiptTemplate.withNoteBlock` adds one to designs saved when it
  was drawn inside the items table (`separateNote` false), so don't draw it there again.
- Money receipts (advance orders, due payments, money in) are built from `MoneyReceipt`
  (`util/MoneyReceipt.kt`: the lines are `fields`, read by name through
  `{{placeholders}}`) and drawn by the bill designer like the sale bill (see
  "Other papers" below). They always go to the thermal printer as a picture, never
  as text: printers read non-ASCII bytes in their own code page and print junk,
  and ৳ and Bangla are non-ASCII. Don't bring the old ASCII text path back.
- Other papers: `receipt/DocKind` lists the papers the designer lays out (sale
  bill, advance receipt, due payment receipt, money in receipt, quotation). Each
  has its own saved design (`receipt_template_<kind>` via
  `SettingsPrefs.docTemplate`, so backups carry it; the sale bill keeps
  `receipt_template`), its own `{{placeholders}}` (`DocKind.placeholders`), its own
  starting layout, one block per line (`DocDefaults`), and its own sample data
  (`DocData.sample`; real data is `DocData.moneyReceipt` / `DocData.quotation`).
  A new `{{placeholder}}` for one of these goes in `DocKind` AND in `DocData`. A
  design saved for one paper never applies to another. Fonts are the system's
  (`ReceiptRenderer.paint`, nothing bundled): Bangla relies on the phone's Bangla
  font, and cursive/condensed/monospace may not have Bangla letters. The Style
  sheet covers the bill, so it shows the selected block drawn by the renderer
  (`BlockPreview`) and a sample line (`font_sample`). Monospace is a *Font*
  choice that overrides the typeface, so picking a typeface clears it (`withFamily`).
- Sale bills: the in-app receipt (`DesignedBill`, shown after checkout and from
  Sales history), thermal, PDF and the full-page A4 print (`BillOutput.printA4`)
  all come from the bill designer (`receipt/`), drawn by `ReceiptRenderer.draw`;
  the shared text is the same design as lines (`ReceiptRenderer.plainText`). The
  saved design is the `receipt_template` setting; with none saved the default is
  built from the old bill settings. Only the *Classic A4 invoice* (HTML, offered
  in the print dialog) keeps its own fixed layout. Money receipts and quotations
  have their own designs (owner asked on 20 Dec to edit every line of them). The screen shows what is for the till below the
  bill (due payments to reprint, returns, receive-due, void, "sourced from");
  none of that prints. An item's "sourced from" note must never reach the bill,
  the PDF, the text or the print.
- There is ONE quoting system: Quotations (`ui/quotations/`, cart quotation
  mode). The separate Quote calculator added on 22 Dec was removed on 23 Dec:
  the owner found it a needless second way to calculate and share. Don't add
  another. A product's weight and size details remain (`Product.specJson`, JSON,
  lengths in mm, `data/ProductSpec.kt`, edited in `ui/products/SpecEditor.kt`).
  Cart lines it made stay `measured`, so tapping the product doesn't add to them.
  Before building something new, read the screens that already do the job and
  ask the owner what is missing.
- Goods left in the shop (`Sale.pickupPending` / `pickedUpAt` / `pickedUpBy` /
  `pickupNote`, schema 16; states in `data/PickupState.kt`, tested): added after
  a customer came back months later with an already-settled bill and was given
  money. The status shows above the bill on screen and on the return screen; it
  is never printed. Only bills marked as left are tracked. Undoing a mark needs
  `VOID_SALES`.
- There is one bill designer, `ui/receipt/`. Its seven ready-made layouts and
  seven sample bills are in `receipt/ReceiptPresets.kt`. Every layout must
  print payments, change, refunded and the due amount: those lines hide
  themselves when they don't apply. Changes to the layout are stored only on
  Save (*Reset to default* is the exception, and asks first). The Fields
  sheet, the logo and the item-notes switch are settings and apply at once.
- The saved design is JSON (`ReceiptTemplate`, `BillElement`). Every field
  added to either needs a default that prints as before, or designs saved by
  older versions change on the owner's bills; `ReceiptTemplateTest` loads a
  first-version design, so keep it passing. A choice an older version doesn't
  know falls back to its default, but `BillElement.type` has none, so a design
  using a new block type won't load on an older app. A new `ElementType` needs
  a branch in every exhaustive `when` over it (`ReceiptRenderer.isHidden` and
  `draw`, `DesignerLabels.kt`); `heightFor` and `resize` have an `else`, check
  it fits.
- The items table follows the block's letter case, alignment (item names) and line
  spacing like a text block, and *Copy style / Paste style* (`BlockStyles` in
  `DesignRules.kt`, plain Kotlin, tested) moves a block's look, never its place,
  words, condition or lock. Moving a design to narrower paper brings a picture
  wider than the paper in to the side margins (`ReceiptTemplate.resizedTo`).
  The grid lines and the snapping share `GRID_STEP` (ReceiptCanvas.kt).
- Thermal printing goes through `ThermalPrint.send`, and taking a catalog through
  `CatalogApply`: both run on `BillTillApp.appScope`, because a screen's scope is
  cancelled when it is left or turned, which cut bills off half-way.
- Template units are printer dots: 58 mm paper is 384 wide, 80 mm is 576, 8
  dots to the millimetre. *Extra paper after the bill* (`feedMm`) is added by
  `ReceiptTemplate.printHeightDp` for the thermal bitmap only, not the PDF.
- A block's "print only when" (`showWhen`) is decided from `BillData.tags` by
  the plain-Kotlin rules in `receipt/DesignRules.kt` (a voided bill is neither
  paid nor due). A block that doesn't apply counts as hidden, like an empty
  field, so the blocks under it close up. Keep rules of this kind in plain
  Kotlin with unit tests.
- A new `{{placeholder}}` goes in `BillData.PLACEHOLDERS` (the text editor's
  chips) AND in the `values` map in `BillData.of`.
- My designs (`DesignLibrary`, at most 12) are the `receipt_saved_designs`
  setting, so a backup carries them. A design that comes from outside the
  designer, an imported file or one read back from that setting, goes through
  `ReceiptTemplate.sanitized()` first (it caps the number of blocks, the text
  and the sizes), and a file is read with a 1 MB limit. Design files are plain
  JSON; there is no network.
- Product labels (`ui/labels/`, `util/LabelPrint.kt`, rules in
  `data/LabelRules.kt`, tested) encode `Product.barcode`, which is what the Sell
  scanner looks up. A missing one is made and saved only after the owner agrees
  (`PosRepository.assignBarcodes`).
- The barcode block is Code 128 (`Code128Writer`): plain ASCII only, other
  text draws nothing rather than failing the bill.
- Show stored photos with `LocalProductImage`, which decodes them at the size
  they are shown (`ProductPhotos`). Decoding a camera photo in full takes about
  50 MB and can crash a cheap phone.
- A customer typed at checkout is saved with the bill (owner asked, 29 Dec;
  `data/CheckoutCustomer.kt`, tested; `PosRepository.rememberCustomer`, inside
  the sale's transaction). Matching is `CustomerMerge`'s: phone first, then
  name; a blank phone is filled, nothing written is changed, and a name shared
  by several customers with no number typed links nobody. Only checkout does
  this, not quotations or held orders.
- Held orders remember their customer via `customerId` (since v7), like
  quotations, so they can be searched by phone; an older held order or a
  free-typed name has no phone to search.
- Stock-count correction (Inventory → *Count*) sets the counted quantity and
  logs the difference as an `Adjustment` stock movement, behind the
  `ADJUST_STOCK` permission (separate from `RESTOCK`, since a lower count can
  hide missing stock).
- English/Bangla: no user-visible text is written in Kotlin. Add it to both
  `res/values/strings.xml` and `res/values-bn/strings.xml` and read it with
  `str()` (screens) or `docStr()` (anything a customer is handed). Don't keep
  their result in a top-level or `object` `val`, or it stays in the old
  language. Stored values ("Cash", stock reasons, order status, roles) stay
  English and are translated only on display (`i18n/StoredText.kt`). Don't
  call `Locale.setDefault`: digits must stay 0-9. Read typed numbers with
  `toAmountOrNull()`, which accepts Bangla digits. In `strings.xml` write an
  apostrophe as `\'` and give a string with an argument `%1$s`, or aapt fails
  the build.
- Keep the README "Features" and "What's not included" sections in step with any
  feature change. The README's License section is the owner's own wording —
  leave it alone.
- The app is called **Bill Till** (renamed from OpenPOS on 24 Dec, hidden names
  and signing key included, while the owner said nobody was using it). It can't
  install over an OpenPOS build. `BackupManager` still reads `openpos-backup.json`
  so an old backup imports; keep that. The GitHub repo is `mafie882/Bill-Till`.
