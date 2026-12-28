# Bill Till Audit & Handoff (`mafie882/Bill-Till`)

**Baseline:** `master` at `3a2152e` (earlier passes at `535e633`). No app code changed; nothing tested on a real phone.  
**Usage:** Read only the sections needed for your task. Do not re-audit **Passed** or **Reviewed** areas unless files changed after `3a2152e`.  
**Warning:** Emulator tests wipe the app database—never run on a production/shop phone.

---

## 1. Test Branches & CI Status (Android 7 / API 24, 11 / API 30, 14 / API 34)

| Branch | Commit / Run | Scope & Status |
| :--- | :--- | :--- |
| `master` | `535e633` → `3a2152e` | Existing emulator tests (API 30, run `52035801568`), unit tests, and release build **passed**. |
| `test/emulator-bug-hunt` | `4c28ed9` (run `52088701329`) | Unmerged. Adds `CartBugTest`, `ScreenBugTest`, `DeviceTest`, `TourTest`, `TestShop`. **20 passed, 8 failed** (Bugs `1–8`). |
| `test/receipt-bugs` | Run `52125950434` | Unmerged (from `test/emulator-bug-hunt` + `master`). Adds `ReceiptContentTest`, `DesignerTurnTest`. **26 passed, 15 failed** (`1–8` + `R1–R7`). |
| `test/screens-shops-bugs` | Runs `52221766346`, `52223028260` | Unmerged (from `test/emulator-bug-hunt`). Adds `Finger`, `TapBugTest`, `ScreensBugTest`, `ExchangeTest`, `BigDayFileTest`. Reproduces `S1–S8`, `C1–C2`. |

*Note: Only emulator workflows were triggered on test branches (no APKs published).*

---

## 2. Owner Decisions Needed Before Fixing

1. **Admin-only deletes (`Bug 5` / Borrow):** Confirm whether "Delete record" on **Money in** (`ui/money/MoneyScreen.kt`) and **Borrow > Items from outside** should be restricted to admins only (matching `CLAUDE.md` rules for borrowed money and advance orders).
2. **Outside item return (`C1`):** When a partly paid outside item (e.g., sell 100, payable 80, paid 30) is marked **"Gave item back"**, cost reverts to own cost (50) and profit jumps from 20 to 50, dropping the 30 paid from all totals/expenses. Should paid money stay recorded as a cost, or is the other shop expected to refund it? (Also needs a confirm dialog / undo).
3. **Voiding due payments with charges (`C2`):** Voiding a bill refunds checkout payment charges, but `ui/sales/VoidSale.kt:95` excludes `DuePayment.charge` (e.g., 60 paid + 2 bKash charge says "give back 60"). Should due-payment charges be refunded on void?
4. **Cashier customer edits:** A cashier with no permissions can edit customers via `Settings > Manage customers` (`ui/settings/SettingsScreen.kt:469`), though UI copy says "pick or add". Restrict editing to permitted roles?
5. **A4 multi-page pagination (`R7`):** A 60-line bill shrinks to ~5.3 pt to fit 1 A4 page (`receipt/BillOutput.kt:117, 161-167`). Keep single-page auto-shrink or paginate?

---

## 3. Open Bugs (Reproduced on Emulator)

All paths under `app/src/main/java/com/billtill/app/`.

### High Priority (Auth, Cart, Financial & Receipt Accuracy)

