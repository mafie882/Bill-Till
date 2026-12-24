package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChargeNamesTest {
    private val builtIn = listOf("Delivery", "Labour")

    @Test fun aNewNameIsRememberedAfterTheBuiltInOnes() {
        val own = ChargeNames.remember(builtIn, emptyList(), "  Crane   hire ")
        assertEquals(listOf("Crane hire"), own)
        assertEquals(listOf("Delivery", "Labour", "Crane hire"), ChargeNames.offered(builtIn, own))
    }

    @Test fun blankAndRepeatedNamesAreNotRemembered() {
        val own = listOf("Crane hire")
        assertEquals(own, ChargeNames.remember(builtIn, own, "   "))
        assertEquals(own, ChargeNames.remember(builtIn, own, "delivery"))
        assertEquals(own, ChargeNames.remember(builtIn, own, "CRANE HIRE"))
    }
}
