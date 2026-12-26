package com.billtill.app.data

import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.outlets.ShopFigures
import com.billtill.app.data.outlets.ShopReturn
import com.billtill.app.data.outlets.ShopSale
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks sales, VAT and charges are kept apart (SaleSplit.kt). */
class SaleSplitTest {

    private val paisa = 0.0101

    private val item = SaleItem(
        id = 1, saleId = 1, productId = 1, productName = "Rod", quantity = 2.0,
        unitPrice = 50.0, unitCost = 40.0, taxPercent = 15.0
    )

    private fun sale(roundOff: Double = 0.0) = Sale(
        invoiceNo = "INV-1", createdAt = 0L, subTotal = 100.0, taxAmount = 15.0,
        total = 135.0 + roundOff, amountPaid = 135.0 + roundOff, roundOffAdjustment = roundOff,
        extraChargesJson = ChargeCodec.encode(listOf(ResolvedCharge("Delivery", 20.0)))
    )

    private fun refund(id: Long, amount: Double, chargesToDate: Double) = Refund(
        id = id, saleId = 1, amount = amount, createdAt = 0L, chargesBackToDate = chargesToDate, costBack = 40.0 * id
    )

    private fun returned(quantity: Double) = listOf(
        RefundItem(refundId = 1, saleItemId = 1, productId = 1, productName = "Rod", quantity = quantity, amount = 0.0)
    )

    @Test fun vatAndChargesAreNotSalesOrProfit() {
        val f = ShopFigures.of(listOf(ShopSale(sale(), listOf(item), 0.0)), emptyList(), emptyList(), emptyList(), 0.0, 0)
        assertEquals(100.0, f.totalSales, 0.0)
        assertEquals(15.0, f.vat, 0.0)
        assertEquals(20.0, f.charges, 0.0)
        assertEquals(20.0, f.grossProfit, 0.0)
    }

    @Test fun returningEverythingLeavesNothingInAnyPart() {
        for (roundOff in listOf(0.0, -3.0, 2.0)) {
            val bill = sale(roundOff)
            val back = refund(1, bill.total, bill.total - ReturnMath.goodsPaid(
                listOf(BillLine(1, 2.0, 50.0, 0.0, 15.0)), 0.0, 20.0, bill.total
            ))
            val parts = returnParts(bill, listOf(item), listOf(back), back, returned(2.0))
            assertEquals(15.0, parts.vat, paisa)
            assertEquals(20.0, parts.charges, paisa)
            assertEquals(bill.goodsAmount(), back.amount - parts.vat - parts.charges, paisa)
        }
    }

    @Test fun twoHalfReturnsGiveTheVatBackOnce() {
        val first = refund(1, 57.5, 0.0)
        val second = refund(2, 57.5, 0.0)
        val all = listOf(first, second)
        val parts = all.map { returnParts(sale(), listOf(item), all, it, returned(1.0)) }
        assertEquals(listOf(7.5, 7.5), parts.map { it.vat })
        assertEquals(listOf(0.0, 0.0), parts.map { it.charges })
        val f = ShopFigures.of(
            listOf(ShopSale(sale(), listOf(item), 0.0)),
            all.zip(parts).map { (r, p) -> ShopReturn(r.copy(costBack = 40.0), returned(1.0), p.vat, p.charges) },
            emptyList(), emptyList(), 0.0, 0
        )
        assertEquals(0.0, f.netSales, paisa)
        assertEquals(0.0, f.vat, paisa)
        assertEquals(20.0, f.charges, paisa)
        assertEquals(0.0, f.grossProfit, paisa)
    }

    @Test fun anOutsideItemCostsWhatIsOwedForIt() {
        assertEquals(45.0, soldUnitCost("Karim Store", 90.0, 2.0, 35.0), 0.0)
        assertEquals(35.0, soldUnitCost("Karim Store", null, 2.0, 35.0), 0.0)
        assertEquals(35.0, soldUnitCost(null, 90.0, 2.0, 35.0), 0.0)
    }

    @Test fun aChargeOnALaterPaymentIsShownApartLikeABillsCharges() {
        val payment = DuePayment(saleId = 1, amount = 50.0, dueBefore = 50.0, createdAt = 0, charge = 2.0)
        val f = ShopFigures.of(emptyList(), emptyList(), listOf(payment), emptyList(), 0.0, 0)
        assertEquals(2.0, f.charges, 0.0)
        assertEquals(52.0, f.dueCollected, 0.0)
        assertEquals(0.0, f.totalSales, 0.0)
        assertEquals(0.0, f.netProfit, 0.0)
    }
}
