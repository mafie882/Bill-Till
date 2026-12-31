package com.billtill.app.data

import com.billtill.app.data.repository.PosRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks what a new bill comes to (SaleTotal.kt). Plain JVM tests: no database, no Android. */
class SaleTotalTest {

    private fun line(qty: Double, price: Double, tax: Double = 0.0) = PosRepository.CartLine(
        product = null,
        name = "Item",
        quantity = qty,
        unitPrice = price,
        unitCost = 0.0,
        taxPercent = tax,
        lineDiscount = 0.0
    )

    private fun total(
        lines: List<PosRepository.CartLine>,
        discount: Double = 0.0,
        charges: List<ResolvedCharge> = emptyList(),
        roundOff: Double = 0.0
    ) = SaleTotal.of(lines, discount, charges, roundOff)

    @Test fun quantityTimesPrice() {
        assertEquals(100.0, total(listOf(line(2.0, 50.0))), 1e-9)
    }

    @Test fun linesAddUp() {
        assertEquals(175.0, total(listOf(line(2.0, 50.0), line(1.0, 75.0))), 1e-9)
    }

    @Test fun decimalQuantitiesWork() {
        assertEquals(75.0, total(listOf(line(1.5, 50.0))), 1e-9)
    }

    @Test fun orderDiscountComesOff() {
        assertEquals(90.0, total(listOf(line(2.0, 50.0)), discount = 10.0), 1e-9)
    }

    @Test fun taxIsAddedPerLine() {
        // 100 at 10% and 200 at 5%: 10 + 10 of tax.
        val lines = listOf(line(1.0, 100.0, tax = 10.0), line(1.0, 200.0, tax = 5.0))
        assertEquals(320.0, total(lines), 1e-9)
    }

    @Test fun extraChargesAreAdded() {
        val charges = listOf(ResolvedCharge("Delivery", 20.0), ResolvedCharge("Labour", 5.0))
        assertEquals(125.0, total(listOf(line(1.0, 100.0)), charges = charges), 1e-9)
    }

    @Test fun roundOffCanRaiseOrLowerTheTotal() {
        assertEquals(325.0, total(listOf(line(1.0, 328.0)), roundOff = -3.0), 1e-9)
        assertEquals(330.0, total(listOf(line(1.0, 328.0)), roundOff = 2.0), 1e-9)
    }

    @Test fun everythingTogether() {
        // 200 + 10% tax (20) - 30 discount + 15 charge - 5 round-off = 200.
        val charges = listOf(ResolvedCharge("Delivery", 15.0))
        val lines = listOf(line(2.0, 100.0, tax = 10.0))
        assertEquals(200.0, total(lines, discount = 30.0, charges = charges, roundOff = -5.0), 1e-9)
    }

    @Test fun neverBelowZero() {
        assertEquals(0.0, total(listOf(line(1.0, 50.0)), discount = 80.0), 1e-9)
    }

    @Test fun discountStopsAtTheGoods() {
        assertEquals(50.0, SaleTotal.discount(1000.0, 50.0), 1e-9)
        assertEquals(10.0, SaleTotal.discount(10.0, 50.0), 1e-9)
        assertEquals(0.0, SaleTotal.discount(10.0, 0.0), 1e-9)
        // Tax and charges are still owed when the discount covers the goods.
        val charges = listOf(ResolvedCharge("Delivery", 20.0))
        assertEquals(25.0, total(listOf(line(1.0, 50.0, tax = 10.0)), discount = 1000.0, charges = charges), 1e-9)
    }

    @Test fun lineDiscountsComeOffBeforeTaxAndTheOrderDiscount() {
        // 200 less a 20 offer, 10% tax on the 180 that is left, then 30 off the bill.
        val offered = line(2.0, 100.0, tax = 10.0).copy(lineDiscount = 20.0)
        assertEquals(168.0, total(listOf(offered), discount = 30.0), 1e-9)
        // The order discount can't take more than the offers left.
        assertEquals(18.0, total(listOf(offered), discount = 500.0), 1e-9)
    }

    @Test fun emptyCartIsZeroPlusCharges() {
        assertEquals(0.0, total(emptyList()), 1e-9)
        assertEquals(12.0, total(emptyList(), charges = listOf(ResolvedCharge("Fee", 12.0))), 1e-9)
    }
}
