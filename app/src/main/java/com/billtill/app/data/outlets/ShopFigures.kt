package com.billtill.app.data.outlets

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Expense
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.repository.PosRepository

/**
 * A bill with its items, as a shop's figures need it. [paidLater] is the part
 * of the bill's amount paid that wasn't money at the till when it was made:
 * later due payments, and returned goods used in an exchange.
 */
class ShopSale(val sale: Sale, val items: List<SaleItem>, val paidLater: Double)

/** A return with the items that came back. */
class ShopReturn(val refund: Refund, val items: List<RefundItem>)

/**
 * One shop's numbers for a period. Reports and the Outlets screen both take
 * their sales and profit from here, so the two always agree:
 *  - sales = the bills' totals; net sales = sales - returns made in the period
 *  - cost = quantity x cost price of every line, less the cost of what the
 *    period's returns put back into stock
 *  - gross profit = net sales - cost; net profit = gross profit - expenses
 *  - money taken at the till, by method, is cash net of change and without
 *    what was paid later; due payments are their own line, counted when received
 */
class ShopFigures(
    val saleCount: Int,
    /** The bills' totals, before returns. */
    val totalSales: Double,
    val discounts: Double,
    val cost: Double,
    val expenses: Double,
    /** Everything given for returns made in the period. */
    val refunds: Double,
    /** The part of [refunds] taken off sales: all of it, except returns in day files from before v11. */
    val returns: Double,
    val dueCollected: Double,
    /** Money taken at the till for the period's bills, by method (and bank). */
    val payments: Map<String, Double>,
    /** Sales value per product name. */
    val products: Map<String, Double>,
    /** What customers owe this shop right now, over all bills (not just the period's). */
    val owedNow: Double,
    val owedCount: Int
) {
    val netSales: Double get() = totalSales - returns
    val grossProfit: Double get() = netSales - cost
    val netProfit: Double get() = grossProfit - expenses

    fun paymentList(): List<Pair<String, Double>> = payments.toList().sortedByDescending { it.second }

    fun topProducts(n: Int = 5): List<Pair<String, Double>> =
        products.toList().filter { it.second > TINY }.sortedByDescending { it.second }.take(n)

    companion object {
        private const val TINY = 0.0049

        fun paymentLabel(sale: Sale): String {
            val method = sale.paymentMethod.orEmpty().ifBlank { "Other" }
            val bank = sale.bankName
            return if (method == "Bank transfer" && !bank.isNullOrBlank()) "Bank transfer ($bank)" else method
        }

        private fun productKey(name: String) = name.orEmpty().ifBlank { str(R.string.no_name_item) }

        fun of(
            sales: List<ShopSale>,
            returns: List<ShopReturn>,
            duePayments: List<DuePayment>,
            expenses: List<Expense>,
            owedNow: Double,
            owedCount: Int
        ): ShopFigures {
            val items = sales.flatMap { it.items }
            val totalSales = sales.sumOf { it.sale.total }
            // A return without its cost comes from an older outlet's file: deducting
            // its money but not its goods would make the profit wrong the other way.
            val deducted = returns.filter { it.refund.costBack != null }
            val products = HashMap<String, Double>()
            for (item in items) {
                val key = productKey(item.productName)
                products[key] = (products[key] ?: 0.0) + item.quantity * item.unitPrice - item.lineDiscount
            }
            for (item in deducted.flatMap { it.items }) {
                val key = productKey(item.productName)
                products[key] = (products[key] ?: 0.0) - item.amount
            }
            val payments = HashMap<String, Double>()
            for (s in sales) {
                val atTill = (s.sale.amountPaid - s.sale.changeDue - s.paidLater).coerceAtLeast(0.0)
                val label = paymentLabel(s.sale)
                payments[label] = (payments[label] ?: 0.0) + atTill
            }
            return ShopFigures(
                saleCount = sales.size,
                totalSales = totalSales,
                discounts = sales.sumOf { it.sale.discountAmount },
                cost = items.sumOf { it.quantity * it.unitCost } - deducted.sumOf { it.refund.costBack ?: 0.0 },
                expenses = expenses.sumOf { it.amount },
                refunds = returns.sumOf { it.refund.amount },
                returns = deducted.sumOf { it.refund.amount },
                dueCollected = duePayments.sumOf { it.amount },
                payments = payments.filterValues { it > TINY },
                products = products,
                owedNow = owedNow,
                owedCount = owedCount
            )
        }

        /** Figures from day files (one shop's days in a period). Nothing in a file can crash this: missing parts count as empty. */
        fun fromDayFiles(files: List<OutletDayFile>, owedNow: Double, owedCount: Int): ShopFigures =
            of(
                sales = files.flatMap { f ->
                    f.sales.orEmpty().mapNotNull { os ->
                        os.sale?.let { ShopSale(it, os.items.orEmpty(), os.paidLater ?: 0.0) }
                    }
                },
                returns = files.flatMap { f ->
                    f.refunds.orEmpty().mapNotNull { r -> r.refund?.let { ShopReturn(it, r.items.orEmpty()) } }
                },
                duePayments = files.flatMap { f -> f.duePayments.orEmpty().mapNotNull { it.payment } },
                expenses = files.flatMap { it.expenses.orEmpty() },
                owedNow = owedNow,
                owedCount = owedCount
            )

        /** All of [list] added together: the "all shops" figures. */
        fun sum(list: List<ShopFigures>): ShopFigures = ShopFigures(
            saleCount = list.sumOf { it.saleCount },
            totalSales = list.sumOf { it.totalSales },
            discounts = list.sumOf { it.discounts },
            cost = list.sumOf { it.cost },
            expenses = list.sumOf { it.expenses },
            refunds = list.sumOf { it.refunds },
            returns = list.sumOf { it.returns },
            dueCollected = list.sumOf { it.dueCollected },
            payments = merge(list.map { it.payments }),
            products = merge(list.map { it.products }),
            owedNow = list.sumOf { it.owedNow },
            owedCount = list.sumOf { it.owedCount }
        )

        private fun merge(maps: List<Map<String, Double>>): Map<String, Double> {
            val out = HashMap<String, Double>()
            for (map in maps) for ((key, value) in map) out[key] = (out[key] ?: 0.0) + value
            return out
        }

        /** This phone's own shop for [from]..[to], from its database. */
        suspend fun forThisShop(repository: PosRepository, from: Long, to: Long): ShopFigures {
            val sales = repository.salesBetween(from, to)
            val allDue = repository.countedDuePayments()
            val paidLaterBySale = allDue.groupBy { it.saleId }.mapValues { (_, list) -> list.sumOf { it.amount } }
            val shopSales = sales.map {
                ShopSale(it, repository.getSaleItems(it.id), (paidLaterBySale[it.id] ?: 0.0) + (it.exchangeCredit ?: 0.0))
            }
            val owing = repository.allSales().filter { !it.isVoided && it.dueAmount > 0.009 }
            return of(
                sales = shopSales,
                returns = repository.refundsBetween(from, to).map { ShopReturn(it, repository.refundItems(it.id)) },
                duePayments = allDue.filter { it.createdAt in from..to },
                expenses = repository.expensesBetween(from, to),
                owedNow = owing.sumOf { it.dueAmount },
                owedCount = owing.size
            )
        }
    }
}
