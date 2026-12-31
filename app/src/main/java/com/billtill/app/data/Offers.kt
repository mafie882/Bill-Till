package com.billtill.app.data

import com.billtill.app.data.entity.Offer
import kotlin.math.floor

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

    /** How many whole groups of [size] are in [quantity]; kg and metres are typed decimals. */
    private fun groups(quantity: Double, size: Double): Double =
        if (size <= 0.0) 0.0 else floor((quantity + ReturnMath.QTY_EPSILON) / size)

    /**
     * What [offer] takes off [quantity] at [unitPrice]: a percentage of the
     * line, a fixed amount off each unit, the free units of each full "buy and
     * get", or what each full bundle saves. Never more than the line comes to.
     */
    fun amountOff(offer: Offer, quantity: Double, unitPrice: Double): Double {
        val line = money(quantity * unitPrice)
        val buy = offer.buyQty
        val free = offer.freeQty
        val bundle = offer.bundlePrice
        val off = when {
            // The free units must be in the cart too: 2 of "buy 2 get 1" takes nothing off.
            buy != null && free != null -> groups(quantity, buy + free) * free * unitPrice
            // A bundle dearer than the units alone takes nothing off; it never adds.
            buy != null && bundle != null -> groups(quantity, buy) * (buy * unitPrice - bundle)
            offer.isPercent -> line * (offer.value.coerceIn(0.0, 100.0) / 100.0)
            else -> offer.value.coerceIn(0.0, unitPrice.coerceAtLeast(0.0)) * quantity
        }
        return money(off.coerceIn(0.0, line.coerceAtLeast(0.0)))
    }

    /**
     * The best running bill amount offer for [goods]: what the lines come to
     * after their own offers, before tax, charges and the manual discount.
     * For these, [Offer.value] with [Offer.isPercent] false is one amount off
     * the whole bill.
     */
    fun bestOnBill(offers: List<Offer>, goods: Double, now: Long): Match? = offers
        .filter { offer ->
            val min = offer.minBill
            min != null && isRunning(offer, now) && goods + ReturnMath.QTY_EPSILON >= min
        }
        .map { offer ->
            val off =
                if (offer.isPercent) goods * (offer.value.coerceIn(0.0, 100.0) / 100.0)
                else offer.value
            Match(offer, money(off.coerceIn(0.0, goods.coerceAtLeast(0.0))))
        }
        .filter { it.amount > 0.0 }
        .maxByOrNull { it.amount }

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
