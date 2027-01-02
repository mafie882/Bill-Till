package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class InvoiceNumberTest {
    @Test fun usesTheCountAndSuffix() {
        assertEquals("INV-8-482", DocumentNumbers.nextInvoiceNo("INV", 7, { 482 }, { false }))
    }

    @Test fun skipsANumberAlreadyUsed() {
        val suffixes = mutableListOf(111, 222)
        val number = DocumentNumbers.nextInvoiceNo("INV", 0, { suffixes.removeAt(0) }, { it == "INV-1-111" })
        assertEquals("INV-1-222", number)
    }

    @Test fun movesOnWhenEveryTryIsUsed() {
        val number = DocumentNumbers.nextInvoiceNo("OUT1", 0, { 500 }, { it == "OUT1-1-500" })
        assertEquals("OUT1-2-500", number)
    }
}
