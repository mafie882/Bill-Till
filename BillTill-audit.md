# Bill Till repo audit — 19 Dec 2026

Based on `master` at commit 7cfbe47. Everything below was checked by reading the code; nothing was compiled or run on a device, and nothing in the repo was changed.

How to use this file: start a new chat, attach this file, and say "do job J2" (or whichever). One job per chat.

## Verdict in one paragraph

The core is in good shape. Schema migrations 5→14 are complete and match the entities; sale, return, void and restore all run in transactions; Reports and Outlets use the same figures; English and Bangla strings match (the 12 keys that look missing are all `translatable="false"`); number formatting always uses an explicit locale; there are no TODO/FIXME markers and every `!!` is guarded. What needs work is mostly housekeeping (30 stale branches, a repo that has grown to about 1 GB) plus one real usability problem (typed form data lost on rotation) and a few small consistency gaps.

---

## A. Repo housekeeping

### A1. Stale branches — 30 branches besides `master`
Checked against GitHub (`compare master...branch`):

- 28 are fully merged into `master` (ahead 0): admin-pin-recovery, bill-designer, bill-designer-upgrade, claude-md-notes, due-payments-receipts-backup-history, export-title-period, favourite-products, feature/search-and-duplicate, fix/bill-designer-presets, fix/data-safety-and-refunds, fix/export-saved-message, fix/google-backup-off, fix/photo-memory, fix/printing-and-old-backups, fix/sales-chart-dates, fix/small-bugs, fix/thermal-receipt-taka, full-backup, held-customer-search-reports-refresh, main-to-outlets, money-tab, move-favourite-into-product, multi-language, outlets-day-files, return-exchange, returns-in-reports, staff-permissions, stock-count-correction, void-sale-v12. Safe to delete.
- `fix/reports-card-and-export` — 5 commits master lacks, but they are two APK commits and workflow version bumps that `master` already has in newer form (checkout@v7, setup-java@v5, upload-artifact@v7). Obsolete.
- `void-sale` — 2 commits master lacks (11 files). CLAUDE.md says "never merge": it claims schema version 7 with a different schema. Superseded by `void-sale-v12`, which is merged. Deleting it removes the hazard.

Suggestion: delete all 30, and turn on GitHub's "Automatically delete head branches" setting so it doesn't build up again. No tags or releases exist. Needs the owner's go-ahead before deleting.

