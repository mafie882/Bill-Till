package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentChargeTest {
    private val bkash = PaymentRate("Bkash", ChargeType.PERCENT, 1.85)
    private val bank = PaymentRate("Bank transfer", ChargeType.FIXED, 10.0)
    private val rates = listOf(bkash, bank)

    @Test fun onlyTheAmountPaidThatWayIsCharged() {
        assertEquals(11.10, PaymentCharge.on(bkash, 600.0), 0.0001)
        assertEquals(10.0, PaymentCharge.on(bank, 600.0), 0.0001)
    }

    @Test fun halvesRoundUp() {
        assertEquals(1.01, PaymentCharge.on(PaymentRate("Nagad", ChargeType.PERCENT, 1.005), 100.0), 0.0001)
    }

    @Test fun nothingPaidIsNoCharge() {
        assertEquals(0.0, PaymentCharge.on(bank, 0.0), 0.0001)
        assertEquals(0.0, PaymentCharge.on(null, 600.0), 0.0001)
    }

    @Test fun aBankUsesItsOwnRateOrTheBankTransferOne() {
        assertEquals(bkash, PaymentCharge.rateFor(rates, "Bank transfer", "bkash "))
        assertEquals(bank, PaymentCharge.rateFor(rates, "Bank transfer", "IBBL"))
        assertEquals(bank, PaymentCharge.rateFor(rates, "Bank transfer", ""))
        assertNull(PaymentCharge.rateFor(rates, "Card", null))
        assertNull(PaymentCharge.rateFor(rates + PaymentRate("Cash", ChargeType.FIXED, 5.0), "Cash", null))
    }

    @Test fun ratesAreSavedReplacedAndRemoved() {
        assertEquals(rates, PaymentCharge.decode(PaymentCharge.encode(rates)))
        val changed = PaymentCharge.with(rates, "BKASH", bkash.copy(value = 2.0))
        assertEquals(2.0, PaymentCharge.rateFor(changed, "Bank transfer", "Bkash")!!.value, 0.0001)
        assertEquals(2, changed.size)
        assertEquals(listOf(bank), PaymentCharge.with(rates, "Bkash", null))
        assertEquals(emptyList<PaymentRate>(), PaymentCharge.decode("junk"))
    }

    @Test fun aTypedChargeReplacesTheRateAndZeroWaivesIt() {
        assertEquals(11.10, PaymentCharge.charge(bkash, "", 600.0), 0.0001)
        assertEquals(5.0, PaymentCharge.charge(bkash, "5", 600.0), 0.0001)
        assertEquals(0.0, PaymentCharge.charge(bkash, "0", 600.0), 0.0001)
        assertEquals(0.0, PaymentCharge.charge(bkash, "5", 0.0), 0.0001)
        assertEquals(0.0, PaymentCharge.charge(null, "5", 600.0), 0.0001)
    }

    @Test fun aCatalogReplacesSameNamedRatesAndKeepsTheOthers() {
        val merged = PaymentCharge.merge(
            rates, listOf(bkash.copy(name = "BKASH", value = 2.0), bank, PaymentRate("Nagad", ChargeType.PERCENT, 1.0))
        )
        assertEquals(1, merged.added)
        assertEquals(1, merged.changed)
        assertEquals(listOf("Bank transfer", "BKASH", "Nagad"), merged.rates.map { it.name })
        assertEquals(rates, PaymentCharge.merge(rates, emptyList()).rates)
    }
}
