package com.openpos.app.data

import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem

/** Unpaid money on a bill that returns took away: neither paid nor still owed. */
fun Sale.dueClearedByReturns(): Double =
    (total - amountPaid - dueAmount).let { if (it > 0.009) it else 0.0 }

/** Money handed over when the bill was made: not the later due payments, not exchanged goods. */
fun Sale.moneyAtSale(duePayments: List<DuePayment>): Double =
    (amountPaid - duePayments.sumOf { it.amount } - (exchangeCredit ?: 0.0)).coerceAtLeast(0.0)

/** The bill's closing word once nothing is owed. */
fun Sale.settledLabel(): String = if (dueClearedByReturns() > 0.0) "NOTHING DUE" else "PAID IN FULL"

/** What the customer paid for the units in [returningNow], of this bill's [items]. See [ReturnMath.returnValue]. */
fun Sale.returnValueOf(
    items: List<SaleItem>,
    returnedBefore: Map<Long, Double>,
    returningNow: Map<Long, Double>,
    includeCharges: Boolean
): Double = ReturnMath.returnValue(
    lines = items.map { BillLine(it.id, it.quantity, it.unitPrice, it.lineDiscount, it.taxPercent) },
    orderDiscount = discountAmount,
    chargesTotal = ChargeCodec.decode(extraChargesJson).sumOf { it.amount },
    total = total,
    alreadyRefunded = refundedAmount,
    returnedBefore = returnedBefore,
    returningNow = returningNow,
    includeCharges = includeCharges
)
