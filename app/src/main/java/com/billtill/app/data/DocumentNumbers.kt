package com.billtill.app.data

import java.util.Locale

/**
 * The running numbers on money receipts: "ADV-0001" for advance orders and
 * "PAY-000001" for due payments. Plain Kotlin (no Android types) so the rules
 * can be unit-tested.
 *
 * The next number is the highest one already used plus one, not the number of
 * rows plus one: a row count repeats a number as soon as a row is ever deleted.
 * A value that isn't one of our numbers (null, blank, another prefix, no digits,
 * more than nine digits) is ignored. The repository works the number out inside
 * the same transaction that inserts the row.
 */
object DocumentNumbers {
    private val ADVANCE = Regex("""ADV-(\d{1,9})""", RegexOption.IGNORE_CASE)
    private val PAYMENT = Regex("""PAY-(\d{1,9})""", RegexOption.IGNORE_CASE)

    /** The next advance-order number after [existing]: "ADV-0001", padded to at least 4 digits. */
    fun nextAdvanceOrderNo(existing: Iterable<String?>): String =
        "ADV-" + (highest(existing, ADVANCE) + 1).toString().padStart(4, '0')

    /** The next due-payment receipt number after [existing]: "PAY-000001", padded to at least 6 digits. */
    fun nextDuePaymentReceiptNo(existing: Iterable<String?>): String =
        String.format(Locale.US, "PAY-%06d", highest(existing, PAYMENT) + 1)

    /**
     * A bill number no bill has yet: "<prefix>-000123-482", counted from the
     * number of bills with three random digits. A restored older backup makes
     * the count repeat, so a number already used is never handed out again.
     */
    inline fun nextInvoiceNo(
        prefix: String,
        billCount: Int,
        randomSuffix: () -> Int,
        isTaken: (String) -> Boolean
    ): String {
        var count = billCount + 1
        while (true) {
            repeat(5) {
                val number = String.format(Locale.US, "%s-%06d-%d", prefix, count, randomSuffix())
                if (!isTaken(number)) return number
            }
            count++
        }
    }

    private fun highest(numbers: Iterable<String?>, pattern: Regex): Int {
        var max = 0
        for (number in numbers) {
            val text = number?.trim() ?: continue
            val digits = pattern.matchEntire(text)?.groupValues?.get(1) ?: continue
            val value = digits.toIntOrNull() ?: continue
            if (value > max) max = value
        }
        return max
    }
}
