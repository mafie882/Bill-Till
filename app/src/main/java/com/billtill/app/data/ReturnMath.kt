package com.billtill.app.data

/**
 * The sums behind a return, refund or exchange. Plain Kotlin with no Android
 * or database types, so it can be checked on its own.
 */

/** How much of the returned goods' value the customer gets back. */
enum class RefundType { FULL, PARTIAL, DEDUCT_PERCENT }

/** One line of the original bill, as the return sums need it. */
data class BillLine(
    val itemId: Long,
    val quantity: Double,
    val unitPrice: Double,
    val lineDiscount: Double = 0.0,
    val taxPercent: Double = 0.0
) {
    /** What the line came to with its tax, before any discount on the whole order. */
    val gross: Double get() = (quantity * unitPrice - lineDiscount) * (1 + taxPercent / 100.0)
}

/** How much of one bill line is coming back, and whether it can be sold again. */
data class ReturnedLine(val saleItemId: Long, val quantity: Double, val restock: Boolean = true)

/** Everything the cashier entered for one return. */
data class ReturnRequest(
    val saleId: Long,
    val lines: List<ReturnedLine>,
    val type: RefundType = RefundType.FULL,
    /** The amount for [RefundType.PARTIAL], the percentage for [RefundType.DEDUCT_PERCENT]. */
    val typedValue: Double = 0.0,
    /** Also give back the bill's extra charges (labour, delivery, …). */
    val includeCharges: Boolean = false,
    val note: String? = null
)

/** Where a refund credit goes. The first three parts always add up to the credit. */
data class CreditSplit(
    /** Taken off what the customer still owes on the original bill. */
    val dueCancelled: Double,
    /** Used to pay for the new items of an exchange. */
    val exchangeCredit: Double,
    /** Money handed back to the customer. */
    val cashBack: Double,
    /** What the customer still has to pay for the new items. */
    val toPay: Double
)

object ReturnMath {
    /** Quantities closer than this are the same (they are typed decimals, e.g. kg). */
    const val QTY_EPSILON = 0.000001

    fun round2(amount: Double): Double = Math.round(amount * 100.0) / 100.0

    /**
     * How much of the bill's [total] was paid for the goods; the rest was for
     * extra charges. The order discount comes off the goods, and a round-off
     * (or a hand-typed amount due) is spread over goods and charges alike, so
     * a bill rounded from 328 to 325 gives back 325, not 328.
     */
    fun goodsPaid(lines: List<BillLine>, orderDiscount: Double, chargesTotal: Double, total: Double): Double {
        val goods = lines.sumOf { it.gross }
        val beforeRoundOff = goods - orderDiscount + chargesTotal
        if (goods <= 0.0 || beforeRoundOff <= 0.0 || total <= 0.0) return 0.0
        return ((goods - orderDiscount) * (total / beforeRoundOff)).coerceIn(0.0, total)
    }

    /** What was paid for the units [quantities] gives for each line, worked from the running total. */
    private fun paidFor(lines: List<BillLine>, paidForGoods: Double, quantities: (Long) -> Double): Double {
        val goods = lines.sumOf { it.gross }
        if (goods <= 0.0) return 0.0
        val share = lines.sumOf { line ->
            if (line.quantity <= 0.0) 0.0
            else line.gross * (quantities(line.itemId) / line.quantity).coerceIn(0.0, 1.0)
        }
        return round2(paidForGoods * (share / goods))
    }

    /**
     * The extra charges earlier returns have not given back yet.
     * [chargesRecorded] is the running figure they saved. Returns made before
     * it was saved are covered too: whatever was refunded beyond the price of
     * the goods that came back can only have been charges.
     */
    fun chargesLeft(
        lines: List<BillLine>,
        orderDiscount: Double,
        chargesTotal: Double,
        total: Double,
        alreadyRefunded: Double,
        chargesRecorded: Double,
        returnedBefore: Map<Long, Double>
    ): Double {
        val paidForGoods = goodsPaid(lines, orderDiscount, chargesTotal, total)
        val charges = round2(total) - round2(paidForGoods)
        val goodsBefore = paidFor(lines, paidForGoods) { returnedBefore[it] ?: 0.0 }
        val given = maxOf(chargesRecorded, alreadyRefunded - goodsBefore, 0.0)
        return round2((charges - given).coerceAtLeast(0.0))
    }

    /**
     * The figure to save with a return: the charges given back before it, plus
     * what its [credit] goes beyond [goodsValue], the price of what came back.
     */
    fun chargesBackToDate(
        lines: List<BillLine>,
        orderDiscount: Double,
        chargesTotal: Double,
        total: Double,
        alreadyRefunded: Double,
        chargesRecorded: Double,
        returnedBefore: Map<Long, Double>,
        credit: Double,
        goodsValue: Double
    ): Double {
        val charges = round2(total) - round2(goodsPaid(lines, orderDiscount, chargesTotal, total))
        val before = charges - chargesLeft(
            lines, orderDiscount, chargesTotal, total, alreadyRefunded, chargesRecorded, returnedBefore
        )
        return round2(before + (credit - goodsValue).coerceAtLeast(0.0))
    }

    /**
     * What the customer paid for the units in [returningNow]. [returnedBefore]
     * holds the units earlier returns already took back; working from the
     * running total means several small returns add up to exactly one big one,
     * with no stray paisa left over.
     */
    fun returnValue(
        lines: List<BillLine>,
        orderDiscount: Double,
        chargesTotal: Double,
        total: Double,
        alreadyRefunded: Double,
        chargesRecorded: Double,
        returnedBefore: Map<Long, Double>,
        returningNow: Map<Long, Double>,
        includeCharges: Boolean
    ): Double {
        val paidForGoods = goodsPaid(lines, orderDiscount, chargesTotal, total)
        var value = paidFor(lines, paidForGoods) { (returnedBefore[it] ?: 0.0) + (returningNow[it] ?: 0.0) } -
            paidFor(lines, paidForGoods) { returnedBefore[it] ?: 0.0 }
        if (includeCharges) {
            value += chargesLeft(
                lines, orderDiscount, chargesTotal, total, alreadyRefunded, chargesRecorded, returnedBefore
            )
        }
        // Never more than what is left of the bill.
        return round2(value.coerceAtMost(total - alreadyRefunded).coerceAtLeast(0.0))
    }

    /** What the customer gets for goods worth [value]. */
    fun credit(value: Double, type: RefundType, typedValue: Double): Double = when (type) {
        RefundType.FULL -> value
        RefundType.PARTIAL -> round2(typedValue.coerceIn(0.0, value))
        RefundType.DEDUCT_PERCENT -> round2(value * (1 - typedValue.coerceIn(0.0, 100.0) / 100.0))
    }

    /**
     * An old unpaid amount on the bill is cleared first, then the new items are
     * paid for, and only what is left over goes back to the customer.
     */
    fun split(credit: Double, due: Double, newItemsTotal: Double = 0.0): CreditSplit {
        val dueCancelled = credit.coerceAtMost(due.coerceAtLeast(0.0))
        val left = (credit - dueCancelled).coerceAtLeast(0.0)
        val exchangeCredit = left.coerceAtMost(newItemsTotal.coerceAtLeast(0.0))
        val cashBack = round2(left - exchangeCredit)
        val toPay = (newItemsTotal - exchangeCredit).coerceAtLeast(0.0)
        return CreditSplit(
            dueCancelled = dueCancelled,
            exchangeCredit = exchangeCredit,
            cashBack = cashBack,
            toPay = if (toPay < 0.005) 0.0 else toPay
        )
    }
}
