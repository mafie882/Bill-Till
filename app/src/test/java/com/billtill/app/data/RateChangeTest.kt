package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RateChangeTest {

    private val delta = 0.0001

    @Test fun aLoweredRateIsADiscountOnEveryUnit() {
        val list = RateChange.listPrice(100.0, 90.0)
        assertEquals(100.0, list!!, delta)
        assertEquals(30.0, RateChange.discount(list, 90.0, 3.0), delta)
    }

    @Test fun aRaisedRateIsKeptButIsNoDiscount() {
        val list = RateChange.listPrice(100.0, 120.0)
        assertEquals(100.0, list!!, delta)
        assertEquals(0.0, RateChange.discount(list, 120.0, 3.0), delta)
    }

    @Test fun goingBackToTheProductPriceLeavesNoRecord() {
        assertNull(RateChange.listPrice(100.0, 100.0))
        assertEquals(0.0, RateChange.discount(null, 100.0, 3.0), delta)
    }

    @Test fun aProductWithNoPriceHasNothingToDiscount() {
        assertNull(RateChange.listPrice(0.0, 50.0))
    }

    @Test fun theDiscountIsTheDifferenceOfTheRoundedLines() {
        // 2.5 x 10.01 = 25.025 and 2.5 x 9.99 = 24.975, each rounded to the paisa.
        assertEquals(0.05, RateChange.discount(10.01, 9.99, 2.5), delta)
    }
}
