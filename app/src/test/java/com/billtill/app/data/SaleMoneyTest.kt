package com.billtill.app.data

import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Sale
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the money rules on a bill in SaleMoney.kt. Plain JVM tests: no database, no Android. */
class SaleMoneyTest {

    private val delta = 0.0001

    private fun sale(total: Double, paid: Double, due: Double, exchangeCredit: Double? = null) = Sale(
        invoiceNo = "INV-1",
        createdAt = 0L,
        subTotal = total,
        total = total,
        amountPaid = paid,
        dueAmount = due,
        exchangeCredit = exchangeCredit
    )

    private fun payment(amount: Double) = DuePayment(saleId = 1, amount = amount, dueBefore = amount, createdAt = 0L)

    // ------------------------------------------------------------ dueClearedByReturns

    @Test fun unpaidMoneyThatReturnsTookAwayIsFoundByTheGap() {
        // 100 bill, 60 paid, 0 still owed: the other 40 was cleared by a return.
        assertEquals(40.0, sale(total = 100.0, paid = 60.0, due = 0.0).dueClearedByReturns(), delta)
    }

    @Test fun nothingIsClearedWhileItIsStillOwed() {
        assertEquals(0.0, sale(total = 100.0, paid = 60.0, due = 40.0).dueClearedByReturns(), delta)
    }

    @Test fun aPaidBillHasNothingCleared() {
        assertEquals(0.0, sale(total = 100.0, paid = 100.0, due = 0.0).dueClearedByReturns(), delta)
    }

    @Test fun aPaisaOfRoundingIsNotCounted() {
        assertEquals(0.0, sale(total = 100.0, paid = 99.995, due = 0.0).dueClearedByReturns(), delta)
    }

    @Test fun anOverpaidBillIsNeverNegative() {
        assertEquals(0.0, sale(total = 100.0, paid = 120.0, due = 0.0).dueClearedByReturns(), delta)
    }

    // ------------------------------------------------------------ moneyAtSale

    @Test fun moneyAtSaleLeavesOutLaterPaymentsAndExchangedGoods() {
        val s = sale(total = 100.0, paid = 100.0, due = 0.0, exchangeCredit = 20.0)
        assertEquals(50.0, s.moneyAtSale(listOf(payment(30.0))), delta)
    }

    @Test fun moneyAtSaleWithoutAnExchange() {
        val s = sale(total = 100.0, paid = 100.0, due = 0.0)
        assertEquals(70.0, s.moneyAtSale(listOf(payment(30.0))), delta)
    }

    @Test fun moneyAtSaleAddsSeveralLaterPayments() {
        val s = sale(total = 100.0, paid = 100.0, due = 0.0)
        assertEquals(40.0, s.moneyAtSale(listOf(payment(10.0), payment(20.0), payment(30.0))), delta)
    }

    @Test fun moneyAtSaleWithNoLaterPaymentsIsEverythingPaid() {
        assertEquals(60.0, sale(total = 100.0, paid = 60.0, due = 40.0).moneyAtSale(emptyList()), delta)
    }

    @Test fun moneyAtSaleIsNeverNegative() {
        val s = sale(total = 100.0, paid = 10.0, due = 90.0)
        assertEquals(0.0, s.moneyAtSale(listOf(payment(30.0))), delta)
    }

    // ------------------------------------------------------------ moneyRefunded

    private fun returned(refunded: Double, paid: Double, due: Double) =
        sale(total = 1000.0, paid = paid, due = due).copy(refundedAmount = refunded)

    @Test fun aReturnThatOnlyLoweredTheDueHandedNothingBack() {
        assertEquals(0.0, returned(refunded = 500.0, paid = 400.0, due = 100.0).moneyRefunded(), delta)
    }

    @Test fun whatIsLeftAfterClearingTheDueWasHandedBack() {
        // 600 was owed; an 800 return clears it and hands back 200.
        assertEquals(200.0, returned(refunded = 800.0, paid = 400.0, due = 0.0).moneyRefunded(), delta)
    }

    @Test fun creditUsedInAnExchangeWasNotHandedBack() {
        assertEquals(50.0, returned(refunded = 300.0, paid = 1000.0, due = 0.0).moneyRefunded(usedInExchange = 250.0), delta)
    }
}
