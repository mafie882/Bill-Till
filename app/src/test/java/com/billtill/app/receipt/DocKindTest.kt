package com.billtill.app.receipt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The papers the bill designer lays out: each needs its own key and a consistent field list. Plain JVM. */
class DocKindTest {

    @Test
    fun everyPaperHasItsOwnSettingKey() {
        val keys = DocKind.entries.mapNotNull { it.settingKey }
        assertEquals(keys.size, keys.toSet().size)
        // The sale bill keeps the key it always had, so existing designs still load.
        assertEquals(null, DocKind.SALE_BILL.settingKey)
        assertEquals(DocKind.entries.size - 1, keys.size)
    }

    @Test
    fun placeholdersAreNotRepeated() {
        DocKind.entries.forEach { kind ->
            assertEquals(kind.name, kind.placeholders.size, kind.placeholders.toSet().size)
        }
    }

    @Test
    fun theNumberFieldOfEachPaperIsOffered() {
        DocKind.entries.forEach { kind ->
            assertTrue(kind.name, kind.idField in kind.placeholders)
        }
    }

    @Test
    fun everyPaperCanBePreviewed() {
        DocKind.entries.forEach { assertTrue(it.name, it.previews.isNotEmpty()) }
    }

    @Test
    fun onlyTheSaleBillAndQuotationHaveItems() {
        assertEquals(setOf(DocKind.SALE_BILL, DocKind.QUOTATION), DocKind.entries.filter { it.hasItems }.toSet())
    }
}
