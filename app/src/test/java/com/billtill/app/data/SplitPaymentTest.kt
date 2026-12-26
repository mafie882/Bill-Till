package com.billtill.app.data

import com.billtill.app.data.entity.Sale
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitPaymentTest {

    private fun cash(amount: Double) = PayPart("Cash", null, amount)
    private fun bank(amount: Double, name: String? = "City Bank") = PayPart("Bank transfer", name, amount)

    private fun ok(toPay: Double, a: PayPart, b: PayPart) = SplitPayment.settle(toPay, a, b) as SplitResult.Ok
    private fun problem(toPay: Double, a: PayPart, b: PayPart) =
        (SplitPayment.settle(toPay, a, b) as SplitResult.Problem).problem

    @Test
    fun `cash is the main part whichever box it was typed in`() {
        val split = ok(1000.0, bank(400.0), cash(600.0))
        assertEquals(1000.0, split.paid, 0.001)
        assertEquals(cash(600.0), split.main)
        assertEquals(bank(400.0), split.other)
    }

    @Test
    fun `change comes out of the cash`() {
        assertEquals(1100.0, ok(1000.0, cash(700.0), bank(400.0)).paid, 0.001)
    }

    @Test
    fun `change cannot come from a bank or card`() {
        val card = PayPart("Card", null, 700.0)
        assertEquals(SplitProblem.CHANGE_NEEDS_CASH, problem(1000.0, card, bank(400.0)))
        // All of the cash would come straight back.
        assertEquals(SplitProblem.CHANGE_NEEDS_CASH, problem(1000.0, cash(100.0), bank(1100.0)))
    }

    @Test
    fun `two different methods with money in each`() {
        assertEquals(SplitProblem.NEEDS_TWO, problem(1000.0, cash(1000.0), bank(0.0)))
        assertEquals(SplitProblem.SAME_METHOD, problem(1000.0, cash(500.0), cash(500.0)))
        assertEquals(SplitProblem.SAME_METHOD, problem(1000.0, bank(500.0), bank(500.0, "city bank ")))
        assertEquals(1000.0, ok(1000.0, bank(500.0), bank(500.0, "Brac Bank")).paid, 0.001)
    }

    @Test
    fun `a due bill may be part paid two ways`() {
        assertEquals(500.0, ok(1000.0, cash(300.0), bank(200.0)).paid, 0.001)
    }

    private fun sale(splitAmount: Double?) = Sale(
        invoiceNo = "INV-1", createdAt = 0L, subTotal = 1000.0, total = 1000.0, amountPaid = 1100.0,
        changeDue = 100.0, splitMethod = splitAmount?.let { "Bank transfer" },
        splitBankName = splitAmount?.let { "City Bank" }, splitAmount = splitAmount
    )

    @Test
    fun `a bill's money is divided between its methods`() {
        assertEquals(listOf(cash(600.0), bank(400.0)), sale(400.0).paymentParts(1000.0))
        // As printed: the cash handed over, before change.
        assertEquals(listOf(cash(700.0), bank(400.0)), sale(400.0).paymentParts(1100.0))
        assertEquals(listOf(cash(1000.0)), sale(null).paymentParts(1000.0))
    }
}
