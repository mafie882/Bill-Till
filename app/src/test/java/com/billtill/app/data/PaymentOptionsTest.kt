package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentOptionsTest {
    @Test fun cashCannotBeSwitchedOffAndOtherStaysLast() {
        assertEquals(
            listOf("Cash", "Bank transfer", "Mobile payment", "Cheque", "Gift card", "Other"),
            PaymentOptions.methods(listOf("Cash", "Card"), listOf("Gift card"))
        )
    }

    @Test fun anOwnMethodCannotRepeatAWordTheAppUses() {
        assertTrue(PaymentOptions.canAdd("Gift card", emptyList()))
        listOf(" ", "cash", "CHEQUE", "Advance", "Exchange", "a||b").forEach {
            assertFalse(it, PaymentOptions.canAdd(it, emptyList()))
        }
        assertFalse(PaymentOptions.canAdd("gift card", listOf("Gift card")))
    }

    @Test fun aMobileServiceHasItsOwnChargeOrTheMethods() {
        val bkash = PaymentRate("Bkash", ChargeType.PERCENT, 1.85)
        val mobile = PaymentRate("Mobile payment", ChargeType.PERCENT, 1.0)
        val rates = listOf(bkash, mobile)
        // The rate set while bKash was a bank still applies.
        assertEquals(bkash, PaymentCharge.rateFor(rates, "Mobile payment", "bKash"))
        assertEquals(mobile, PaymentCharge.rateFor(rates, "Mobile payment", "Nagad"))
        assertEquals(null, PaymentCharge.rateFor(rates, "Cheque", "bKash"))
    }
}
