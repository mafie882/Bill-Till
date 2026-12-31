package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargeLineTest {
    private val quantities = listOf("Rod" to 12.5, "Sheet" to 3.0, "Rod" to 2.0)

    private fun perQuantity(rate: Double, item: String? = null) =
        ChargeLine("Labour", ChargeType.PER_QUANTITY, rate, item)

    @Test fun perQuantityCountsEveryItem() {
        assertEquals(35.0, perQuantity(2.0).resolve(1000.0, quantities), 0.0)
    }

    @Test fun perQuantityCountsOnlyTheChosenItem() {
        assertEquals(72.5, perQuantity(5.0, "Rod").resolve(1000.0, quantities), 0.0)
    }

    @Test fun aChargeOnAnAbsentItemIsNothing() {
        assertEquals(0.0, perQuantity(5.0, "Pipe").resolve(1000.0, quantities), 0.0)
    }

    @Test fun otherTypesIgnoreQuantity() {
        assertEquals(50.0, ChargeLine("VAT", ChargeType.PERCENT, 5.0).resolve(1000.0, quantities), 0.0)
        assertEquals(60.0, ChargeLine("Delivery", ChargeType.FIXED, 60.0).resolve(1000.0, quantities), 0.0)
    }

    @Test fun aSavedPerQuantityChargeComesBack() {
        val charges = listOf(perQuantity(5.0, "Rod"))
        assertEquals(charges, ChargeCodec.decodeLines(ChargeCodec.encodeLines(charges)))
    }
}
