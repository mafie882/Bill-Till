package com.billtill.app.data.outlets

import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Expense
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the figures in ShopFigures.kt, which Reports and the Outlets screen
 * both use. Plain JVM tests: no database, no Android. Product names are never
 * blank here, because a blank one is looked up in the app's strings.
 */
class ShopFiguresTest {

    private val delta = 0.0001

    private fun sale(
        total: Double,
        paid: Double = total,
        change: Double = 0.0,
        method: String = "Cash",
        bank: String? = null,
        discount: Double = 0.0
    ) = Sale(
        invoiceNo = "INV-1",
        createdAt = 0L,
        subTotal = total + discount,
        discountAmount = discount,
        total = total,
        amountPaid = paid,
        changeDue = change,
        paymentMethod = method,
        bankName = bank
    )

    private fun item(name: String, qty: Double, price: Double, cost: Double, lineDiscount: Double = 0.0) = SaleItem(
        saleId = 1,
        productId = 1,
        productName = name,
        quantity = qty,
        unitPrice = price,
        unitCost = cost,
        lineDiscount = lineDiscount
    )

    private fun shopSale(sale: Sale, items: List<SaleItem> = emptyList(), paidLater: Double = 0.0) =
        ShopSale(sale, items, paidLater)

    private fun refund(amount: Double, costBack: Double?, vararg items: RefundItem) =
        ShopReturn(Refund(saleId = 1, amount = amount, createdAt = 0L, costBack = costBack), items.toList())

    private fun refundItem(name: String, qty: Double, amount: Double) = RefundItem(
        refundId = 1, saleItemId = 1, productId = 1, productName = name, quantity = qty, amount = amount
    )

    private fun expense(amount: Double) = Expense(categoryName = "Rent", amount = amount, createdAt = 0L)

    private fun figures(
        sales: List<ShopSale> = emptyList(),
        returns: List<ShopReturn> = emptyList(),
        duePayments: List<DuePayment> = emptyList(),
        expenses: List<Expense> = emptyList(),
        owedNow: Double = 0.0,
        owedCount: Int = 0
    ) = ShopFigures.of(sales, returns, duePayments, expenses, owedNow, owedCount)

    @Test fun aLoweredRateCountsAsADiscountAndLeavesSalesAlone() {
        val line = item("Rod", 3.0, 90.0, 60.0).copy(listPrice = 100.0)
        val f = figures(sales = listOf(shopSale(sale(total = 270.0), listOf(line))))
        assertEquals(30.0, f.discounts, delta)
        assertEquals(270.0, f.totalSales, delta)
    }

    // ------------------------------------------------------------ sales, cost, profit

