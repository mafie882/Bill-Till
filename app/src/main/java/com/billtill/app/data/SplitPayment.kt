package com.billtill.app.data

import com.billtill.app.data.entity.Sale

/*
 * A bill paid two ways at checkout, say part cash and part bank. Plain Kotlin,
 * so it is unit-tested.
 */

/** Money taken by one method. */
data class PayPart(val method: String, val bankName: String?, val amount: Double)

enum class SplitProblem {
    /** One of the two amounts is missing. */
    NEEDS_TWO,
    SAME_METHOD,
    /** More than is due, and there isn't enough cash to give the change from. */
    CHANGE_NEEDS_CASH
}

sealed class SplitResult {
    /**
     * [paid] is everything handed over. [main] is the method the bill is saved
     * under, where any change comes from; [other] is kept exactly as taken.
     */
    data class Ok(val paid: Double, val main: PayPart, val other: PayPart) : SplitResult()
    data class Problem(val problem: SplitProblem) : SplitResult()
}

object SplitPayment {
    private const val CASH = "Cash"

    /** Checks the two parts against [toPay]. Paying too little is left to the due-bill rules. */
    fun settle(toPay: Double, first: PayPart, second: PayPart): SplitResult {
        val a = first.copy(bankName = bankOf(first), amount = money(first.amount))
        val b = second.copy(bankName = bankOf(second), amount = money(second.amount))
        if (a.amount <= 0.0 || b.amount <= 0.0) return SplitResult.Problem(SplitProblem.NEEDS_TWO)
        if (a.method == b.method && a.bankName.equals(b.bankName, ignoreCase = true)) {
            return SplitResult.Problem(SplitProblem.SAME_METHOD)
        }
        // Change is only ever cash, so the cash part is the main one.
        val (main, other) = if (b.method == CASH) b to a else a to b
        val paid = money(a.amount + b.amount)
        val change = money(paid - toPay)
        if (change > 0.0 && (main.method != CASH || change >= main.amount)) {
            return SplitResult.Problem(SplitProblem.CHANGE_NEEDS_CASH)
        }
        return SplitResult.Ok(paid, main, other)
    }

    private fun bankOf(part: PayPart): String? =
        if (part.method == "Bank transfer") part.bankName?.trim()?.ifBlank { null } else null
}

/**
 * [total], money taken with this bill at checkout, divided between the methods
 * it was paid by. A bill paid one way gives one part.
 */
fun Sale.paymentParts(total: Double): List<PayPart> {
    val second = splitMethod
    if (second.isNullOrBlank()) return listOf(PayPart(paymentMethod, bankName, total))
    val secondAmount = money((splitAmount ?: 0.0).coerceIn(0.0, total.coerceAtLeast(0.0)))
    return listOf(
        PayPart(paymentMethod, bankName, money(total - secondAmount)),
        PayPart(second, splitBankName, secondAmount)
    )
}
