package com.openpos.app.receipt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the plain-Kotlin rules in DesignRules.kt and DesignLibrary.kt. No Android. */
class DesignRulesTest {

    private fun block(id: String, y: Float, height: Float = 20f, x: Float = 8f) =
        BillElement(id = id, type = ElementType.TEXT, x = x, y = y, width = 100f, height = height)

    // ------------------------------------------------- letter case

    @Test fun upperAndLowerCase() {
        assertEquals("RICE & DAL", TextTools.applyCase("Rice & Dal", TextCase.UPPER))
        assertEquals("rice & dal", TextTools.applyCase("Rice & Dal", TextCase.LOWER))
    }

    @Test fun asTypedChangesNothing() {
        assertEquals("rIcE", TextTools.applyCase("rIcE", TextCase.AS_TYPED))
    }

    @Test fun titleCaseCapitalisesEachWord() {
        assertEquals("Rice & Dal-Mix", TextTools.applyCase("rice & dal-mix", TextCase.TITLE))
        assertEquals("Total Amount", TextTools.applyCase("TOTAL AMOUNT", TextCase.TITLE))
    }

    @Test fun titleCaseLeavesDigitsAndApostrophesInsideAWord() {
        assertEquals("1st Prize", TextTools.applyCase("1ST prize", TextCase.TITLE))
        assertEquals("Don't Stop", TextTools.applyCase("don't stop", TextCase.TITLE))
        assertEquals("A4 Paper", TextTools.applyCase("a4 paper", TextCase.TITLE))
    }

    @Test fun titleCaseStartsAWordAfterTheSplitMarker() {
        assertEquals("Left||Right", TextTools.applyCase("left||right", TextCase.TITLE))
    }

    @Test fun textWithoutLettersIsNotChanged() {
        assertEquals("\u09F3 1,200.00", TextTools.applyCase("\u09F3 1,200.00", TextCase.TITLE))
    }

    // ------------------------------------------------- moving a block up or down

    private fun List<BillElement>.yOf(id: String) = first { it.id == id }.y

    @Test fun movingABlockUpTradesPlacesWithTheOneAbove() {
        val list = listOf(block("a", 0f, 20f), block("b", 30f, 40f), block("c", 80f, 20f))
        val moved = BlockOrder.move(list, "b", -1)
        assertEquals(0f, moved.yOf("b"), 0f)
        // a drops under b, keeping the 10-dot gap there was between them.
        assertEquals(50f, moved.yOf("a"), 0f)
        assertEquals(80f, moved.yOf("c"), 0f)
    }

    @Test fun movingABlockDownGivesTheSameResult() {
        val list = listOf(block("a", 0f, 20f), block("b", 30f, 40f), block("c", 80f, 20f))
        assertEquals(BlockOrder.move(list, "b", -1), BlockOrder.move(list, "a", 1))
    }

    @Test fun theBlockBelowEndsWhereTheOldPairEnded() {
        val list = listOf(block("a", 0f, 20f), block("b", 30f, 40f), block("c", 80f, 20f))
        val moved = BlockOrder.move(list, "a", 1)
        val bottom = moved.filter { it.id == "a" || it.id == "b" }.maxOf { it.y + it.height }
        assertEquals(70f, bottom, 0f) // as before: b ended at 30 + 40
    }

    @Test fun theFirstBlockCannotGoUpAndTheLastCannotGoDown() {
        val list = listOf(block("a", 0f), block("b", 30f))
        assertSame(list, BlockOrder.move(list, "a", -1))
        assertSame(list, BlockOrder.move(list, "b", 1))
    }

    @Test fun anUnknownBlockOrNoDirectionChangesNothing() {
        val list = listOf(block("a", 0f), block("b", 30f))
        assertSame(list, BlockOrder.move(list, "zzz", 1))
        assertSame(list, BlockOrder.move(list, "a", 0))
    }

    @Test fun theListKeepsItsDrawingOrder() {
        val list = listOf(block("a", 0f), block("b", 30f), block("c", 60f))
        assertEquals(listOf("a", "b", "c"), BlockOrder.move(list, "c", -1).map { it.id })
    }

    // ------------------------------------------------- show only when

    private fun tags(
        voided: Boolean = false, paid: Boolean = true, discount: Boolean = false,
        refund: Boolean = false, customer: Boolean = false
    ) = BillRules.tags(voided, paid, discount, refund, customer)

    @Test fun aPaidBillMeetsPaidAndNotDue() {
        val t = tags(paid = true)
        assertTrue(BillRules.shows(ShowWhen.PAID, t))
        assertFalse(BillRules.shows(ShowWhen.DUE, t))
    }

    @Test fun aBillWithMoneyOwedMeetsDue() {
        val t = tags(paid = false)
        assertTrue(BillRules.shows(ShowWhen.DUE, t))
        assertFalse(BillRules.shows(ShowWhen.PAID, t))
    }

