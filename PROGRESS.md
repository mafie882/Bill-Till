# Bill Till: audit fix progress

Last updated 28 Dec 2026. Source: the three `BillTill-audit-27Dec*.md` files (the
`(2)` file is the fullest).

The fixes were **merged into `master` on 28 Dec**, and `latest-master` (the
download your users get) was rebuilt with them. Nothing was run on a real phone
or printer. There is no database change.

## Two gaps found on 29 Dec (branch `fix/staff-guard-and-outlet-memory`, not merged)

Both were reproduced on the emulator (Android 11) before being fixed. With the
fixes: release build and unit tests passed; 76 emulator tests run, 72 passed,
4 skipped, 0 failed. Not run on a real phone. No database change.

- Bug 1 was only partly fixed: if Android closed the app in the background while
  an admin was on the Staff screen, a cashier who unlocked next got that screen.
- S8 was only partly fixed: with shared stock, importing day files and sending a
  catalog still held every file in memory, and ran out on very large files.

## Admin screens now lock themselves (same branch, 29 Dec, not merged)

With the PIN lock on: 5 minutes without use on an admin's login goes to the PIN
screen; 1 minute where an admin's PIN unlocked Settings on another login locks
Settings again. Release build and unit tests passed; emulator tests (Android
11): 79 run, 75 passed, 4 skipped, 0 failed. Not tried on a real phone, and no
emulator test covers typing on the phone's keyboard, the file pickers or the
bill designer's sheets.

## Test results

On GitHub Actions, for the last app change:

- Release build: passed
- Unit tests: passed
- Emulator tests (Android 11 only): 74 run, 70 passed, 4 skipped, 0 failed

The 4 skipped are large-text checks that the audit found to be false alarms.
The audit's own runs also used Android 7 and 14; these fixes were not run on
those.

## Completed

"Tested" means an automated test covers it. "Code only" means it builds, but no
test checks that behaviour: please try it on a phone.

| Audit | What was wrong, and what happens now | Check |
|---|---|---|
| 1 | After an admin deleted their own account, a cashier landed on the Staff screen. Unlocking now always starts on Sell | Tested |
| 1 | The bill designer had the same gap; so did an admin demoted while on an admin screen | Code only |
| 2 | Resuming a held order during an exchange kept the return credit. The exchange is now cancelled, with a message | Tested (message: code only) |
| 2 | Loading a quotation during an exchange: same fix | Code only |
| 3 | Adding a product again merged into its "sourced from another shop" line | Tested |
| 4 | Extra charges stayed after the cart was emptied | Tested |
| 6, 7, 8 | Turning the phone lost the new customer form, the category name, the receive-payment dialog | Tested |
| Code reading | Non-cash "Paid in full" ignored a smaller "Amount received". It is now refused | Code only |
| R1 | A return that only lowered the due printed "Refunded" | Tested |
| R1 | Credit used in an exchange printed as "Refunded". It now has its own line | Partly (sum is unit tested) |
| R2 | A due receipt for a voided bill had no VOID mark | Tested |
| R3, R4 | Cancelled or fulfilled advance receipts still asked for a balance | Tested |
| R5 | A voided bill could print with no VOID mark | Tested |
| R6 | A large total wrapped onto two lines on 58 mm | Tested |
| Code reading | Advance receipts now say when the advance was given back | Code only |
| Code reading | Turning the phone closed the money receipt window | Tested |
| Code reading | Turning the phone closed the "delete saved design?" question; same for editing a customer from their page | Code only |
| S1, S2 | An expense couldn't be saved sideways or with large text | Tested |
| S3 | Top products showed no amount beside a long name | Tested |
| S4 | Bangla digits found nothing in Sell, Customers and Labels search | Tested (Labels: code only) |
| S5 | Large amounts opened as `1.5E7` | Tested |
| S6 | The product screen accepted a stock count below 0 | Tested |
| S7 | Bottom bar names broke mid-word with large text | Looked at in emulator screenshots, English and Bangla, one screen size |
| S8 | Outlets screen crashed on very large day files. It now reads one day at a time | Tested on Android 11 only |
| Code reading | An unreadable outside-item amount was saved as 0 | Code only |
| Code reading | Restock and Save expense did nothing, silently, on bad input | Code only |
| Code reading | A control character in a name could damage a report export | Code only |

## Your decisions (28 Dec), now done

| Audit | What happens now | Check |
|---|---|---|
| Bug 5 | Only an admin can delete **Money in** and **Items from outside** records when the PIN lock is on | Money in tested; outside items code only |
| C1 | "Gave item back" on a part-paid item records the money already paid as an expense, under "Outside items" | Tested |
| C2 | Voiding a due bill asks whether to also give back the payment charge taken on a later payment. *Void sale* stays off until you choose | Tested (that the question appears and must be answered) |
| R7 | A long bill still shrinks to fit one A4 page. No change to the app | |
| Code reading | Only an admin can edit a saved customer when the PIN lock is on. Cashiers can still add and pick customers | Tested |
| Code reading | The bill footer can be left empty | Tested |
| Found while testing | A very fast double tap could save an outside item twice. Fixed, and the same guard added to Money in | Tested for outside items |

Things to know:

- The expense is dated the day you tap "Gave item back", not the day you paid.
  That button still has no confirmation or undo. If tapped by mistake, you can
  delete the expense, but the item stays marked as given back.
- The answer to the charge question is not saved. A voided bill is left out of
  all reports, so a charge you keep does not show in any report.
- The "Classic A4 invoice" option in the print dialog is a separate layout and
  may still run onto a second page. It was not checked.

The new Bangla wording (10 lines) needs a check by someone who reads Bangla.

## Not completed: other

- **Nothing checked on a real phone or printer**: Bluetooth printing, camera
  scanning, Android's print dialog and file picker.
- **Never reviewed or tested by the audit** (so there may be more bugs): photos,
  held-order screens, date pickers sideways, outlet files moved between two real
  phones, a cheap phone's memory.
- **Double tap** on Hold and Save quotation has no "already saving" guard. The
  audit's real taps saved nothing twice, so it was left alone.
- **Older audit, branches and repo size** (A1 to A3): not looked at.

## Next step

Export a backup, install the new `latest-master` build and try the changes
above on a phone, printing included.
