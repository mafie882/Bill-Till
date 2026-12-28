# Bill Till audit, 27 Dec 2026: what is already covered

Repo `mafie882/Bill-Till`, `master` at `535e633`. No app code was changed.
Nothing here was run on a real phone.

How to use: attach this file to a new chat and say which part to work on.
Don't repeat the work in sections 3, 4 and 8 unless the code has changed since `535e633`.
`master` is now `3a2152e`; its app code is what was tested in section 8.

## 1. Test runs

- Existing emulator tests on `master` (Android 11): passed (run 52035801568).
  Unit tests and release build on `master`: passed.
- Branch `test/emulator-bug-hunt` (`4c28ed9`, not merged): 28 tests each on
  Android 7, 11 and 14. 20 passed, 8 failed, the same on all three (run 52088701329).
- New test files: `CartBugTest`, `ScreenBugTest`, `DeviceTest`, `TourTest`, `TestShop`.
  The branch also changes `emulator.yml` (three Android versions) and
  `app/build.gradle.kts` (test-only Room library and schema files).
- These tests wipe the app's database. Never run them on the shop's phone.

## 2. Open bugs

Paths are under `app/src/main/java/com/billtill/app/`.

### Reproduced on the emulator

"Screen" means the test tapped through the app. "Logic" means the test called the
cart code directly, without tapping through the screens.

| # | Bug | Where | How tested |
|---|-----|-------|------------|
| 1 | PIN lock on: an admin deletes their own account, a cashier logs in and lands on the Staff screen | `ui/navigation/NavGraph.kt` | Screen |
| 2 | Resuming a held order during an exchange keeps the return credit | `resumeHeldOrder`, `ui/cart/CartViewModel.kt` | Logic |
| 3 | Adding a product again merges it into its "sourced from another shop" line | `addProduct`, same file | Logic |
| 4 | Extra charges stay after the last cart line is removed | `onCartEmptied`, same file | Logic |
| 5 | A cashier with the money permission is offered "Delete record" on Money in | `ui/money/MoneyScreen.kt` | Screen |
| 6 | Turning the phone loses the new customer form | `ui/customers/CustomerListScreen.kt` | Screen |
| 7 | Turning the phone loses a typed category name | `ui/categories/CategoryScreen.kt` | Screen |
| 8 | Turning the phone closes the receive-payment dialog | `ui/sales/CreditSalesScreen.kt` | Screen |

Bug 5 needs the owner's decision: `CLAUDE.md` limits deleting to admins only for
borrowed money and advance orders.

### Found by reading the code only

- The bill designer has the same missing admin check as bug 1.
- Loading a quotation during an exchange looks to have the same problem as bug 2.
- "Delete record" under Borrow > Items from outside is not limited to admins either.
- Paying in full by a non-cash method with no payment charge ignores "Amount received"
  (`ui/cart/CheckoutScreen.kt`).

### Not confirmed (all four since checked: see section 8)

- A fast double tap might save twice: Finish return, Hold, Save quotation, Add outside item.
- A partly paid outside item marked "Gave item back" might drop the money paid out of profit.
- Voiding a due bill with a charged due payment: the "give back" figure leaves out the charge.
- A very large stored outlet day file might still crash the Outlets screen.

## 3. Passed on the emulator (Android 7, 11, 14)

- Cash sale, stock deduction, a split payment with a bank charge, a discount bigger
  than the bill, discount not carried to the next sale, typing quantities.
- A due sale, then a payment, then voiding it: stock and payments stay straight.
- A second return of an already returned item is refused.
- Database upgrades from versions 14, 15, 16, 17 and 18 to 19.
- Backup and restore, with and without a password (test data: products, a customer,
  a bill and a due payment).
- Every ready-made bill layout and sample on 58 and 80 mm, and the other papers'
  default layouts, draw for thermal and PDF.
- Labels, Excel, Word and password zip files can be built.
- English and Bangla: the Sell menu screens, the bottom tabs, customers, staff and the
  bill designer open and survive a screen restart without crashing.
- Each bill typeface draws differently; the look and theme options work.

The drawing and file tests check that output is produced, not that it is correct.

## 4. Reviewed by reading the code

