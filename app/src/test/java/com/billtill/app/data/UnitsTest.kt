package com.billtill.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitsTest {
    @Test
    fun `weights and lengths are asked for, pieces are not`() {
        listOf("kg", "g", "l", "ml", "m", "ft", "sqft", "ton", " KG ").forEach { assertTrue(it, isSoldByMeasure(it)) }
        listOf("pcs", "Box", "dozen", "pack", "sheet", "", "পিস").forEach { assertFalse(it, isSoldByMeasure(it)) }
    }
}
