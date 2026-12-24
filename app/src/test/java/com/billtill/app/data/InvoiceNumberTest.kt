package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class InvoiceNumberTest {
    @Test fun usesTheCountAndSuffix() {
        assertEquals("INV-000008-482", DocumentNumbers.nextInvoiceNo("INV", 7, { 482 }, { false }))
    }

    @Test fun skipsANumberAlreadyUsed() {
        val suffixes = mutableListOf(111, 222)
        val number = DocumentNumbers.nextInvoiceNo("INV", 0, { suffixes.removeAt(0) }, { it == "INV-000001-111" })
        assertEquals("INV-000001-222", number)
    }

    @Test fun movesOnWhenEveryTryIsUsed() {
        val number = DocumentNumbers.nextInvoiceNo("OUT1", 0, { 500 }, { it == "OUT1-000001-500" })
        assertEquals("OUT1-000002-500", number)
    }
}
