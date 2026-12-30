package com.billtill.app.data

import com.billtill.app.data.entity.Sale
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/*
 * A bill paid several ways at checkout, say part cash, part bank, part bKash and
 * part cheque. Plain Kotlin, so it is unit-tested.
 */

/** Money taken by one method. [bankName] is the bank, or the mobile service. */
data class PayPart(val method: String, val bankName: String?, val amount: Double)

enum class SplitProblem {
    /** A payment has no amount, or there is only one. */
    NEEDS_AMOUNTS,
    /** More than is due, and there isn't enough cash to give the change from. */
    CHANGE_NEEDS_CASH
}

sealed class SplitResult {
    /**
     * [paid] is everything handed over. [main] is the method the bill is saved
     * under, where any change comes from; [others] are kept exactly as taken.
     */
    data class Ok(val paid: Double, val main: PayPart, val others: List<PayPart>) : SplitResult()
    data class Problem(val problem: SplitProblem) : SplitResult()
}

object SplitPayment {
    private val gson = Gson()
    private val listType = object : TypeToken<List<PayPart>>() {}.type

    /**
     * Checks the payments against [toPay]. Paying too little is left to the due-bill rules.
     * The same method may appear more than once (two people paying by bKash), but
     * cash is added together, as change comes out of all of it.
     */
    fun settle(toPay: Double, parts: List<PayPart>): SplitResult {
        if (parts.size < 2 || parts.any { money(it.amount) <= 0.0 }) {
            return SplitResult.Problem(SplitProblem.NEEDS_AMOUNTS)
        }
        val clean = parts.map { it.copy(bankName = bankOf(it), amount = money(it.amount)) }
        val (cash, rest) = clean.partition { it.method == PaymentOptions.CASH }
        // Change is only ever cash, so the cash is the main part.
        val main = if (cash.isEmpty()) rest.first()
            else PayPart(PaymentOptions.CASH, null, money(cash.sumOf { it.amount }))
        val others = if (cash.isEmpty()) rest.drop(1) else rest
        val paid = money(clean.sumOf { it.amount })
        val change = money(paid - toPay)
        if (change > 0.0 && (main.method != PaymentOptions.CASH || change >= main.amount)) {
            return SplitResult.Problem(SplitProblem.CHANGE_NEEDS_CASH)
        }
        return SplitResult.Ok(paid, main, others)
    }

    private fun bankOf(part: PayPart): String? =
        if (PaymentOptions.takesDetail(part.method)) part.bankName?.trim()?.ifBlank { null } else null

    /** The third and later payments as saved on a bill; null when there are none. */
    fun encodeMore(parts: List<PayPart>): String? = if (parts.isEmpty()) null else gson.toJson(parts, listType)

    fun decodeMore(json: String?): List<PayPart> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            // Gson ignores Kotlin's non-null types, so a damaged entry is dropped here.
            gson.fromJson<List<PayPart?>>(json, listType).orEmpty().filterNotNull()
                .filter { (it.method as String?) != null }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/**
 * [total], money taken with this bill at checkout, divided between the methods
 * it was paid by. A bill paid one way gives one part. The main method takes
 * whatever the others don't.
 */
fun Sale.paymentParts(total: Double): List<PayPart> {
    val second = splitMethod
    if (second.isNullOrBlank()) return listOf(PayPart(paymentMethod, bankName, total))
    var left = total.coerceAtLeast(0.0)
    val others = (listOf(PayPart(second, splitBankName, splitAmount ?: 0.0)) + SplitPayment.decodeMore(moreSplits)).map {
        val amount = money(it.amount.coerceIn(0.0, left))
        left = money(left - amount)
        it.copy(amount = amount)
    }
    return listOf(PayPart(paymentMethod, bankName, money(total - others.sumOf { it.amount }))) + others
}
