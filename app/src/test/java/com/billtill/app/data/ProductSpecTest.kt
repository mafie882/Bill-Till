package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProductSpecTest {

    private val sheet = ProductSpec(thicknessMm = 1.0, widthMm = 1219.2, lengthMm = 2438.4)

    @Test fun pipeRodAndAngleWeights() {
        val pipe = ProductSpec(shape = Shape.ROUND_PIPE.name, thicknessMm = 2.0, widthMm = 50.0)
        assertEquals(Math.PI * 48 * 2 * 0.00785, sizeKgPerMetre(pipe)!!, 1e-9)
        val rod = ProductSpec(shape = Shape.ROD.name, widthMm = 12.0)
        assertEquals(0.888, sizeKgPerMetre(rod)!!, 0.001)
        val angle = ProductSpec(shape = Shape.ANGLE.name, thicknessMm = 5.0, widthMm = 40.0, heightMm = 40.0)
        assertEquals(375 * 0.00785, sizeKgPerMetre(angle)!!, 1e-9)
    }

    @Test fun specSurvivesSaving() {
        assertEquals(sheet, SpecCodec.decode(SpecCodec.encode(sheet)))
        assertNull(SpecCodec.decode("not json"))
        assertNull(SpecCodec.decode(null))
    }

    @Test fun typedLengths() {
        assertEquals(2590.8, parseLengthMm("8'6\"", LengthUnit.FT)!!, 1e-9)
        assertEquals(152.4, parseLengthMm("6\"", LengthUnit.FT)!!, 1e-9)
        assertEquals(1500.0, parseLengthMm("1.5", LengthUnit.M)!!, 1e-9)
        assertNull(parseLengthMm("abc", LengthUnit.FT))
    }
}
