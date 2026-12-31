package com.billtill.app.data

import com.billtill.app.data.entity.Offer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfferRulesTest {
    private fun offer(
        value: Double,
        percent: Boolean = true,
        uid: String? = "tea",
        category: Long? = null,
        from: Long = 100,
        to: Long = 200,
        active: Boolean = true
    ) = Offer(1, "Offer", uid, category, percent, value, from, to, active)

    private fun best(vararg offers: Offer, qty: Double = 2.0, price: Double = 50.0, now: Long = 150) =
        OfferRules.best(offers.toList(), "tea", 7L, qty, price, now)?.amount

    @Test fun percentOfTheLine() {
        assertEquals(10.0, best(offer(10.0))!!, 1e-9)
    }

    @Test fun amountOffEachUnit() {
        assertEquals(10.0, best(offer(5.0, percent = false))!!, 1e-9)
        assertEquals(7.5, best(offer(5.0, percent = false), qty = 1.5)!!, 1e-9)
    }

    @Test fun neverMoreThanTheLine() {
        assertEquals(100.0, best(offer(80.0, percent = false))!!, 1e-9)
        assertEquals(100.0, best(offer(150.0))!!, 1e-9)
    }

    @Test fun theBiggestOfferWinsAndTheyDoNotAdd() {
        assertEquals(20.0, best(offer(10.0), offer(20.0, uid = null, category = 7L))!!, 1e-9)
    }

    @Test fun onlyItsOwnProductOrCategory() {
        assertNull(best(offer(10.0, uid = "rice")))
        assertNull(best(offer(10.0, uid = null, category = 8L)))
    }

    @Test fun runsFromTheFirstToTheLastMoment() {
        assertNull(best(offer(10.0), now = 99))
        assertEquals(10.0, best(offer(10.0), now = 100)!!, 1e-9)
        assertEquals(10.0, best(offer(10.0), now = 200)!!, 1e-9)
        assertNull(best(offer(10.0), now = 201))
        assertNull(best(offer(10.0, active = false)))
    }

    private fun buyGet(buy: Double, free: Double) = offer(0.0, percent = false).copy(buyQty = buy, freeQty = free)
    private fun bundle(qty: Double, price: Double) = offer(0.0, percent = false).copy(buyQty = qty, bundlePrice = price)

    @Test fun buyTwoGetOneNeedsAllThreeInTheCart() {
        assertNull(best(buyGet(2.0, 1.0), qty = 2.0))
        assertEquals(50.0, best(buyGet(2.0, 1.0), qty = 3.0)!!, 1e-9)
        assertEquals(50.0, best(buyGet(2.0, 1.0), qty = 5.0)!!, 1e-9)
        assertEquals(100.0, best(buyGet(2.0, 1.0), qty = 6.0)!!, 1e-9)
    }

    @Test fun severalForOnePrice() {
        // 3 for 120 at 50 each saves 30 on each full three.
        assertNull(best(bundle(3.0, 120.0), qty = 2.0))
        assertEquals(30.0, best(bundle(3.0, 120.0), qty = 4.0)!!, 1e-9)
        assertEquals(60.0, best(bundle(3.0, 120.0), qty = 7.0)!!, 1e-9)
    }

    @Test fun aDearBundleNeverAddsToTheBill() {
        assertNull(best(bundle(3.0, 200.0), qty = 3.0))
    }

    @Test fun decimalQuantitiesStillMakeFullGroups() {
        // 0.1 + 0.2 comes to a hair over 0.3; three lots of 0.1 must count.
        assertEquals(5.0, best(buyGet(0.2, 0.1), qty = 0.1 + 0.1 + 0.1)!!, 1e-9)
    }

    @Test fun aQuantityOfferCompetesWithAPercentage() {
        assertEquals(50.0, best(offer(10.0), buyGet(2.0, 1.0), qty = 3.0)!!, 1e-9)
        assertEquals(10.0, best(offer(10.0), buyGet(2.0, 1.0), qty = 2.0)!!, 1e-9)
    }

    private fun spend(min: Double, value: Double, percent: Boolean = false) =
        offer(value, percent = percent, uid = null).copy(minBill = min)

    private fun onBill(goods: Double, vararg offers: Offer) =
        OfferRules.bestOnBill(offers.toList(), goods, 150)?.amount

    @Test fun aBillOfferStartsAtItsAmount() {
        assertNull(onBill(1999.99, spend(2000.0, 100.0)))
        assertEquals(100.0, onBill(2000.0, spend(2000.0, 100.0))!!, 1e-9)
        assertEquals(125.0, onBill(2500.0, spend(2000.0, 5.0, percent = true))!!, 1e-9)
    }

    @Test fun onlyTheBiggestBillOfferApplies() {
        assertEquals(300.0, onBill(5000.0, spend(2000.0, 100.0), spend(5000.0, 300.0))!!, 1e-9)
    }

    @Test fun billOffersAndLineOffersStayApart() {
        assertNull(best(spend(10.0, 5.0)))
        assertNull(onBill(5000.0, offer(10.0)))
    }

    @Test fun roundedToWholePaisa() {
        assertEquals(3.33, best(offer(10.0), qty = 1.0, price = 33.33)!!, 1e-9)
    }
}
