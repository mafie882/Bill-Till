package com.billtill.app.data

import com.billtill.app.data.entity.SaleItem

/*
 * A rate changed in the cart. Lowering it is a discount in Reports, Outlets and
 * the export (owner's rule, 1 Jan); raising it is not. The customer's bill shows
 * only the rate charged. Plain Kotlin, so it is unit-tested.
 */
object RateChange {
    /** The price to keep with a line changed to [rate]: null when it is the normal [usual] price. */
    fun listPrice(usual: Double, rate: Double): Double? =
        money(usual).takeIf { it > 0.0 && it != money(rate) }

    /** What lowering the rate took off [quantity] units; 0 for an unchanged or raised rate. */
    fun discount(listPrice: Double?, unitPrice: Double, quantity: Double): Double =
        if (listPrice == null || listPrice <= unitPrice) 0.0
        else money(money(quantity * listPrice) - money(quantity * unitPrice))
}

fun SaleItem.rateDiscount(): Double = RateChange.discount(listPrice, unitPrice, quantity)