    @Test fun oneSaleGivesSalesCostAndProfit() {
        val f = figures(
            sales = listOf(shopSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)))),
            expenses = listOf(expense(10.0))
        )
        assertEquals(1, f.saleCount)
        assertEquals(100.0, f.totalSales, delta)
        assertEquals(60.0, f.cost, delta)
        assertEquals(100.0, f.netSales, delta)
        assertEquals(40.0, f.grossProfit, delta)
        assertEquals(10.0, f.expenses, delta)
        assertEquals(30.0, f.netProfit, delta)
    }

    @Test fun noSalesIsAllZero() {
        val f = figures()
        assertEquals(0, f.saleCount)
        assertEquals(0.0, f.totalSales, delta)
        assertEquals(0.0, f.netProfit, delta)
        assertTrue(f.payments.isEmpty())
        assertTrue(f.topProducts().isEmpty())
    }

    @Test fun discountsAreAddedUp() {
        val f = figures(sales = listOf(shopSale(sale(90.0, discount = 10.0)), shopSale(sale(45.0, discount = 5.0))))
        assertEquals(15.0, f.discounts, delta)
        assertEquals(135.0, f.totalSales, delta)
    }

    @Test fun productSalesTakeTheLineDiscountOff() {
        val f = figures(sales = listOf(shopSale(sale(90.0), listOf(item("Rice", 2.0, 50.0, 30.0, lineDiscount = 10.0)))))
        assertEquals(90.0, f.products["Rice"] ?: 0.0, delta)
    }

    // ------------------------------------------------------------ money at the till

    @Test fun changeGivenBackIsNotMoneyTaken() {
        val f = figures(sales = listOf(shopSale(sale(100.0, paid = 150.0, change = 50.0))))
        assertEquals(100.0, f.payments["Cash"] ?: 0.0, delta)
    }

    @Test fun moneyPaidLaterIsNotTakenAtTheTill() {
        val f = figures(sales = listOf(shopSale(sale(100.0, paid = 100.0), paidLater = 30.0)))
        assertEquals(70.0, f.payments["Cash"] ?: 0.0, delta)
    }

    @Test fun aBillPaidEntirelyLaterLeavesNoLine() {
        val f = figures(sales = listOf(shopSale(sale(100.0, paid = 30.0), paidLater = 30.0)))
        assertTrue(f.payments.isEmpty())
    }

    @Test fun paymentsAreGroupedByMethodAndBank() {
        val f = figures(
            sales = listOf(
                shopSale(sale(100.0)),
                shopSale(sale(50.0)),
                shopSale(sale(40.0, method = "Bank transfer", bank = "Dutch-Bangla Bank")),
                shopSale(sale(25.0, method = "bKash"))
            )
        )
        assertEquals(150.0, f.payments["Cash"] ?: 0.0, delta)
        assertEquals(40.0, f.payments["Bank transfer (Dutch-Bangla Bank)"] ?: 0.0, delta)
        assertEquals(25.0, f.payments["bKash"] ?: 0.0, delta)
        assertEquals(listOf("Cash", "Bank transfer (Dutch-Bangla Bank)", "bKash"), f.paymentList().map { it.first })
    }

    @Test fun paymentLabelNamesTheBankOnlyForBankTransfers() {
        assertEquals("Bank transfer (City Bank)", ShopFigures.paymentLabel("Bank transfer", "City Bank"))
        assertEquals("Bank transfer", ShopFigures.paymentLabel("Bank transfer", "  "))
        assertEquals("Cash", ShopFigures.paymentLabel("Cash", "City Bank"))
        assertEquals("Other", ShopFigures.paymentLabel("", null))
    }

    @Test fun dueMoneyCollectedAndStillOwedArePassedOn() {
        val due = listOf(
            DuePayment(saleId = 1, amount = 30.0, dueBefore = 50.0, createdAt = 0L),
            DuePayment(saleId = 2, amount = 20.0, dueBefore = 20.0, createdAt = 0L)
        )
        val f = figures(duePayments = due, owedNow = 80.0, owedCount = 2)
        assertEquals(50.0, f.dueCollected, delta)
        assertEquals(80.0, f.owedNow, delta)
        assertEquals(2, f.owedCount)
    }

    // ------------------------------------------------------------ returns

    @Test fun returnsComeOffSalesAndTheirCostComesOffTheCost() {
        val f = figures(
            sales = listOf(shopSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)))),
            returns = listOf(refund(40.0, 24.0, refundItem("Rice", 1.0, 40.0)))
        )
        assertEquals(40.0, f.refunds, delta)
        assertEquals(40.0, f.returns, delta)
        assertEquals(60.0, f.netSales, delta)
        assertEquals(36.0, f.cost, delta)
        assertEquals(24.0, f.grossProfit, delta)
        assertEquals(60.0, f.products["Rice"] ?: 0.0, delta)
    }

    @Test fun aReturnFromAnOldOutletWithoutACostIsNotDeducted() {
        // Deducting its money but not its goods would make the profit wrong the other way.
        val f = figures(
            sales = listOf(shopSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)))),
            returns = listOf(refund(40.0, null, refundItem("Rice", 1.0, 40.0)))
        )
        assertEquals(40.0, f.refunds, delta)
        assertEquals(0.0, f.returns, delta)
        assertEquals(100.0, f.netSales, delta)
        assertEquals(60.0, f.cost, delta)
        assertEquals(100.0, f.products["Rice"] ?: 0.0, delta)
    }

    @Test fun aFullyReturnedProductDropsOutOfTheTopList() {
        val f = figures(
            sales = listOf(
                shopSale(sale(140.0), listOf(item("Rice", 1.0, 100.0, 60.0), item("Tea", 1.0, 40.0, 20.0)))
            ),
            returns = listOf(refund(100.0, 60.0, refundItem("Rice", 1.0, 100.0)))
        )
        assertEquals(listOf("Tea" to 40.0), f.topProducts())
    }

    // ------------------------------------------------------------ top products

    @Test fun topProductsAreBiggestFirstAndLimited() {
        val items = listOf(
            item("Tea", 1.0, 40.0, 20.0),
            item("Rice", 1.0, 100.0, 60.0),
            item("Salt", 1.0, 10.0, 5.0),
            item("Oil", 1.0, 70.0, 50.0)
        )
        val f = figures(sales = listOf(shopSale(sale(220.0), items)))
        assertEquals(listOf("Rice", "Oil", "Tea", "Salt"), f.topProducts().map { it.first })
        assertEquals(listOf("Rice", "Oil"), f.topProducts(2).map { it.first })
    }

    @Test fun theSameProductOnTwoBillsIsOneEntry() {
        val f = figures(
            sales = listOf(
                shopSale(sale(50.0), listOf(item("Rice", 1.0, 50.0, 30.0))),
                shopSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)))
            )
        )
        assertEquals(150.0, f.products["Rice"] ?: 0.0, delta)
        assertEquals(1, f.products.size)
    }

    // ------------------------------------------------------------ all shops

    @Test fun sumAddsEveryFigureAndMergesTheMaps() {
        val a = figures(
            sales = listOf(shopSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)))),
            expenses = listOf(expense(10.0)),
            owedNow = 20.0,
            owedCount = 1
        )
        val b = figures(
            sales = listOf(shopSale(sale(60.0, method = "bKash"), listOf(item("Rice", 1.0, 60.0, 35.0)))),
            expenses = listOf(expense(5.0)),
            owedNow = 30.0,
            owedCount = 2
        )
        val all = ShopFigures.sum(listOf(a, b))
        assertEquals(2, all.saleCount)
        assertEquals(160.0, all.totalSales, delta)
        assertEquals(95.0, all.cost, delta)
        assertEquals(15.0, all.expenses, delta)
        assertEquals(50.0, all.owedNow, delta)
        assertEquals(3, all.owedCount)
        assertEquals(160.0, all.products["Rice"] ?: 0.0, delta)
        assertEquals(100.0, all.payments["Cash"] ?: 0.0, delta)
        assertEquals(60.0, all.payments["bKash"] ?: 0.0, delta)
        assertEquals(160.0 - 95.0 - 15.0, all.netProfit, delta)
    }

    @Test fun sumOfNothingIsAllZero() {
        val all = ShopFigures.sum(emptyList())
        assertEquals(0, all.saleCount)
        assertEquals(0.0, all.netProfit, delta)
    }

    // ------------------------------------------------------------ day files

    @Test fun aDayFileWithNothingInItCountsAsEmpty() {
        val f = ShopFigures.fromDayFiles(listOf(OutletDayFile()), owedNow = 0.0, owedCount = 0)
        assertEquals(0, f.saleCount)
        assertEquals(0.0, f.totalSales, delta)
        assertEquals(0.0, f.refunds, delta)
        assertEquals(0.0, f.dueCollected, delta)
    }

    @Test fun missingPartsOfAnOlderFileAreSkippedNotCrashedOn() {
        val file = OutletDayFile(
            sales = listOf(
                OutletSale(sale = null),
                OutletSale(sale = sale(100.0), items = null, paidLater = null)
            ),
            refunds = listOf(OutletRefund(refund = null)),
            duePayments = listOf(OutletDuePayment(payment = null))
        )
        val f = ShopFigures.fromDayFiles(listOf(file), owedNow = 0.0, owedCount = 0)
        assertEquals(1, f.saleCount)
        assertEquals(100.0, f.totalSales, delta)
        assertEquals(0.0, f.cost, delta)
        assertEquals(100.0, f.payments["Cash"] ?: 0.0, delta)
        assertEquals(0.0, f.refunds, delta)
    }

    @Test fun severalDaysOfOneShopAreAddedTogether() {
        val monday = OutletDayFile(
            sales = listOf(OutletSale(sale(100.0), listOf(item("Rice", 2.0, 50.0, 30.0)), paidLater = 0.0))
        )
        val tuesday = OutletDayFile(
            sales = listOf(OutletSale(sale(60.0), listOf(item("Rice", 1.0, 60.0, 35.0)), paidLater = 10.0)),
            expenses = listOf(expense(5.0))
        )
        val f = ShopFigures.fromDayFiles(listOf(monday, tuesday), owedNow = 15.0, owedCount = 1)
        assertEquals(2, f.saleCount)
        assertEquals(160.0, f.totalSales, delta)
        assertEquals(95.0, f.cost, delta)
        assertEquals(5.0, f.expenses, delta)
        assertEquals(150.0, f.payments["Cash"] ?: 0.0, delta)
        assertEquals(15.0, f.owedNow, delta)
    }

    @Test
    fun `a round-off taking off more than ten is counted as a discount`() {
        fun rounded(total: Double, roundOff: Double, discount: Double = 0.0) =
            shopSale(sale(total = total, discount = discount).copy(roundOffAdjustment = roundOff))

        // Ten exactly is still a round-off; anything above is a discount, all of it.
        val ten = figures(sales = listOf(rounded(318.0, -10.0)))
        assertEquals(0.0, ten.discounts, delta)
        assertEquals(-10.0, ten.roundOff, delta)

        val over = figures(sales = listOf(rounded(317.99, -10.01)))
        assertEquals(10.01, over.discounts, delta)
        assertEquals(0.0, over.roundOff, delta)

        // Adding to a bill is never a discount, however much.
        val added = figures(sales = listOf(rounded(353.0, 25.0)))
        assertEquals(0.0, added.discounts, delta)
        assertEquals(25.0, added.roundOff, delta)

        // It joins the order discount, and sales stay what the bills came to.
        val mixed = figures(sales = listOf(rounded(290.0, -28.0, discount = 10.0), rounded(380.0, 2.0)))
        assertEquals(38.0, mixed.discounts, delta)
        assertEquals(2.0, mixed.roundOff, delta)
        assertEquals(670.0, mixed.totalSales, delta)

        val both = ShopFigures.sum(listOf(mixed, ten))
        assertEquals(38.0, both.discounts, delta)
        assertEquals(-8.0, both.roundOff, delta)
    }

    @Test
    fun `a split bill counts under each of its methods`() {
        val split = sale(total = 1000.0, paid = 1100.0, change = 100.0)
            .copy(splitMethod = "Bank transfer", splitBankName = "City Bank", splitAmount = 400.0)
        val all = figures(sales = listOf(shopSale(split)))
        assertEquals(600.0, all.payments.getValue("Cash"), delta)
        assertEquals(400.0, all.payments.getValue("Bank transfer (City Bank)"), delta)
    }

    @Test
    fun `reading day files one at a time gives the same figures`() {
        fun day(total: Double, spent: Double) = OutletDayFile(
            sales = listOf(OutletSale(sale(total), listOf(item("Rice", 1.0, total, total / 2)), 0.0)),
            expenses = listOf(expense(spent))
        )
        val files = listOf(day(100.0, 5.0), day(250.0, 0.0), day(40.0, 7.0))
        val together = ShopFigures.fromDayFiles(files, 90.0, 2)
        val apart = ShopFigures.fromDayFilesOneByOne(files.asSequence(), 90.0, 2)
        assertEquals(together.saleCount, apart.saleCount)
        assertEquals(together.totalSales, apart.totalSales, delta)
        assertEquals(together.netProfit, apart.netProfit, delta)
        assertEquals(together.payments, apart.payments)
        assertEquals(together.products, apart.products)
        assertEquals(together.owedNow, apart.owedNow, delta)
        assertEquals(together.owedCount, apart.owedCount)
    }
}