| ID | Summary | Location | Test Method |
| :--- | :--- | :--- | :--- |
| **1** | **Cashier reaches Staff screen:** With PIN lock on, admin deletes own account → cashier logs in → lands on Staff screen and can edit accounts. | `ui/navigation/NavGraph.kt` | Screen |
| **2** | **Exchange credit leaks to held order:** Start exchange for Customer A, resume Customer B's held order → A's return credit stays on B's cart. | `resumeHeldOrder` (`ui/cart/CartViewModel.kt`) | Logic |
| **3** | **Borrowed & own stock merge:** Mark cart line "sourced from another shop", add same product again → merges into borrowed line. | `addProduct` (`ui/cart/CartViewModel.kt`) | Logic |
| **4** | **Delivery/extra charge persists:** Add extra charge, delete last cart line via bin icon → charge stays on next sale. | `onCartEmptied` (`ui/cart/CartViewModel.kt`) | Logic |
| **R1** | **False "Refunded" on due reduction:** Return on a due bill worth less than due prints both "Due cleared by return" and "Refunded" though no cash was returned. | `receipt/BillData.kt:147`, `data/repository/PosRepository.kt:858` | Logic |
| **R2** | **Voided bill due-payment receipt lacks VOID:** Reprinting a due-payment receipt on a voided bill omits the VOID watermark. | `util/MoneyReceipt.kt:131-160` | Logic |
| **R3** | **Cancelled advance receipt shows balance:** Printing a cancelled advance order with an estimate still prints "Balance to pay". | `util/MoneyReceipt.kt:103` | Logic |
| **R4** | **Fulfilled advance receipt shows balance:** Same as R3 when order is marked fulfilled. | `util/MoneyReceipt.kt:103` | Logic |

### UI, Layout, Search & Stability

| ID | Summary | Location | Test Method |
| :--- | :--- | :--- | :--- |
| **5** | Cashier with money permission sees "Delete record" on Money in *(pending Decision 1)*. | `ui/money/MoneyScreen.kt` | Screen |
| **6** | Screen rotation loses unsaved New Customer form inputs. | `ui/customers/CustomerListScreen.kt` | Screen |
| **7** | Screen rotation loses typed Category name. | `ui/categories/CategoryScreen.kt` | Screen |
| **8** | Screen rotation closes Receive Payment dialog. | `ui/sales/CreditSalesScreen.kt` | Screen |
| **R5** | Voided bill omits VOID mark if custom design removes both items table and payment status line. | `receipt/ReceiptRenderer.kt:88, 347-351` | Logic |
| **R6** | 58 mm paper + Large text wraps `1,234,567.00` total onto 2 lines (amount capped at 65% width). | `receipt/ReceiptRenderer.kt:254` | Logic |
| **R7** | 60-line bill on A4 shrinks item font to ~5.3 pt *(pending Decision 5)*. | `receipt/BillOutput.kt:117, 161-167` | Logic |
| **S1** | **Expense unsavable in landscape:** Screen lacks vertical scroll; Save button gets 0 height. | `ui/expenses/ExpenseEditScreen.kt:92` | Screen |
| **S2** | **Expense unsavable in portrait with "Larger" text + 10-line note:** Same missing scroll issue. | `ui/expenses/ExpenseEditScreen.kt:92` | Screen |
| **S3** | **Top products hides amount:** ~60-char product name has no `weight` and pushes amount off-row at normal text size. | `ui/reports/ReportsScreen.kt:350` | Screen |
| **S4** | **Bangla digits fail in search:** Typing `৮৯৪১১০০` finds nothing in Sell (barcode) or Customers (phone). | `ui/products/ProductViewModel.kt:35-43`, `ui/customers/CustomerListScreen.kt:36-45` | Screen |
| **S5** | Large expense (`15000000`) renders in scientific notation (`1.5E7`) when reopened for edit. | `ui/expenses/ExpenseEditScreen.kt:41` (`toString()`) | Screen |
| **S6** | Product edit form saves negative stock (`-5`), whereas Count dialog blocks `< 0`. | `ui/products/ProductForm.kt:13` | Screen |
| **S7** | "Larger" text breaks bottom nav labels mid-word (`Inventor/y`, `টাকাপয়/সা`). | `ui/navigation/NavGraph.kt:129` | Screen |
| **S8** | **Outlets OOM crash on extreme files:** Loading 7 × 22 MB day files (26,903 bills each) crashes API 30/34 (192 MB heap). Normal heavy load (30 × 1.1 MB files, 1,000 bills/day) loads in 1.5–3.3 s. | `ui/outlets/OutletsViewModel.kt:155, 174` (catches `Exception`, not `OutOfMemoryError`; loads all files into RAM at once) | Logic |

