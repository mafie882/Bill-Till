package com.billtill.app.data

import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvanceMathTest {
    private val order = AdvanceOrder(
        orderNo = "ADV-0001", customerName = "A", itemsDescription = "rod",
        totalEstimate = 1000.0, advanceAmount = 300.0, createdAt = 100L
    )

    private fun bill(credit: Double, voided: Boolean = false, at: Long = 200L, no: String = "ADV-0001") = Sale(
        invoiceNo = "INV-1", createdAt = at, subTotal = 1000.0, total = 1000.0, amountPaid = 1000.0,
        changeDue = 0.0, paymentMethod = "Cash", advanceCredit = credit, advanceOrderNo = no, isVoided = voided
    )

    @Test fun nothingUsedHoldsItAll() = assertEquals(300.0, AdvanceMath.held(order, emptyList()), 0.0)

    @Test fun aBillUsesIt() = assertEquals(100.0, AdvanceMath.held(order, listOf(bill(200.0))), 0.0)

    @Test fun aVoidedBillGivesItBack() =
        assertEquals(300.0, AdvanceMath.held(order, listOf(bill(300.0, voided = true))), 0.0)

    @Test fun otherOrdersAndOlderBillsDontCount() = assertEquals(
        300.0, AdvanceMath.held(order, listOf(bill(50.0, no = "ADV-0002"), bill(50.0, at = 50L))), 0.0
    )

    @Test fun neverMoreThanTheBillOrWhatIsHeld() {
        assertEquals(250.0, AdvanceMath.applied(300.0, 250.0), 0.0)
        assertEquals(300.0, AdvanceMath.applied(300.0, 1000.0), 0.0)
        assertEquals(0.0, AdvanceMath.applied(0.0, 1000.0), 0.0)
    }

    @Test fun handBackAndDeleteRules() {
        assertEquals(0.0, AdvanceMath.held(order.copy(givenBackAmount = 300.0, givenBackAt = 1L), emptyList()), 0.0)
        assertTrue(AdvanceMath.canGiveBack(order, 300.0, usedOnBill = false))
        assertFalse(AdvanceMath.canGiveBack(order.copy(status = "FULFILLED"), 300.0, usedOnBill = false))
        assertTrue(AdvanceMath.canGiveBack(order.copy(status = "FULFILLED"), 50.0, usedOnBill = true))
        assertFalse(AdvanceMath.canDelete(order, usedOnBill = true))
        assertFalse(AdvanceMath.canDelete(order.copy(givenBackAt = 1L), usedOnBill = false))
        assertTrue(AdvanceMath.canDelete(order, usedOnBill = false))
    }
}
