package com.billtill.app.data

import com.billtill.app.data.entity.Offer
import com.billtill.app.data.entity.Product

/**
 * A held order or quotation as the cart would show it if opened now. It gets
 * the offers running today, not those of the day it was saved, so its list row
 * and its print must be worked out the same way. Plain Kotlin, so it is tested.
 */
object SavedOffers {
    class Priced(val lines: List<HeldLineDto>, val orderDiscount: Double, val billOffer: Double)

    /** [offers] is empty when offers are switched off at the till. */
    fun price(
        lines: List<HeldLineDto>,
        orderDiscount: Double,
        products: Map<Long, Product>,
        offers: List<Offer>,
        now: Long
    ): Priced {
        val priced = lines.map { line ->
            // A deleted product gets no offer, as in the cart.
            val product = line.productId?.let { products[it] }
            val off = product?.let {
                OfferRules.best(offers, it.uid, it.categoryId, line.quantity, line.unitPrice, now)?.amount
            }
            line.copy(lineDiscount = off ?: 0.0)
        }
        val subTotal = money(priced.sumOf { money(it.quantity * it.unitPrice) })
        val goods = money(subTotal - money(priced.sumOf { it.lineDiscount }))
        val billOffer = OfferRules.bestOnBill(offers, goods, now)?.amount ?: 0.0
        return Priced(priced, SaleTotal.discount(orderDiscount, goods - billOffer), billOffer)
    }
}
