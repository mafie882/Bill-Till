package com.billtill.app.data

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The two rules every amount of money goes through. Plain Kotlin, so it is
 * unit-tested.
 */

/**
 * [amount] in whole paisa, halves rounding up (125.125 is 125.13), so what is
 * saved, printed, spelled out and added up is the same figure. Six places
 * first, so a binary sum that lands a hair under a half still rounds up.
 */
fun money(amount: Double): Double =
    if (!amount.isFinite()) amount
    else BigDecimal.valueOf(amount)
        .setScale(6, RoundingMode.HALF_UP)
        .setScale(2, RoundingMode.HALF_UP)
        .toDouble()

private val PLAIN = Regex("""[+-]?(\d+(\.\d*)?|\.\d+)([eE]\+?\d{1,2})?""")
/** Commas as thousands (1,500,000) or lakhs (15,00,000), never as a decimal point. */
private val GROUPED = Regex("""[+-]?(\d{1,3}(,\d{3})+|\d{1,2}(,\d{2})*,\d{3})(\.\d*)?""")

/**
 * A typed amount or quantity (digits already 0-9), or null if it isn't one.
 * "1,500" is fifteen hundred; "1,5" is refused rather than guessed at, and so
 * are "NaN" and "Infinity".
 */
fun parseAmount(text: String): Double? {
    val typed = text.trim()
    val number = when {
        PLAIN.matches(typed) -> typed
        GROUPED.matches(typed) -> typed.replace(",", "")
        else -> return null
    }
    return number.toDoubleOrNull()?.takeIf { it.isFinite() }
}