- **Sales and money:** repository, database queries, money sums, cart, checkout, held
  orders, quotations, receipts, returns, voids, due, advance and Money screens.
  No new problems beyond those in section 2.
- **Data safety and shops:** database migrations, backup and restore, settings, PIN and
  recovery code, outlet files, catalog, shops. No data-loss bug found.

## 5. Not fully covered

- Bills, receipts, labels, printing and the designer: since reviewed, see section 7.
- Product screens, inventory, labels, expenses, themes, Bangla wording: spot checks
  at most.
- Sales history, Reports screen layout and export writing, expense saving, the held
  orders view model: not read closely.
- Not run on the emulator: outlet and catalog file exchange, the Outlets screen, large
  text on every screen, camera scanning, Android's print dialog, a Bluetooth printer.

## 6. The older `BillTill-audit.md`

- Fixed: B1 (mostly), B2, B3, B4, B6, B7, B10, B11, F1 to F7, F9.
- B5: handled by checking invoice numbers are unused (no unique index, on purpose).
- B8: the unused functions searched for are gone.
- B9: day files now use the backup's reader; catalogs still use plain Gson, with
  nullable, cleaned fields.
- F8: partly open (see "Not confirmed").
- A1 to A3 (branches, repo size, CI notes): not checked this time.

## 7. Bills, receipts, labels and the designer (second pass, 27 Dec)

Read line by line: `receipt/`, `ui/receipt/`, `util/A4Printer`, `BtPrinter`, `EscPos`,
`ThermalPrint`, `LabelPrint`, `MoneyReceipt` and `NumberToWords`. No app code was changed.

Branch `test/receipt-bugs` (from `test/emulator-bug-hunt` plus `master`, not merged) adds
`ReceiptContentTest` and `DesignerTurnTest`. Run 52125950434: 41 tests each on Android 7,
11 and 14, the same 15 failures on all three: the 8 in section 2 and the 7 below.

### Reproduced on the emulator

These tests call the code that builds the bill and read its text or layout. They do not
tap through the screens, so the "Steps" were not performed by hand.

| # | Bug | Steps | Where |
|---|-----|-------|-------|
| R1 | A return that only lowers the due prints "Refunded", though no money was handed back. A bill of 1000 with 400 paid, 500 returned, shows "Due cleared by return -500" and also "Refunded -500" | Sell on due, return an item worth less than the due, look at the bill | `receipt/BillData.kt:147`; `data/repository/PosRepository.kt:858` adds the whole credit to `refundedAmount` |
| R2 | A due-payment receipt reprinted for a voided bill has no VOID mark and reads as a good receipt | Sell on due, take a payment, void the bill, tap the payment under the bill | `util/MoneyReceipt.kt:131-160` |
| R3 | A cancelled advance order's receipt still prints "Balance to pay" | Cancel an order that has an estimate, then tap its print icon on Money > Advance | `util/MoneyReceipt.kt:103` |
| R4 | A fulfilled advance order's receipt still prints "Balance to pay" | Same, with an order marked fulfilled | same line |
| R5 | A voided bill prints with no VOID mark if the design has no items table and no payment status line | In the designer pick Compact, delete the items table, save, void a bill, print it | `receipt/ReceiptRenderer.kt:88` and `:347-351` (VOID is drawn only by the table) |
| R6 | 58 mm paper with Large bill text: a total of 1,234,567.00 wraps onto a second line | Set bill text size to Large, make a bill of that amount on the default design | `receipt/ReceiptRenderer.kt:254` (the amount gets at most 65% of the width) |
| R7 | A long bill printed on A4 shrinks to fit one page: with 60 items the item text is about 5.3 pt | Print a 60-line bill, "Full page (A4)" | `receipt/BillOutput.kt:117`, `:161-167` |

R7: the test repeats the print adapter's sum (the adapter itself is private) with the whole
842 pt page as usable height, so a real print is no bigger. The 6 pt limit in the test is
a judgement. Shrinking is on purpose in the code; whether to add pages is the owner's call.
R5 needs an unusual design.

### Found by reading the code only

- The "Refunded" line of R1 also covers credit used in an exchange, and the Classic A4
  invoice prints it the same way (`ui/sales/ReceiptScreen.kt:575`).
