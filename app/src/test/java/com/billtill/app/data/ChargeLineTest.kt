package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargeLineTest {
    private val lines = listOf(
        ChargedLine("Rod", 12.5, 500.0), ChargedLine("Sheet", 3.0, 400.0), ChargedLine("Rod", 2.0, 100.0)
    )

    private fun perQuantity(rate: Double, vararg items: String) =
        ChargeLine("Labour", ChargeType.PER_QUANTITY, rate, items.toList().ifEmpty { null })

    @Test fun perQuantityCountsEveryItem() {
        assertEquals(35.0, perQuantity(2.0).resolve(1000.0, lines), 0.0)
    }

    @Test fun perQuantityCountsOnlyTheChosenItem() {
        assertEquals(72.5, perQuantity(5.0, "Rod").resolve(1000.0, lines), 0.0)
    }

    @Test fun aChargeOnAnAbsentItemIsNothing() {
        assertEquals(0.0, perQuantity(5.0, "Pipe").resolve(1000.0, lines), 0.0)
    }

    @Test fun otherTypesIgnoreQuantity() {
        assertEquals(50.0, ChargeLine("VAT", ChargeType.PERCENT, 5.0).resolve(1000.0, lines), 0.0)
        assertEquals(60.0, ChargeLine("Delivery", ChargeType.FIXED, 60.0).resolve(1000.0, lines), 0.0)
    }

    @Test fun aSavedPerQuantityChargeComesBack() {
        val charges = listOf(perQuantity(5.0, "Rod"))
        assertEquals(charges, ChargeCodec.decodeLines(ChargeCodec.encodeLines(charges)))
    }

    @Test fun aPercentOnChosenItemsTakesOnlyTheirAmount() {
        val charge = ChargeLine("Cutting", ChargeType.PERCENT, 10.0, listOf("Rod"))
        assertEquals(60.0, charge.resolve(1000.0, lines), 0.0)
    }

    @Test fun severalItemsCanBeChosen() {
        assertEquals(35.0, perQuantity(2.0, "Rod", "Sheet").resolve(1000.0, lines), 0.0)
    }

    @Test fun aRemovedItemLeavesTheCharge() {
        val charge = perQuantity(2.0, "Rod", "Sheet")
        assertEquals(listOf("Sheet"), charge.keptFor(setOf("Sheet"))?.items)
        assertEquals(null, charge.keptFor(setOf("Pipe")))
    }
}
