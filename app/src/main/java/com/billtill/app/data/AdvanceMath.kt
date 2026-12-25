package com.billtill.app.data

import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.Sale

/**
 * A customer's advance is money the shop holds for them, not a sale. It is
 * money at the till on the day it is taken; the bill that uses it later shows
 * it as already paid, so it is never counted twice.
 *
 * How much has been used is worked out from the bills themselves, never stored
 * on the order: voiding a bill (or restoring one) can't leave the two apart.
 */
object AdvanceMath {

    /** The bills, not voided, that used [order]'s advance. */
    fun billsUsing(order: AdvanceOrder, sales: List<Sale>): List<Sale> = sales.filter {
        !it.isVoided && it.advanceOrderNo == order.orderNo && it.createdAt >= order.createdAt
    }

    /** What the shop still holds of this advance. */
    fun held(order: AdvanceOrder, sales: List<Sale>): Double {
        val used = billsUsing(order, sales).sumOf { it.advanceCredit ?: 0.0 }
        return money(order.advanceAmount - used - (order.givenBackAmount ?: 0.0)).coerceAtLeast(0.0)
    }

    /** How much of a held advance goes on a bill of [total]. */
    fun applied(held: Double, total: Double): Double = money(minOf(held, total)).coerceAtLeast(0.0)

    /** Whether it can be put on a new bill. */
    fun canApply(order: AdvanceOrder, held: Double): Boolean = order.status == "PENDING" && held > 0.0

    /**
     * Whether what is held can be handed back. An order marked fulfilled by
     * hand (no bill used it) was settled outside the app, so it can't.
     */
    fun canGiveBack(order: AdvanceOrder, held: Double, usedOnBill: Boolean): Boolean =
        held > 0.0 && (order.status == "PENDING" || usedOnBill)

    /** A record of money that went somewhere stays. */
    fun canDelete(order: AdvanceOrder, usedOnBill: Boolean): Boolean = !usedOnBill && order.givenBackAt == null
}
