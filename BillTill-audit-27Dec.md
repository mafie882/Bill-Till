# Bill Till audit, 27 Dec 2026: what is already covered

Repo `mafie882/Bill-Till`, `master` at `535e633`. No app code was changed.
Nothing here was run on a real phone.

How to use: attach this file to a new chat and say which part to work on.
Don't repeat the work in sections 3 and 4 unless the code has changed since `535e633`.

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

### Not confirmed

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

- Bill designer screen and bill renderer: not read line by line.
- Printing: the Bluetooth, thermal, ESC/POS and A4 code was only skimmed. Label
  printing, money receipts and amount in words were not read.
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