### A2. Repo size is about 1 GB
GitHub reports 1,017,185 KB. Cause: every CI build commits an ~18.7 MB `dist/Bill Till-debug.apk` back into git, so each build adds a full APK to history. Clones through the sandbox proxy are slow and can fail.
Options (owner decision, because CLAUDE.md's workflow depends on `dist/`): publish the APK as a GitHub Release asset or keep it on a single-commit branch that is force-pushed each time, instead of on every branch. Do not rewrite history without the owner's agreement.

### A3. CI notes
- The `build` job runs on every push to every branch and commits the APK; the `test` job never blocks the build (by design, per CLAUDE.md).
- Only debug builds are ever made: the shop runs a debuggable APK signed with a committed key and password (documented and intentional). Worth knowing that anyone with that key can sign an update that installs over the owner's app.
- Unit tests exist for only three areas (see J5).

---

## B. Code findings (each verified in the code)

### B1. [MEDIUM] Typed form data is lost when the phone is rotated
`MainActivity` has no `configChanges` and no fixed orientation, so turning the phone restarts the screen. Most form fields use `remember { mutableStateOf(..) }`, not `rememberSaveable`.
- `ui/products/ProductEditScreen.kt:62-94` — about 15 fields, zero saveable.
- Same pattern in CartScreen (14), CreditSalesScreen (15), MoneyInTab (13), ReturnScreen (12), ReceiptScreen (12), CatalogSettings (11), BorrowTab, ShopsSettings, StaffListScreen, MoneyReceiptUi, InventoryScreen.
- Worse on cheap phones: opening the gallery or camera for a product photo can make Android restart the app in the background, and the half-typed product is gone when the photo comes back.
Fix options: `rememberSaveable` for plain text/number/boolean inputs, or lock to portrait with one manifest line (ask the owner; tablets may want landscape).

### B2. [MEDIUM-LOW] `payTowardPayable` writes from a stale copy
`data/repository/PosRepository.kt:765-773` computes the new paid amount from the `Payable` object passed in, not from a fresh read inside a transaction. Every sibling (`receiveDuePayment`, `payBorrowedItem`, `setBorrowedAmount`) re-reads inside `withTransaction`. If two payments are made from the same stale list item (or a double tap), the second overwrites the first and a payment is lost.
Fix: read the row by id inside `db.withTransaction`, like `payBorrowedItem`. Same pattern, lower risk: `updateAdvanceOrderStatus` (line 782) copies a stale order.

### B3. [LOW] `restock` is not atomic
`PosRepository.kt:160-172` updates the stock count and writes the stock-history row as two separate statements. If the app is killed between them, stock changes with no history entry. `adjustStock`, `completeSale`, `voidSale` and returns are all in transactions; wrap this in `db.withTransaction` too.

### B4. [LOW] Opening stock is not logged to stock history
A new product's opening stock (`PosRepository.kt:77`) and "copy stock" on a duplicate (`:137`) set `stockQty` without a `StockMovement`, so the history tab can't account for those units. Check with the owner whether that is intended; also check how it interacts with shared stock between shops (movements are what travel in outlet day files).

### B5. [LOW] No unique index on `Sale.invoiceNo`
`Entities.kt:68-71` indexes only `customerId` and `staffId`. Invoice numbers are `prefix-count+1-random(100..999)` (`PosRepository.kt:336-340`). Borrowed items link to bills by invoice number alone, and `BORROWED_FROM_BILLS_SQL` assumes it is unique. A duplicate is very unlikely (needs the same count after restoring an older backup AND the same 3-digit suffix, roughly 1 in 900 per reused count) but nothing would catch it. Adding a unique index needs a new schema version + migration, so weigh it carefully against CLAUDE.md's data-safety rules.

### B6. [LOW, latent] Counter-based numbers
`ADV-` numbers use `advanceOrderDao().getAll().size + 1` (`ui/sales/CreditSalesScreen.kt:422-424`); `PAY-` receipt numbers use `duePaymentDao().count() + 1` (`PosRepository.kt:394`). Nothing in the app deletes these rows today (`deleteAdvanceOrder` has no callers), so they cannot collide now. They would the day a delete is added. Cheap insurance: use highest existing number + 1, or add a random suffix as invoices do.
(Correction: in my first reply I called the advance-order case "real". It is latent only.)

### B7. [LOW, owner question] Some entries can never be deleted
Repository functions `deleteAdvanceOrder`, `deletePayable`, `deleteExpenseCategory` exist, but no screen calls them. A mistyped borrowed-money entry, advance order or expense category stays forever. Ask the owner whether that is wanted (it protects the books) or whether a delete-with-confirmation should be added.

### B8. [LOW] Dead code
Unused (no callers): `allCategories`, `allCustomers`, `allExpenseCategories`, `allExpenses`, `allSaleItems`, `getQuotation`, `observeActiveProducts` (and `ProductDao.observeActive`), `StockMovementDao.observeForProduct`, `duePaymentsBetween` (and `DuePaymentDao.getBetween`), plus the three delete functions in B7.
`DuePaymentDao.getBetween` is a trap: unlike `getCounted`, it does not exclude voided bills. Remove it, or make it exclude them, before anyone uses it.

### B9. [LOW, unverified lead] Plain `Gson()` for outlet and catalog files
CLAUDE.md says entities that go through Gson must use `BackupJson.create()` so missing non-null fields get their defaults. The backup does, but `OutletStore.kt:30`, `CatalogFile.kt:99` and `OutletDayBuilder.kt:13` use a plain `Gson()`. `ShopFigures` guards with `orEmpty()`, so crash risk looks low, but a day file from an older outlet missing a field like `SaleItem.unit` should be tested.

### B10. [LOW] `exportSchema = false`
`AppDatabase.kt:34`. Room does not write schema JSON files, so nothing in the repo records what each version's tables look like, and migrations can only be checked by hand (done in this audit: they match). Turning it on (with a schema location in gradle) and committing the JSON files would make future schema changes visible in diffs. It does not change the database.

### B11. [TRIVIAL] Wording
CLAUDE.md says `BLUETOOTH_SCAN` is "never requested". The manifest does declare it (`neverForLocation`); the code only never asks for it at runtime, and `BtPrinter` checks before using it. Worth rewording.

---

## C. Things I checked and found correct
- Room migrations 5→14 are all registered; every column added by a migration is nullable in its entity; `due_payments`, `money_in`, `borrowed_items` CREATE TABLE statements match.
- Destructive fallback limited to versions 1–4.
- `completeSale`, `voidSale`, `processReturn`, `completeExchange`, `receiveDuePayment`, `saveProduct`, `adjustStock`, `replaceTables` all run in one transaction; void restores stock once; voided bills take no payments or returns.
- Reports and Outlets both use `ShopFigures`; voided bills and their due payments are excluded (`getCounted`, `getBetween` on sales).
- Restore deletes children before parents, defers foreign keys, fills product ids; photo extraction is restricted by a strict filename pattern (no path traversal).
- Permission wrappers present on product edit, categories, returns, expenses, reports, outlets, money; Settings sections check admin; BillDesigner and Staff screens are reached only through Settings.
- `Locale`: no `Locale.setDefault`; every `String.format` / date format passes a locale.
- No INTERNET permission; `allowBackup="false"`; no networking library.
- `!!` (5 uses) all guarded; no TODO/FIXME; no `GlobalScope` / `runBlocking`.
- Strings: 1,074 English keys, 1,062 Bangla; the 12 differences are all `translatable="false"`; no duplicate keys; no `%` format mismatches.

## D. Not deep-read in this audit (separate jobs)
Bill designer and renderer, thermal/Bluetooth/PDF printing, `CatalogSync` and shared-stock logic, the backup export side, `SettingsScreen.kt` (1,073 lines), and Compose layout/UX. I did not run a spot check of these beyond pattern searches, so "no findings" there means "not reviewed", not "clean".

---

## E. Suggested jobs — one per chat, in this order

| Job | What | Needs owner OK? |
|---|---|---|
| J1 | Delete the 30 stale branches (A1) | Yes |
| J2 | Keep typed form data on rotation (B1) | Portrait-lock vs saveable: ask |
| J3 | Make `restock`, `payTowardPayable`, `updateAdvanceOrderStatus` transactional (B2, B3) + safer counters (B6) | No |
| J4 | Remove dead code (B8) | No |
| J5 | Unit tests for `ReturnMath`, `SaleMoney`, `ShopFigures`, `saleTotal` (plain Kotlin, runs in the existing `test` job) | No |
| J6 | Decide how the APK is published so the repo stops growing (A2) | Yes |
| J7 | Opening-stock history + unique invoice index + schema export (B4, B5, B10) | Yes — touches the database |
| J8–J10 | Deep audits: printing and bill designer; outlets and shared stock; backup export and `SettingsScreen` (D) | No |

Any job that changes code goes on a branch, is built by CI, and is merged to `master` only when both jobs are green (per CLAUDE.md). Any job that changes the database starts with: export a backup first.
# Bill Till audit, job J9: outlets, catalog and shared stock (21 Dec 2026)

Based on `master` at 0dcd481. A review agent read every line of `data/outlets/`, the Outlets screen and view model, and the catalog and shops settings. I then re-checked each finding below in the code myself. Nothing was compiled or run, and nothing in the repo was changed.

Result: no HIGH finding. Nothing in the normal flow (an outlet's own app sending its own files) loses or double-counts stock. The problems need an unusual step: renaming a shop after sharing started, a product the main shop can't match, or a damaged file.

Already checked and fine: day-file import validates `shopCode` and `day` before building any path; the zip restore only writes `OutletStore.ENTRY` paths; `exportedAt` is taken before the data is read; catalog apply, the stock ledger and the day builder use one transaction; nothing is deleted by a catalog; customers are only filled when blank; both Outlets and stock changes are behind permissions; every string used exists in English and Bangla; reason strings ("Sync", "Outlet") never travel.

## Findings

**F1 [MEDIUM] A day file can be reported as "applied" when the main shop did not add all of it.**
`data/outlets/CatalogSync.kt:527`: `applied = stored.map { CatalogApplied(...) }` lists every stored file from the sharing start day, including files whose movement lines matched no product (`unlinked++`, about line 499), products that don't track stock (about line 506) and files with no movements. An outlet that then takes the catalog treats those movements as already counted, resets its count to the main shop's, and its own sales for that day disappear from both shops.
Trigger: an outlet sells a product the main shop can't match (renamed, no barcode), and the outlet then takes the next catalog.
Fix: list a file as applied only when every line was linked or deliberately skipped, and keep unlinked lines visible to the owner.

**F2 [MEDIUM] Changing a shop's code after stock sharing has started double-counts stock, with no warning.**
`ui/settings/ShopsSettings.kt:134-139`: Save is enabled for any change and calls `ShopIdentity.save(...)`. On the outlet, `CatalogSync.kt:248-252` only trusts `applied` entries whose `shopCode` equals the current code, so after a rename every past day looks unapplied. The main shop's ledger notes are "CODE day", so re-sent days count again under the new code.
Fix: once sharing has begun, block the change or ask first and say what will happen.

**F3 [LOW] A damaged or hand-edited day file with `null` list entries crashes the Outlets screen every time it opens.**
`OutletsViewModel.kt:150-165` (`dues.sumOf { it.dueAmount ?: 0.0 }`) and `ShopFigures.fromDayFiles` read entries that Gson can leave null. `load()` runs in a bare `viewModelScope.launch` (line 136) with no try/catch. The app's own builder never writes nulls, and a stored file can't be deleted from the app. `StockSync.applyStored` (about line 490) and the stock dialog have the same weakness.
Fix: drop null entries when a file is read and wrap `load()` in try/catch.

**F4 [LOW, partly unverified] `NaN` in a file's numbers can poison a product's stock.**
`CatalogLogic.kt:200-203`: `SharedStock.delta(NaN, x)` returns NaN (`abs(NaN) < 0.0005` is false), so `delta == 0.0` is false and `adjustStock` writes NaN into the stock count. Not confirmed: whether Gson 2.11 accepts a bare `NaN` when reading. A normal file never contains one.
Fix: treat non-finite values as 0, clamp absurd ones, and add a plain-Kotlin test.

**F5 [LOW] Two active products can end up with the same barcode.** `CatalogLogic.kt:125-139`, `barcodeConflicts`, depends on the order of the catalog lines when a matched product releases its barcode to a new one in the same catalog. Fix: two passes, and a unit test.

**F6 [LOW] Importing a replacement day file deletes the old one before the new one is in place.** `OutletStore.kt:81`: `if (target.exists()) target.delete()`, then `renameTo`. If the app is killed in between, that day's file is gone. Fix: rename over the target directly and only copy as a fallback.

**F7 [LOW, milliseconds wide] A stock movement made just after the file's timestamp can be counted twice.** `OutletDayBuilder.kt:93-94` filters movements by day but not by `madeAt`. A movement created after `madeAt` and before the read is in the file but not "covered", so the main shop adds it and the outlet adds it again. Fix: also require `createdAt <= madeAt`.

**F8 [LOW] Large files can run a cheap phone out of memory.** Day files and catalogs are read whole (up to 25 MB) and `catch (e: Exception)` does not catch `OutOfMemoryError`.

**F9 [TRIVIAL] Rotation closes the import dialog and preview.** `OutletsScreen.kt` (`dialogTitle`, `dialogLines`) and `CatalogSettings.kt` (`preview`, `busy`) use `remember`. A catalog apply running at the moment of rotation is cancelled and rolls back, and the owner sees no message.

## Not confirmed
- Whether deleting a product on the main shop removes its "Outlet" ledger rows (the stock-movement table cascades on product delete), so a re-sent day file would add that day again to a re-created product.
- Whether restoring only some backup parts can leave the "Outlet" ledger out of step with the stored day files.
- That the Shops and catalog sections of Settings are reached only through the admin PIN. The code comment says so; I did not read the Settings gating (that is J10).

## Tests worth adding (plain Kotlin)
Non-finite deltas, `barcodeConflicts` ordering, `pendingByProduct` day boundaries and an applied entry for a different shop code, and which files count as applied once that rule is moved into plain Kotlin.