- An advance receipt never shows that the money was given back (`util/MoneyReceipt.kt:79-112`).
- Turning the phone should close the money receipt window, including the one that opens
  after saving a payment or an advance (plain `remember`: `ui/sales/ReceiptScreen.kt:73`,
  `ui/sales/CreditSalesScreen.kt:58` and `:402`).
- Turning the phone closes the "delete this saved design?" question
  (`ui/receipt/PageAndDesignSheets.kt:153`). Nothing is lost.
- The footer cannot be left empty: clearing it prints the default thank-you line
  (`data/SettingsPrefs.kt:277-280`). This may be intended.

### Passed on the emulator (Android 7, 11, 14)

- All seven layouts on 58 and 80 mm: the text holds the total, paid, change, refunded and
  due amounts, and the thermal picture is 384 or 576 dots wide.
- A first-version saved design loads on 58 and 80 mm and prints the total, paid, due,
  item and additional information.
- Amount in words (zero, lakh, crore, paisa) and a Bangla bill's total, due and words.
- A large DUE amount with Large text stays on one line.
- A long Bangla product name on a 58 mm barcode label stays out of the bars.
- In the designer, turning the phone keeps an unsaved layout and the reset question.

### Not tested

- A real Bluetooth printer (connection, ESC/POS output on paper, cutting, feed).
- Android's print dialog, saving or sharing the PDF, and scanning a printed code.
- How bills look: layouts were checked by their text and sizes, not by eye.
- Labels on A4 pages, QR labels, and the Bangla name against a QR code.
- The designer: dragging, resizing, the block sheets, import and export, and turning the
  phone while the text editor is open.
- The Classic A4 invoice (outside this pass except for the line noted above).

## 8. Products, stock, expenses, reports, shop files (third pass, 28 Dec)

No app code was changed. Nothing was run on a real phone.

Branch `test/screens-shops-bugs` (from `test/emulator-bug-hunt`, not merged) adds `Finger`,
`TapBugTest`, `ScreensBugTest`, `ExchangeTest` and `BigDayFileTest`, and changes
`emulator.yml`. Runs 52221766346 (first) and 52223028260 (second, with screenshots), on
Android 7, 11 and 14. Both runs show as failed because the tests that found bugs fail.
Paths are under `app/src/main/java/com/billtill/app/`.

### The four unconfirmed points

1. **Double tap: nothing saved twice.** Real touches 0, 60 and 150 ms apart on Finish
   return, Hold, Save quotation, Add outside item (also Restock) each saved once.
   Finish return was tested on Android 11 and 14 only: on Android 7 the test never got
   the confirm box open. A second tap on "Save quotation" can land on the Money tab,
   because the screen has already changed; nothing is saved twice.
   `saveAsQuotation` and `holdCurrentOrder` (`ui/cart/CartViewModel.kt:387`, `:462`)
   have no "already saving" guard (read in the code; real taps did not trigger it).
2. **Outside item: confirmed, the paid money drops out.** See C1.
3. **Void with a charge: confirmed, the charge is left out.** See C2.
4. **Large day file: confirmed, it can crash, but only with far larger files than a shop
   would make.** See S8.

### Bugs reproduced on the emulator

