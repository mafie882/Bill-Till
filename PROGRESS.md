# Bill Till: audit fix progress

Last updated 28 Dec 2026. Source: the three `BillTill-audit-27Dec*.md` files (the
`(2)` file is the fullest).

The fixes are on branch `fix/audit-27dec`. **They are not merged into `master`**,
so the APK your users download has not changed. Nothing was run on a real phone
or printer. There is no database change.

## Test results

On GitHub Actions, for the last app change:

- Release build: passed
- Unit tests: passed
- Emulator tests (Android 11 only): 77 run, 69 passed, 8 skipped, 0 failed

The 8 skipped: 4 wait for your decisions (below), and 4 are large-text checks
that the audit found to be false alarms. The audit's own runs also used Android
7 and 14; these fixes were not run on those.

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

The new Bangla wording (6 lines) needs a check by someone who reads Bangla.

## Not completed: your decision needed

| Audit | Question |
|---|---|
| Bug 5 | May a cashier with the money permission use "Delete record" on **Money in** and **Items from outside**, or admins only? |
| C1 | An outside item is part-paid, then "Gave item back": the money paid disappears from all figures. Should it count as cost, as an expense, or should the shop be expected to refund it? That button also has no confirmation or undo |
| C2 | When voiding a due bill, should "give back" include the payment charge taken on a due payment? (Charges paid at checkout are included today) |
| R7 | Long bills shrink to fit one A4 page (60 items is about 5.3 pt). Use more pages instead? |
| Code reading | A cashier with no permissions can edit a customer from Settings. Allow it? |
| Code reading | The bill footer can't be left empty. Intended? |

The tests for bug 5, C1, C2 and R7 are marked `@Ignore` until you decide.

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

Try the branch build on a spare phone (release `latest-fix-audit-27dec`). Export
a backup first. If it behaves, say so and it can be merged into `master`.