    @Test fun aVoidedBillIsNeitherPaidNorDue() {
        val t = tags(voided = true, paid = true)
        assertTrue(BillRules.shows(ShowWhen.VOIDED, t))
        assertFalse(BillRules.shows(ShowWhen.PAID, t))
        assertFalse(BillRules.shows(ShowWhen.DUE, t))
        assertFalse(BillRules.shows(ShowWhen.VOIDED, tags()))
    }

    @Test fun discountRefundAndCustomerConditions() {
        assertTrue(BillRules.shows(ShowWhen.HAS_DISCOUNT, tags(discount = true)))
        assertFalse(BillRules.shows(ShowWhen.HAS_DISCOUNT, tags()))
        assertTrue(BillRules.shows(ShowWhen.HAS_REFUND, tags(refund = true)))
        assertFalse(BillRules.shows(ShowWhen.HAS_REFUND, tags()))
        assertTrue(BillRules.shows(ShowWhen.HAS_CUSTOMER, tags(customer = true)))
        assertFalse(BillRules.shows(ShowWhen.HAS_CUSTOMER, tags()))
    }

    @Test fun aBlockWithNoConditionAlwaysShows() {
        assertTrue(BillRules.shows(ShowWhen.ALWAYS, emptySet()))
        ShowWhen.entries.forEach { assertTrue(BillRules.shows(ShowWhen.ALWAYS, tags(voided = it == ShowWhen.VOIDED))) }
    }

    // ------------------------------------------------- the list of named designs

    private val design = ReceiptTemplate(elements = listOf(block("a", 8f)), canvasHeightDp = 55f)

    @Test fun aSavedDesignGoesFirst() {
        val one = DesignLibrary.with(emptyList(), "Shop copy", design, now = 1L)!!
        val two = DesignLibrary.with(one, "Customer copy", design, now = 2L)!!
        assertEquals(listOf("Customer copy", "Shop copy"), two.map { it.name })
        assertEquals(2L, two.first().savedAt)
    }

    @Test fun theSameNameInAnyLetterCaseReplacesTheOldOne() {
        val one = DesignLibrary.with(emptyList(), "Shop copy", design, now = 1L)!!
        assertTrue(DesignLibrary.replaces(one, " shop  COPY "))
        val two = DesignLibrary.with(one, "SHOP COPY", design.copy(feedMm = 5), now = 2L)!!
        assertEquals(1, two.size)
        assertEquals("SHOP COPY", two.single().name)
        assertEquals(5, two.single().template.feedMm)
    }

    @Test fun aBlankNameIsRefused() {
        assertNull(DesignLibrary.with(emptyList(), "   ", design, now = 1L))
    }

    @Test fun namesAreTidied() {
        assertEquals("Shop copy", DesignLibrary.cleanName("  Shop    copy \n"))
        assertEquals(DesignLibrary.MAX_NAME, DesignLibrary.cleanName("x".repeat(200)).length)
    }

    @Test fun aFullListTakesNoNewNameButStillReplaces() {
        var list = emptyList<SavedDesign>()
        for (n in 1..DesignLibrary.MAX_DESIGNS) list = DesignLibrary.with(list, "Design $n", design, now = n.toLong())!!
        assertNull(DesignLibrary.with(list, "One too many", design, now = 99L))
        assertEquals(DesignLibrary.MAX_DESIGNS, DesignLibrary.with(list, "design 3", design, now = 99L)!!.size)
    }

    @Test fun deletingRemovesOnlyThatDesign() {
        val list = DesignLibrary.with(DesignLibrary.with(emptyList(), "A", design, 1L)!!, "B", design, 2L)!!
        assertEquals(listOf("B"), DesignLibrary.without(list, "A").map { it.name })
    }

    @Test fun theListSurvivesBeingStored() {
        val list = DesignLibrary.with(emptyList(), "Shop copy", design, now = 7L)!!
        val back = DesignLibrary.decode(DesignLibrary.encode(list))
        assertEquals(1, back.size)
        assertEquals("Shop copy", back.single().name)
        assertEquals(7L, back.single().savedAt)
        assertEquals(design.elements, back.single().template.elements)
    }

    @Test fun nothingOrJunkStoredMeansNoDesigns() {
        assertTrue(DesignLibrary.decode(null).isEmpty())
        assertTrue(DesignLibrary.decode("").isEmpty())
        assertTrue(DesignLibrary.decode("{ not a list").isEmpty())
    }

    @Test fun designsReadBackAreMadeSafe() {
        val wild = design.copy(elements = listOf(block("a", 8f).copy(fontSize = 9999f)))
        val back = DesignLibrary.decode(DesignLibrary.encode(listOf(SavedDesign("Wild", 1L, wild))))
        assertEquals(96f, back.single().template.elements.single().fontSize, 0f)
    }
}
