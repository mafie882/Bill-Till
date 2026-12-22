package com.openpos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteMathTest {

    /** An 8 ft x 4 ft x 1 mm mild steel sheet. */
    private val sheet = ProductSpec(thicknessMm = 1.0, widthMm = 1219.2, lengthMm = 2438.4)
    private val sheetKg = 2.4384 * 1.2192 * 0.001 * 7850

    private fun byPiece(price: Double = 2000.0) = Priced(sheet, "pcs", price)
    private fun byKg(price: Double = 100.0, tax: Double = 0.0) = Priced(sheet, "kg", price, tax)

    @Test fun weightOfOneSheet() {
        val a = answer(byKg(), Ask.Quantity(1.0, Measure.PIECE))
        assertEquals(sheetKg, a.kg!!, 1e-6)
        assertEquals(32.0, a.sqft!!, 1e-6)
        assertEquals(sheetKg * 100, a.total!!, 0.01)
    }

    @Test fun lengthForOneKilogram() {
        val a = answer(byKg(), Ask.Quantity(1.0, Measure.KG))
        assertEquals(1 / (1.2192 * 7.85), a.metres!!, 1e-6)
    }

    @Test fun anotherSizeOfAPieceIsChargedInProportion() {
        // Half the length and the same width: half a sheet.
        val a = answer(byPiece(), Ask.Quantity(1.0, Measure.PIECE), lengthMm = 1219.2)
        assertEquals(0.5, a.billQty!!, 1e-9)
        assertEquals(1000.0, a.total!!, 1e-6)
        assertTrue(a.proRata)
        // Half the width too: a quarter.
        val b = answer(byPiece(), Ask.Quantity(1.0, Measure.PIECE), widthMm = 609.6, lengthMm = 1219.2)
        assertEquals(0.25, b.billQty!!, 1e-9)
        assertEquals(sheetKg / 4, b.kg!!, 1e-6)
    }

    @Test fun moneyBuysNoMoreThanItPaysFor() {
        val a = answer(byKg(price = 97.0, tax = 5.0), Ask.Money(5000.0))
        assertTrue(a.total!! <= 5000.0)
        assertEquals(5000.0, a.total!!, 0.05)
        assertEquals(a.billQty!!, a.kg!!, 1e-6)
    }

    @Test fun moneyWithACustomSheetSize() {
        val a = answer(byPiece(), Ask.Money(1000.0), lengthMm = 1219.2)
        assertEquals(1.0, a.pieces!!, 1e-6)
        assertEquals(0.5, a.billQty!!, 1e-9)
    }

    @Test fun ownWeightWinsAndScalesWithSize() {
        val own = sheet.copy(ownKg = 22.0, ownKgPer = WeightPer.PIECE.name)
        assertEquals(22.0, ratesFor(own, Measure.KG).convert(1.0, Measure.PIECE, Measure.KG)!!, 1e-9)
        val narrow = ratesFor(own, Measure.KG, widthMm = 609.6)
        assertEquals(11.0, narrow.convert(1.0, Measure.PIECE, Measure.KG)!!, 1e-9)
    }

    @Test fun ownWeightPerPieceWithoutAnyLength() {
        val spec = ProductSpec(shape = Shape.OTHER.name, ownKg = 4.0)
        val a = answer(Priced(spec, "pcs", 500.0), Ask.Quantity(10.0, Measure.KG))
        assertEquals(2.5, a.pieces!!, 1e-9)
        assertNull(a.metres)
    }

    @Test fun pipeRodAndAngleWeights() {
        val pipe = ProductSpec(shape = Shape.ROUND_PIPE.name, thicknessMm = 2.0, widthMm = 50.0)
        assertEquals(Math.PI * 48 * 2 * 0.00785, sizeKgPerMetre(pipe)!!, 1e-9)
        val rod = ProductSpec(shape = Shape.ROD.name, widthMm = 12.0)
        assertEquals(0.888, sizeKgPerMetre(rod)!!, 0.001)
        val angle = ProductSpec(shape = Shape.ANGLE.name, thicknessMm = 5.0, widthMm = 40.0, heightMm = 40.0)
        assertEquals(375 * 0.00785, sizeKgPerMetre(angle)!!, 1e-9)
    }

    @Test fun pricePerOtherMeasures() {
        assertEquals(2000.0 / sheetKg, pricePer(byPiece(), Measure.KG)!!, 1e-6)
        assertEquals(250.0, pricePer(byPiece(), Measure.FOOT)!!, 1e-6)
    }

    @Test fun aProductWithoutDetailsStillAnswersInItsOwnUnit() {
        val item = Priced(null, "box", 40.0)
        val a = answer(item, Ask.Money(100.0))
        assertEquals(2.5, a.billQty!!, 1e-9)
        assertNull(a.kg)
    }

    @Test fun aUnitTheDetailsSayNothingAboutCanStillBeBought() {
        // A "box" of goods that has a size, and a piece with no stated length.
        val box = answer(Priced(sheet, "box", 40.0), Ask.Money(100.0))
        assertEquals(2.5, box.billQty!!, 1e-9)
        val pipe = ProductSpec(shape = Shape.ROUND_PIPE.name, thicknessMm = 2.0, widthMm = 50.0)
        val two = answer(Priced(pipe, "pcs", 300.0), Ask.Quantity(2.0, Measure.PIECE))
        assertEquals(600.0, two.total!!, 1e-9)
    }

    @Test fun typedLengths() {
        assertEquals(2590.8, parseLengthMm("8'6\"", LengthUnit.FT)!!, 1e-9)
        assertEquals(2590.8, parseLengthMm("8'6", LengthUnit.FT)!!, 1e-9)
        assertEquals(152.4, parseLengthMm("6\"", LengthUnit.FT)!!, 1e-9)
        assertEquals(1500.0, parseLengthMm("1.5", LengthUnit.M)!!, 1e-9)
        assertNull(parseLengthMm("abc", LengthUnit.FT))
        assertEquals(listOf("8x4", "6 x 3"), parseSizes("8x4, 6 x 3, junk").map { it.label })
    }

    @Test fun specSurvivesSaving() {
        assertEquals(sheet, SpecCodec.decode(SpecCodec.encode(sheet)))
        assertNull(SpecCodec.decode("not json"))
        assertNull(SpecCodec.decode(null))
    }
}
