package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the return, refund and exchange sums in ReturnMath.kt. Plain JVM tests: no database, no Android. */
class ReturnMathTest {

    private val delta = 0.0001

    // ------------------------------------------------------------ round2 and BillLine

    @Test fun round2KeepsTwoDecimals() {
        assertEquals(10.46, ReturnMath.round2(10.456), delta)
        assertEquals(0.0, ReturnMath.round2(0.004), delta)
        assertEquals(33.33, ReturnMath.round2(33.3333333), delta)
    }

    @Test fun lineGrossIncludesTaxAfterLineDiscount() {
        assertEquals(220.0, BillLine(1, 2.0, 100.0, taxPercent = 10.0).gross, delta)
        assertEquals(99.0, BillLine(1, 1.0, 100.0, lineDiscount = 10.0, taxPercent = 10.0).gross, delta)
    }

    // ------------------------------------------------------------ goodsPaid

    @Test fun roundedBillGivesBackWhatWasPaid() {
        // 328 rounded down to 325: the goods were paid for with 325, not 328.
        val lines = listOf(BillLine(1, 1.0, 328.0))
        assertEquals(325.0, ReturnMath.goodsPaid(lines, orderDiscount = 0.0, chargesTotal = 0.0, total = 325.0), delta)
    }

    @Test fun orderDiscountComesOffTheGoods() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        assertEquals(90.0, ReturnMath.goodsPaid(lines, orderDiscount = 10.0, chargesTotal = 0.0, total = 90.0), delta)
    }

    @Test fun extraChargesAreNotPaidForGoods() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        assertEquals(100.0, ReturnMath.goodsPaid(lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0), delta)
    }

    @Test fun goodsPaidIsZeroWhenNothingWasPaid() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        assertEquals(0.0, ReturnMath.goodsPaid(lines, 0.0, 0.0, total = 0.0), delta)
        assertEquals(0.0, ReturnMath.goodsPaid(emptyList(), 0.0, 0.0, total = 50.0), delta)
    }

    // ------------------------------------------------------------ returnValue

    @Test fun returningOneUnitOfOneLine() {
        val lines = listOf(BillLine(1, 2.0, 50.0), BillLine(2, 1.0, 100.0))
        val value = ReturnMath.returnValue(
            lines, orderDiscount = 0.0, chargesTotal = 0.0, total = 200.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0,
            returnedBefore = emptyMap(), returningNow = mapOf(1L to 1.0),
            includeCharges = false
        )
        assertEquals(50.0, value, delta)
    }

    @Test fun smallReturnsAddUpToExactlyTheBill() {
        // 100 for 3 units: 33.33 + 33.34 + 33.33, with no stray paisa left over.
        val lines = listOf(BillLine(1, 3.0, 100.0 / 3.0))
        fun value(before: Double, refunded: Double) = ReturnMath.returnValue(
            lines, orderDiscount = 0.0, chargesTotal = 0.0, total = 100.0,
            alreadyRefunded = refunded, chargesRecorded = 0.0,
            returnedBefore = if (before > 0.0) mapOf(1L to before) else emptyMap(),
            returningNow = mapOf(1L to 1.0),
            includeCharges = false
        )
        val first = value(before = 0.0, refunded = 0.0)
        val second = value(before = 1.0, refunded = first)
        val third = value(before = 2.0, refunded = first + second)
        assertEquals(33.33, first, delta)
        assertEquals(33.34, second, delta)
        assertEquals(33.33, third, delta)
        assertEquals(100.0, first + second + third, delta)
    }

    @Test fun neverMoreThanIsLeftOfTheBill() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val value = ReturnMath.returnValue(
            lines, 0.0, 0.0, total = 100.0,
            alreadyRefunded = 80.0, chargesRecorded = 0.0,
            returnedBefore = emptyMap(), returningNow = mapOf(1L to 1.0),
            includeCharges = false
        )
        assertEquals(20.0, value, delta)
    }

    @Test fun returningNothingIsWorthNothing() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val value = ReturnMath.returnValue(
            lines, 0.0, 0.0, total = 100.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0,
            returnedBefore = emptyMap(), returningNow = emptyMap(),
            includeCharges = false
        )
        assertEquals(0.0, value, delta)
    }

    @Test fun cannotReturnMoreUnitsThanWereSold() {
        val lines = listOf(BillLine(1, 2.0, 50.0))
        val value = ReturnMath.returnValue(
            lines, 0.0, 0.0, total = 100.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0,
            returnedBefore = emptyMap(), returningNow = mapOf(1L to 5.0),
            includeCharges = false
        )
        assertEquals(100.0, value, delta)
    }

    // ------------------------------------------------------------ extra charges

    @Test fun chargesAreGivenBackOnlyWhenTicked() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        fun value(includeCharges: Boolean) = ReturnMath.returnValue(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0,
            returnedBefore = emptyMap(), returningNow = mapOf(1L to 1.0),
            includeCharges = includeCharges
        )
        assertEquals(100.0, value(false), delta)
        assertEquals(120.0, value(true), delta)
    }

    @Test fun chargesLeftIsAllOfThemBeforeAnyReturn() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val left = ReturnMath.chargesLeft(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0, returnedBefore = emptyMap()
        )
        assertEquals(20.0, left, delta)
    }

    @Test fun chargesAreNotGivenBackTwice() {
        val lines = listOf(BillLine(1, 2.0, 50.0))
        // The first return took one unit and the 20 of charges: 50 + 20 refunded.
        val left = ReturnMath.chargesLeft(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 70.0, chargesRecorded = 20.0, returnedBefore = mapOf(1L to 1.0)
        )
        assertEquals(0.0, left, delta)
    }

    @Test fun olderReturnsWithoutARecordedFigureStillCountChargesAsGiven() {
        // Made before the running figure was saved: 120 refunded for goods worth 100 can only include the charges.
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val left = ReturnMath.chargesLeft(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 120.0, chargesRecorded = 0.0, returnedBefore = mapOf(1L to 1.0)
        )
        assertEquals(0.0, left, delta)
    }

    @Test fun chargesBackToDateAddsWhatTheCreditGoesBeyondTheGoods() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val figure = ReturnMath.chargesBackToDate(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0, returnedBefore = emptyMap(),
            credit = 120.0, goodsValue = 100.0
        )
        assertEquals(20.0, figure, delta)
    }

    @Test fun chargesBackToDateStaysWhenOnlyGoodsCameBack() {
        val lines = listOf(BillLine(1, 1.0, 100.0))
        val figure = ReturnMath.chargesBackToDate(
            lines, orderDiscount = 0.0, chargesTotal = 20.0, total = 120.0,
            alreadyRefunded = 0.0, chargesRecorded = 0.0, returnedBefore = emptyMap(),
            credit = 100.0, goodsValue = 100.0
        )
        assertEquals(0.0, figure, delta)
    }

    // ------------------------------------------------------------ credit

    @Test fun fullRefundGivesTheWholeValue() {
        assertEquals(100.0, ReturnMath.credit(100.0, RefundType.FULL, 0.0), delta)
    }

    @Test fun partialRefundIsWhatWasTypedButNeverMoreThanTheValue() {
        assertEquals(40.0, ReturnMath.credit(100.0, RefundType.PARTIAL, 40.0), delta)
        assertEquals(100.0, ReturnMath.credit(100.0, RefundType.PARTIAL, 150.0), delta)
        assertEquals(0.0, ReturnMath.credit(100.0, RefundType.PARTIAL, -5.0), delta)
    }

    @Test fun percentageIsTakenOff() {
        assertEquals(90.0, ReturnMath.credit(100.0, RefundType.DEDUCT_PERCENT, 10.0), delta)
        assertEquals(0.0, ReturnMath.credit(100.0, RefundType.DEDUCT_PERCENT, 250.0), delta)
        assertEquals(100.0, ReturnMath.credit(100.0, RefundType.DEDUCT_PERCENT, -10.0), delta)
    }

    // ------------------------------------------------------------ split

    @Test fun creditClearsWhatIsStillOwedFirst() {
        val split = ReturnMath.split(credit = 100.0, due = 30.0)
        assertEquals(30.0, split.dueCancelled, delta)
        assertEquals(0.0, split.exchangeCredit, delta)
        assertEquals(70.0, split.cashBack, delta)
        assertEquals(0.0, split.toPay, delta)
    }

    @Test fun anExchangeIsPaidForBeforeAnyMoneyGoesBack() {
        val split = ReturnMath.split(credit = 100.0, due = 30.0, newItemsTotal = 50.0)
        assertEquals(30.0, split.dueCancelled, delta)
        assertEquals(50.0, split.exchangeCredit, delta)
        assertEquals(20.0, split.cashBack, delta)
        assertEquals(0.0, split.toPay, delta)
    }

    @Test fun theCustomerPaysTheRestOfTheNewItems() {
        val split = ReturnMath.split(credit = 100.0, due = 0.0, newItemsTotal = 150.0)
        assertEquals(0.0, split.dueCancelled, delta)
        assertEquals(100.0, split.exchangeCredit, delta)
        assertEquals(0.0, split.cashBack, delta)
        assertEquals(50.0, split.toPay, delta)
    }

    @Test fun creditSmallerThanTheDueAllGoesToTheDue() {
        val split = ReturnMath.split(credit = 50.0, due = 80.0, newItemsTotal = 20.0)
        assertEquals(50.0, split.dueCancelled, delta)
        assertEquals(0.0, split.exchangeCredit, delta)
        assertEquals(0.0, split.cashBack, delta)
        assertEquals(20.0, split.toPay, delta)
    }

    @Test fun aNegativeDueCountsAsNone() {
        val split = ReturnMath.split(credit = 40.0, due = -10.0)
        assertEquals(0.0, split.dueCancelled, delta)
        assertEquals(40.0, split.cashBack, delta)
    }

    @Test fun thePartsAlwaysAddUpToTheCredit() {
        val cases = listOf(
            Triple(100.0, 30.0, 50.0),
            Triple(100.0, 0.0, 150.0),
            Triple(50.0, 80.0, 20.0),
            Triple(75.5, 10.25, 20.0),
            Triple(0.0, 10.0, 10.0)
        )
        for ((credit, due, newItems) in cases) {
            val split = ReturnMath.split(credit, due, newItems)
            assertEquals(credit, split.dueCancelled + split.exchangeCredit + split.cashBack, delta)
        }
    }

    @Test fun aTinyAmountLeftToPayIsDropped() {
        val split = ReturnMath.split(credit = 99.996, due = 0.0, newItemsTotal = 100.0)
        assertEquals(0.0, split.toPay, delta)
    }
}
