package com.billtill.app.data

import com.billtill.app.data.entity.Offer
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The plain sums behind the fixes of 1 Jan. */
class AuditFixesTest {

    private val product = Product(id = 1, name = "Soap", sellPrice = 100.0, uid = "soap")
    private val line = HeldLineDto(
        productId = 1, name = "Soap", quantity = 10.0, unitPrice = 100.0,
        unitCost = 60.0, taxPercent = 0.0, lineDiscount = 100.0
    )
    private val tenPercent = Offer(
        name = "Ten", productUid = "soap", categoryId = null, isPercent = true,
        value = 10.0, startAt = 0, endAt = 1000, isActive = true
    )

    @Test
    fun savedLinesGetTodaysOffers() {
        val running = SavedOffers.price(listOf(line), 0.0, mapOf(1L to product), listOf(tenPercent), 500)
        assertEquals(100.0, running.lines.single().lineDiscount, 0.001)

        val ended = SavedOffers.price(listOf(line), 0.0, mapOf(1L to product), listOf(tenPercent), 2000)
        assertEquals(0.0, ended.lines.single().lineDiscount, 0.001)
    }

    @Test
    fun savedDiscountNeverTakesMoreThanOffersLeave() {
        val priced = SavedOffers.price(listOf(line), 950.0, mapOf(1L to product), listOf(tenPercent), 500)
        assertEquals(900.0, priced.orderDiscount, 0.001)
    }

    @Test
    fun returnedGoodsCountAtTheSoldPrice() {
        // Buy 2 get 1: three at 100 sold for 200, one comes back.
        val sold = SaleItem(
            id = 7, saleId = 1, productId = 1, productName = "Soap", quantity = 3.0,
            unitPrice = 100.0, unitCost = 60.0, taxPercent = 0.0, lineDiscount = 100.0
        )
        val back = RefundItem(
            refundId = 1, saleItemId = 7, productId = 1, productName = "Soap",
            quantity = 1.0, amount = 100.0
        )
        assertEquals(66.67, atSoldPrice(listOf(back), listOf(sold)).single().amount, 0.001)
    }

    @Test
    fun roundingNeverMakesABillFree() {
        assertNull(SaleTotal.roundedTo(4.0, 10))
        assertEquals(10.0, SaleTotal.roundedTo(6.0, 10)!!, 0.001)
        assertEquals(325.0, SaleTotal.roundedTo(327.0, 5)!!, 0.001)
    }
}
