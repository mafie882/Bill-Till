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

    @Test fun roundedToWholePaisa() {
        assertEquals(3.33, best(offer(10.0), qty = 1.0, price = 33.33)!!, 1e-9)
    }
}
