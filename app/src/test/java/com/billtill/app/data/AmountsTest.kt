package com.billtill.app.data

import com.billtill.app.data.repository.PosRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Checks rounding to the paisa and reading a typed amount (Amounts.kt). */
class AmountsTest {

    private val exact = 0.0

    @Test fun halfAPaisaRoundsUp() {
        assertEquals(125.13, money(2.5 * 50.05), exact)
        assertEquals(1.01, money(1.005), exact)
        assertEquals(0.3, money(0.1 + 0.2), exact)
        assertEquals(-3.0, money(325.0 - 328.0000000001), exact)
    }

    @Test fun printedLinesAddUpToTheTotal() {
        val line = PosRepository.CartLine(null, "Item", 0.335, 100.1, 0.0, 0.0, 0.0)
        assertEquals(33.53, line.lineSubtotal, exact)
        assertEquals(100.59, SaleTotal.of(List(3) { line }, 0.0, emptyList(), 0.0), exact)
    }

    @Test fun aPercentChargeIsInWholePaisa() {
        assertEquals(1.85, ChargeLine("bKash", ChargeType.PERCENT, 1.85).resolve(99.99, emptyList()), exact)
    }

    @Test fun commasAreThousandsOrLakhs() {
        assertEquals(1500.0, parseAmount("1,500")!!, exact)
        assertEquals(150000.0, parseAmount("1,50,000")!!, exact)
        assertEquals(1500000.5, parseAmount("1,500,000.5")!!, exact)
    }

    @Test fun whatCannotBeReadIsRefusedNotGuessed() {
        listOf("1,5", "1,50", "15,0000", "NaN", "Infinity", "1.2.3", "12abc", "", " ", "1e999")
            .forEach { assertNull(it, parseAmount(it)) }
    }

    @Test fun ordinaryNumbersStillRead() {
        assertEquals(12.5, parseAmount(" 12.5 ")!!, exact)
        assertEquals(0.5, parseAmount(".5")!!, exact)
        assertEquals(5.0, parseAmount("5.")!!, exact)
        // How a very large stored price is filled into an edit field.
        assertEquals(10000000.0, parseAmount(10000000.0.toString())!!, exact)
    }
}
