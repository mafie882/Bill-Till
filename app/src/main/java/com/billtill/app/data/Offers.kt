package com.billtill.app.data

import com.billtill.app.data.entity.Offer

/**
 * Which offer a cart line gets, and what it takes off. Plain Kotlin, so it can
 * be checked on its own. Owner's rule (31 Dec): when more than one offer fits
 * a line it gets the biggest one only, never two added together.
 */
object OfferRules {
    /** What a line gets: the offer and the amount off the whole line. */
    data class Match(val offer: Offer, val amount: Double)

    fun isRunning(offer: Offer, now: Long): Boolean = offer.isActive && now in offer.startAt..offer.endAt

    private fun fits(offer: Offer, productUid: String?, categoryId: Long?): Boolean =
        if (offer.productUid != null) offer.productUid == productUid
        else offer.categoryId != null && offer.categoryId == categoryId

    /**
     * What [offer] takes off [quantity] at [unitPrice]: a percentage of the
     * line, or a fixed amount off each unit. Never more than the line comes to.
     */
    fun amountOff(offer: Offer, quantity: Double, unitPrice: Double): Double {
        val line = money(quantity * unitPrice)
        val off =
            if (offer.isPercent) line * (offer.value.coerceIn(0.0, 100.0) / 100.0)
            else offer.value.coerceIn(0.0, unitPrice.coerceAtLeast(0.0)) * quantity
        return money(off.coerceIn(0.0, line.coerceAtLeast(0.0)))
    }

    /** The best running offer for a line of this product, or null when none takes anything off. */
    fun best(
        offers: List<Offer>,
        productUid: String?,
        categoryId: Long?,
        quantity: Double,
        unitPrice: Double,
        now: Long
    ): Match? = offers
        .filter { isRunning(it, now) && fits(it, productUid, categoryId) }
        .map { Match(it, amountOff(it, quantity, unitPrice)) }
        .filter { it.amount > 0.0 }
        .maxByOrNull { it.amount }
}