| # | Bug | Steps | Where |
|---|-----|-------|-------|
| S1 | **An expense can't be saved with the phone sideways**: the screen doesn't scroll, and Save gets no height. The Amount box is barely visible | Money > Expenses > +, fill it in, turn the phone, tap Save: nothing is saved | `ui/expenses/ExpenseEditScreen.kt:92` (`Column` without scrolling) |
| S2 | The same upright, with the largest text and a long note | Settings > Appearance > text "Larger", add an expense with a 10-line note | same line |
| S3 | **Reports > Top products shows no amount for a long product name** (normal text size) | Sell a product with a name of about 60 letters, open Reports, scroll down | `ui/reports/ReportsScreen.kt:350` (the name has no `weight`, so it takes the whole row) |
| S4 | **Bangla digits find nothing** on Sell (barcode) and Customers (phone). README says search fields understand them | Save barcode 8941100, type ৮৯৪১১০০ in the Sell search. Same with a phone on Customers | `ui/products/ProductViewModel.kt:35-43`; `ui/customers/CustomerListScreen.kt:36-45` |
| S5 | A large amount opens as `1.5E7` in the edit box | Save an expense of 15000000, tap it | `ui/expenses/ExpenseEditScreen.kt:41` (`toString()`) |
| S6 | The product screen accepts a stock count of -5. The Count dialog refuses below 0 | Long-press a product, set "Stock on hand" to -5, save | `ui/products/ProductForm.kt:13` |
| S7 | With text "Larger", bottom tab names break in the middle: "Inventor/y", and in Bangla "টাকাপয়/সা" (seen in screenshots) | Set text "Larger", look at the bottom bar | `ui/navigation/NavGraph.kt:129` |
| S8 | **Outlets screen crashes (out of memory)** on very large day files | 7 files of 22 MB (26,903 three-line bills each) for one outlet, choose "7 days". Crashed on Android 11 and 14 (192 MB app memory); Android 7 (512 MB) took 9 s and survived | `ui/outlets/OutletsViewModel.kt:155` catches `Exception`, not `OutOfMemoryError`; `:174` holds every file of the period at once |

For S8: each 22 MB file imports without complaint. 30 files of 1,000 bills a day (1.1 MB
each) opened in 1.5 to 3.3 s. The screen starts on "Today", so it opens again afterwards.

### Business choices: proved, the owner decides

| # | What happens | Steps | Where |
|---|--------------|-------|-------|
| C1 | Outside item sold at 100, to pay 80, 30 paid, then "Gave item back". The cost goes from 80 to our own 50 and gross profit from 20 to 50. The 30 is in no figure, not even expenses | As described, our own cost price 50. The button also has no confirmation and no undo | `data/repository/PosRepository.kt:591`, `ui/money/BorrowTab.kt:233` |
| C2 | Due bill of 100, then 60 paid by bKash with a charge of 2. Void says "give back 60", not 62. A charge paid at checkout IS included in the give-back | Money > Due > receive, then void the bill | `ui/sales/VoidSale.kt:95` (`DuePayment.charge` is not added) |

### Found by reading the code only

- Add outside item: an amount that can't be read (say `1.2.3`) is saved as 0 without a
  word, against the money rule in `CLAUDE.md` (`ui/money/BorrowTab.kt:316`).
- Label printing search has the same Bangla-digit gap as S4 (`ui/labels/LabelsScreen.kt:48`).
- Restock with an unreadable quantity does nothing and says nothing
  (`ui/inventory/InventoryScreen.kt:154`). Save expense with no amount or category does
  the same (`ui/expenses/ExpenseEditScreen.kt:145`).
- A cashier with no permissions can open Settings > Manage customers and edit a customer
  (`ui/settings/SettingsScreen.kt:469`). The app's own text says they can "pick or add".
- Report export does not remove control characters that XML forbids, so one in a customer
  name could damage the file (`util/ReportExport.kt:33`).

### Passed

- File exchange between main shop and outlet, on Android 7, 11 and 14, as two databases
  on one emulator with real files: first catalog; outlet sale; the same day file twice;
  a catalog while outlet sales were unsent; a void, restock, count correction and return
  at the outlet; an older day file after a newer one; an outlet-only product. Stock was
  right at every step and the outlet's sales and returns matched.
- Saving an expense upright at normal size, and its double-tap guard (code).
- Sales history: read, no bug found. Reports sums and export columns: read, no bug found.
- `strings.xml`: no Bangla string is missing, none extra, placeholders match. The Bangla
  wording was read through and no mistake was found by me.
- Themes, appearance settings, `AndroidManifest.xml`: read, no bug found.
- Money tabs, label switches and Inventory rows with large text look right. My tests
  first flagged the tabs and switches as cut off; the screenshots show they are not.

### Not tested

- A real phone, camera scanning, a printer, Android's file picker and print dialog.
  So the report export was not saved or opened, and files were not moved between two
  phones: import was called with the file directly.
- Sales history and the Reports export on the emulator.
- Photos (picking, replacing, very large pictures), held orders screens, the date pickers
  in landscape.
- Large text on screens other than those named above.
- A cheap phone's memory: S8's limits come from emulators only.
