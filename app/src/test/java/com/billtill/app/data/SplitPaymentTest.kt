package com.billtill.app.data

import com.billtill.app.data.entity.Sale
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitPaymentTest {

    private fun cash(amount: Double) = PayPart("Cash", null, amount)
    private fun bank(amount: Double, name: String? = "City Bank") = PayPart("Bank transfer", name, amount)

    private fun ok(toPay: Double, vararg parts: PayPart) = SplitPayment.settle(toPay, parts.toList()) as SplitResult.Ok
    private fun problem(toPay: Double, vararg parts: PayPart) =
        (SplitPayment.settle(toPay, parts.toList()) as SplitResult.Problem).problem
    private fun bkash(amount: Double) = PayPart("Mobile payment", "bKash", amount)
    private fun cheque(amount: Double) = PayPart("Cheque", "IBBL", amount)

    @Test fun cashIsTheMainPartWhereverItIs() {
        val result = ok(1000.0, bank(400.0), cash(600.0))
        assertEquals(cash(600.0), result.main)
        assertEquals(listOf(bank(400.0)), result.others)
        assertEquals(1000.0, result.paid, 0.0)
    }

    @Test fun fourWaysOnOneBill() {
        val result = ok(1000.0, bank(300.0), bkash(200.0), cheque(400.0), cash(100.0))
        assertEquals(cash(100.0), result.main)
        assertEquals(listOf(bank(300.0), bkash(200.0), cheque(400.0)), result.others)
        assertEquals(1000.0, result.paid, 0.0)
    }

    @Test fun twoPeopleMayUseTheSameMethodButCashIsAddedUp() {
        val result = ok(1000.0, bkash(200.0), cash(300.0), bkash(200.0), cash(300.0))
        assertEquals(cash(600.0), result.main)
        assertEquals(listOf(bkash(200.0), bkash(200.0)), result.others)
    }

    @Test fun changeComesOutOfAllTheCash() {
        assertEquals(1100.0, ok(1000.0, bank(800.0), cash(150.0), cash(150.0)).paid, 0.0)
        assertEquals(SplitProblem.CHANGE_NEEDS_CASH, problem(1000.0, bank(800.0), bkash(300.0)))
        assertEquals(SplitProblem.CHANGE_NEEDS_CASH, problem(1000.0, bank(1100.0), cash(100.0)))
    }

    @Test fun everyPaymentNeedsAnAmount() {
        assertEquals(SplitProblem.NEEDS_AMOUNTS, problem(1000.0, cash(1000.0), bank(0.0)))
        assertEquals(SplitProblem.NEEDS_AMOUNTS, problem(1000.0, cash(500.0), bank(500.0), bkash(0.0)))
        assertEquals(SplitProblem.NEEDS_AMOUNTS, problem(1000.0, cash(1000.0)))
    }

    @Test fun onlyBanksServicesAndChequesKeepAName() {
        val result = ok(900.0, PayPart("Card", "IBBL", 300.0), bkash(300.0), cheque(300.0))
        assertEquals(null, result.main.bankName)
        assertEquals(listOf("bKash", "IBBL"), result.others.map { it.bankName })
    }

    @Test fun aBillPaidFourWaysSaysWhatEachTook() {
        val sale = sale(400.0).copy(moreSplits = SplitPayment.encodeMore(listOf(bkash(200.0), cheque(100.0))))
        assertEquals(listOf(cash(300.0), bank(400.0), bkash(200.0), cheque(100.0)), sale.paymentParts(1000.0))
        // Never more than was taken, however the figures came to disagree.
        assertEquals(500.0, sale.paymentParts(500.0).sumOf { it.amount }, 0.0001)
    }

    @Test fun aDamagedListOfPaymentsIsLeftOut() {
        assertEquals(emptyList<PayPart>(), SplitPayment.decodeMore("not json"))
        assertEquals(emptyList<PayPart>(), SplitPayment.decodeMore("[null,{}]"))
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
