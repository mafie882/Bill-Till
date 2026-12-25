package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LabelRulesTest {
    @Test
    fun newCodeIsTenDigitsStartingWithTwo() {
        val random = Random(1)
        repeat(200) {
            val code = LabelRules.newCode(random)
            assertEquals(10, code.length)
            assertTrue(code.startsWith("2"))
            assertTrue(code.all { it in '0'..'9' })
        }
    }

    @Test
    fun usualCodesPrintBothWays() {
        for (code in listOf("2123456789", "8901234567890", "ABC-123")) {
            assertTrue(code, LabelRules.canPrint(code, LabelCode.BARCODE))
            assertTrue(code, LabelRules.canPrint(code, LabelCode.QR))
        }
    }

    @Test
    fun banglaOrVeryLongTextNeedsQr() {
        for (code in listOf("পণ্য১", "A-VERY-LONG-PRODUCT-CODE-0001")) {
            assertNull(LabelRules.barcodeBars(code))
            assertNotNull(LabelRules.qrCells(code))
        }
    }

    @Test
    fun blankPrintsNothing() {
        assertFalse(LabelRules.canPrint(" ", LabelCode.BARCODE))
        assertFalse(LabelRules.canPrint("", LabelCode.QR))
    }

    @Test
    fun selectAllKeepsCountsAndStopsAtTheLimit() {
        assertEquals(listOf(1L, 3L), LabelRules.toSelect(listOf(1L, 2L, 3L), mapOf(2L to 5)))
        assertEquals(listOf(1L), LabelRules.toSelect(listOf(1L, 2L), mapOf(9L to LabelRules.MAX_LABELS - 1)))
        assertTrue(LabelRules.toSelect(listOf(1L), mapOf(9L to LabelRules.MAX_LABELS + 5)).isEmpty())
    }

    @Test
    fun fitCountCountsWholeCells() {
        assertEquals(3, LabelRules.fitCount(190f, 48f, 3f))
        assertEquals(2, LabelRules.fitCount(99f, 48f, 3f))
        assertEquals(1, LabelRules.fitCount(10f, 48f, 3f))
    }
}
