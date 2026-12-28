package com.billtill.app.data

import com.billtill.app.i18n.str
import com.billtill.app.i18n.docStr
import com.billtill.app.R
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem

/** Unpaid money on a bill that returns took away: neither paid nor still owed. */
fun Sale.dueClearedByReturns(): Double =
    (total - amountPaid - dueAmount).let { if (it > 0.009) it else 0.0 }

/**
 * Money actually handed back for returns: not what only lowered the due, and
 * not [usedInExchange], which paid for new goods on another bill.
 */
fun Sale.moneyRefunded(usedInExchange: Double = 0.0): Double =
    money(refundedAmount - dueClearedByReturns() - usedInExchange).let { if (it > 0.009) it else 0.0 }

/** Money handed over when the bill was made: not the later due payments, not exchanged goods, not an advance. */
fun Sale.moneyAtSale(duePayments: List<DuePayment>): Double =
    (amountPaid - duePayments.sumOf { it.amount } - nonTillCredit()).coerceAtLeast(0.0)

/** The part of [Sale.amountPaid] that was no money with this bill: returned goods, or an advance taken earlier. */
fun Sale.nonTillCredit(): Double = (exchangeCredit ?: 0.0) + (advanceCredit ?: 0.0)

/** The bill's closing word once nothing is owed, in the screen's language or the bill's when [onBill]. */
fun Sale.settledLabel(onBill: Boolean): String {
    val id = if (dueClearedByReturns() > 0.0) R.string.doc_nothing_due else R.string.doc_paid_full
    return if (onBill) docStr(id) else str(id)
}

private fun billLines(items: List<SaleItem>) =
    items.map { BillLine(it.id, it.quantity, it.unitPrice, it.lineDiscount, it.taxPercent) }

private fun Sale.chargesTotal(): Double = ChargeCodec.decode(extraChargesJson).sumOf { it.amount }

/** The extra charges not given back yet. See [ReturnMath.chargesLeft]. */
fun Sale.chargesLeftOf(
    items: List<SaleItem>,
    returnedBefore: Map<Long, Double>,
    chargesRecorded: Double
): Double = ReturnMath.chargesLeft(
    lines = billLines(items),
    orderDiscount = discountAmount,
    chargesTotal = chargesTotal(),
    total = total,
    alreadyRefunded = refundedAmount,
    chargesRecorded = chargesRecorded,
    returnedBefore = returnedBefore
)

/** The figure to save with a return. See [ReturnMath.chargesBackToDate]. */
fun Sale.chargesBackToDateOf(
    items: List<SaleItem>,
    returnedBefore: Map<Long, Double>,
    chargesRecorded: Double,
    credit: Double,
    goodsValue: Double
): Double = ReturnMath.chargesBackToDate(
    lines = billLines(items),
    orderDiscount = discountAmount,
    chargesTotal = chargesTotal(),
    total = total,
    alreadyRefunded = refundedAmount,
    chargesRecorded = chargesRecorded,
    returnedBefore = returnedBefore,
    credit = credit,
    goodsValue = goodsValue
)

/** What the customer paid for the units in [returningNow], of this bill's [items]. See [ReturnMath.returnValue]. */
fun Sale.returnValueOf(
    items: List<SaleItem>,
    returnedBefore: Map<Long, Double>,
    returningNow: Map<Long, Double>,
    includeCharges: Boolean,
    chargesRecorded: Double
): Double = ReturnMath.returnValue(
    lines = billLines(items),
    orderDiscount = discountAmount,
    chargesTotal = chargesTotal(),
    total = total,
    alreadyRefunded = refundedAmount,
    chargesRecorded = chargesRecorded,
    returnedBefore = returnedBefore,
    returningNow = returningNow,
    includeCharges = includeCharges
)
