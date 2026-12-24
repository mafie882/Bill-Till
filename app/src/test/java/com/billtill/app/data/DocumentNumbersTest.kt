package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the receipt-number rules in DocumentNumbers.kt. Plain JVM tests: no database, no Android. */
class DocumentNumbersTest {

    // ------------------------------------------------------------ advance orders

    @Test fun firstAdvanceOrderIsOne() {
        assertEquals("ADV-0001", DocumentNumbers.nextAdvanceOrderNo(emptyList()))
    }

    @Test fun advanceOrdersCountUpOneByOne() {
        assertEquals("ADV-0002", DocumentNumbers.nextAdvanceOrderNo(listOf("ADV-0001")))
        assertEquals("ADV-0003", DocumentNumbers.nextAdvanceOrderNo(listOf("ADV-0001", "ADV-0002")))
    }

    @Test fun advanceNumberIsHighestPlusOneNotCountPlusOne() {
        // ADV-0002 was deleted: two rows, so count + 1 would hand out ADV-0003 again.
        assertEquals("ADV-0004", DocumentNumbers.nextAdvanceOrderNo(listOf("ADV-0001", "ADV-0003")))
    }

    @Test fun advanceIgnoresRowsWithNoParsableNumber() {
        val existing = listOf(null, "", "   ", "ADV-", "ADV-x", "INV-0009", "PAY-000050", "ADV-0002")
        assertEquals("ADV-0003", DocumentNumbers.nextAdvanceOrderNo(existing))
        assertEquals("ADV-0001", DocumentNumbers.nextAdvanceOrderNo(listOf(null, "", "ADV-", "ADV-x")))
    }

    @Test fun advanceToleratesCaseAndSpaces() {
        assertEquals("ADV-0006", DocumentNumbers.nextAdvanceOrderNo(listOf(" adv-0005 ")))
    }

    @Test fun advanceKeepsGrowingPastFourDigits() {
        assertEquals("ADV-10000", DocumentNumbers.nextAdvanceOrderNo(listOf("ADV-9999")))
    }

    @Test fun advanceIgnoresAbsurdlyLongNumbers() {
        assertEquals("ADV-0001", DocumentNumbers.nextAdvanceOrderNo(listOf("ADV-99999999999")))
    }

    // ------------------------------------------------------------ due payments

    @Test fun firstPaymentReceiptIsOne() {
        assertEquals("PAY-000001", DocumentNumbers.nextDuePaymentReceiptNo(emptyList()))
    }

    @Test fun paymentNumberIsHighestPlusOneNotCountPlusOne() {
        assertEquals("PAY-000013", DocumentNumbers.nextDuePaymentReceiptNo(listOf("PAY-000012", "PAY-000003")))
        // PAY-000002 was deleted: two rows, so count + 1 would hand out PAY-000003 again.
        assertEquals("PAY-000004", DocumentNumbers.nextDuePaymentReceiptNo(listOf("PAY-000001", "PAY-000003")))
    }

    @Test fun paymentIgnoresRowsWithNoNumber() {
        // Payments recorded before v7 have no row at all, and a receipt number can be null.
        val existing = listOf(null, "", "PAY-", "ADV-0007", "PAY-000004")
        assertEquals("PAY-000005", DocumentNumbers.nextDuePaymentReceiptNo(existing))
    }

    @Test fun paymentKeepsGrowingPastSixDigits() {
        assertEquals("PAY-1000000", DocumentNumbers.nextDuePaymentReceiptNo(listOf("PAY-999999")))
    }
}
