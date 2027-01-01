package com.billtill.app.data

import com.billtill.app.data.repository.PosRepository

/**
 * What a new bill comes to. Plain Kotlin with no database, so it can be
 * checked on its own; [PosRepository.saleTotal] just calls it.
 */
object SaleTotal {
    /** The order discount as it is taken: never below zero, never more than [subTotal]. */
    fun discount(entered: Double, subTotal: Double): Double =
        money(entered.coerceIn(0.0, subTotal.coerceAtLeast(0.0)))

    /**
     * [total] rounded to the nearest [step], or null when that would take a
     * bill that costs something down to nothing.
     */
    fun roundedTo(total: Double, step: Int): Double? {
        val rounded = (Math.round(total / step) * step).toDouble()
        return rounded.takeUnless { it <= 0.0 && total > 0.0 }
    }

    /**
     * The lines' prices, less their own discounts (offers), less the order
     * discount, plus their tax, plus the extra charges, plus the round-off
     * (negative when the shop took less). Never below zero.
     */
    fun of(
        lines: List<PosRepository.CartLine>,
        discountAmount: Double,
        extraCharges: List<ResolvedCharge>,
        roundOffAdjustment: Double
    ): Double {
        val subTotal = lines.sumOf { it.lineSubtotal }
        val offers = lines.sumOf { it.lineDiscount }
        return money(
            (
                subTotal - offers - discount(discountAmount, subTotal - offers) + lines.sumOf { it.lineTax } +
                    extraCharges.sumOf { it.amount } + roundOffAdjustment
                ).coerceAtLeast(0.0)
        )
    }
}
