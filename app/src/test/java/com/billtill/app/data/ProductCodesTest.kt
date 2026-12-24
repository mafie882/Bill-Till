package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ProductCodesTest {
    @Test
    fun firstSkuIsNumberOne() {
        assertEquals("P-00001", ProductCodes.nextSku(emptyList(), "P-"))
    }

    @Test
    fun countsOnFromTheHighestAndIgnoresTypedSkus() {
        val existing = listOf("P-00002", "p-00007", null, "RICE-5KG", "P-ABC", "P-99999999999", "OUT1-P00040")
        assertEquals("P-00008", ProductCodes.nextSku(existing, "P-"))
    }

    @Test
    fun eachShopCountsItsOwn() {
        assertEquals("P-", ProductCodes.skuPrefix("INV"))
        assertEquals("OUT1-P", ProductCodes.skuPrefix("OUT1"))
        assertEquals("OUT1-P00041", ProductCodes.nextSku(listOf("OUT1-P00040", "P-00090"), "OUT1-P"))
    }

    @Test
    fun goesPastFiveDigits() {
        assertEquals("P-100000", ProductCodes.nextSku(listOf("P-99999"), "P-"))
    }
}