---

## 4. Code-Review Findings (Not Yet Emulator-Tested)

* **Auth & Cart:**
  * Bill designer lacks the same admin check as Bug `1`.
  * Loading a quotation during an exchange likely leaks return credit like Bug `2`.
  * Non-cash full payment without a payment charge ignores `"Amount received"` (typing `500` on a `1000` bill saves as fully paid) (`ui/cart/CheckoutScreen.kt`).
  * `saveAsQuotation` and `holdCurrentOrder` (`ui/cart/CartViewModel.kt:387, 462`) lack an in-flight/double-tap guard (real taps up to 150 ms apart did not duplicate saves, though a second tap on "Save quotation" can hit the Money tab after navigation).
* **Receipts & Rotation:**
  * Classic A4 invoice shares the false "Refunded" bug (`R1`) for exchange credits (`ui/sales/ReceiptScreen.kt:575`).
  * Advance receipt never indicates refunded money (`util/MoneyReceipt.kt:79-112`).
  * Screen rotation closes money receipt dialogs (`ui/sales/ReceiptScreen.kt:73`, `ui/sales/CreditSalesScreen.kt:58, 402`) and the "delete saved design?" prompt (`ui/receipt/PageAndDesignSheets.kt:153`).
  * Clearing receipt footer falls back to default thank-you text (`data/SettingsPrefs.kt:277-280`).
* **Input Validation & Exports:**
  * Label search misses Bangla digits like `S4` (`ui/labels/LabelsScreen.kt:48`).
  * Invalid number input (e.g., `1.2.3`) silently saves as `0` in Add outside item (`ui/money/BorrowTab.kt:316`), or silently no-ops in Restock (`ui/inventory/InventoryScreen.kt:154`) and Save expense (`ui/expenses/ExpenseEditScreen.kt:145`).
  * XML report export does not strip illegal control characters from customer names (`util/ReportExport.kt:33`).

---

## 5. Already Verified (Skip Re-Testing)

* **Passed on Emulator (API 24, 30, 34):**
  * Cash sales, stock deduction, split payments with bank charges, discounts > bill total, discount reset on next sale, manual quantity entry.
  * Due sale → payment → void (stock and ledger remain consistent); duplicate return of already-returned item blocked; double-taps (0/60/150 ms) on Finish return (API 30/34), Hold, Save quotation, Add outside item, and Restock do not duplicate records.
  * Room DB migrations `14–18 → 19`; encrypted & unencrypted backup/restore.
  * Main shop ↔ outlet file exchange (initial catalog, duplicate day files, catalog updates with unsent sales, voids/restocks/counts/returns at outlet, out-of-order day files, outlet-only products).
  * Thermal (58/80 mm) & PDF rendering across all 7 layouts + v1 saved designs, Bangla bills/words, barcode label wrapping, designer rotation with unsaved layout, Excel/Word/encrypted-zip generation.
* **Code-Audited Clean:** Repository queries, money sums, backup/restore, PIN/recovery, sales history, report math, `strings.xml` (English/Bangla parity), themes, `AndroidManifest.xml`.
* **Prior `BillTill-audit.md` Status:** Fixed `B1–B4, B6, B7, B10, B11, F1–F7, F9`. `B5` (invoice uniqueness checked in code), `B8` (dead code removed), `B9` (day files use safe reader; catalog uses nullable Gson). `F8` resolved via double-tap tests.

---

## 6. Remaining Coverage Gaps (Real Hardware / Manual)

* Real Android device testing (low-RAM devices, camera barcode scanning, Android print dialog, system file picker/SAF, PDF sharing).
* Physical Bluetooth thermal printer (connection, ESC/POS bytes, paper feed/cut, visual layout check).
* A4/QR label printing, bill designer drag/resize/import/export and rotation with text editor open, Classic A4 invoice full pass, held orders screen, landscape date pickers, photo picking/large images.