package com.billtill.app.data

import com.billtill.app.data.repository.PosRepository

/**
 * What a new bill comes to. Plain Kotlin with no database, so it can be
 * checked on its own; [PosRepository.saleTotal] just calls it.
 */
object SaleTotal {
    /**
     * The lines' prices, less the order discount, plus their tax, plus the
     * extra charges, plus the round-off (negative when the shop took less).
     * Never below zero.
     */
    fun discount(entered: Double, subTotal: Double): Double =
        money(entered.coerceIn(0.0, subTotal.coerceAtLeast(0.0)))

    fun of(
        lines: List<PosRepository.CartLine>,
        discountAmount: Double,
        extraCharges: List<ResolvedCharge>,
        roundOffAdjustment: Double
    ): Double {
        val subTotal = lines.sumOf { it.lineSubtotal }
        return money(
            (
                subTotal - discount(discountAmount, subTotal) + lines.sumOf { it.lineTax } +
                    extraCharges.sumOf { it.amount } + roundOffAdjustment
                ).coerceAtLeast(0.0)
        )
    }
}
