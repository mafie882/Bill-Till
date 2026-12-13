package com.openpos.app.ui.reports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.repository.PosRepository
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.paymentLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class ReportRange(val label: String, val days: Int) {
    DAY("Today", 1),
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    QUARTER("90 days", 90),
    YEAR("365 days", 365)
}

data class DayPoint(val label: String, val sales: Double, val expenses: Double)

data class ReportSummary(
    val totalSales: Double = 0.0,
    val totalCostOfGoods: Double = 0.0,
    val totalDiscounts: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val grossProfit: Double = 0.0,
    val netProfit: Double = 0.0,
    val saleCount: Int = 0,
    val points: List<DayPoint> = emptyList(),
    val topProducts: List<Pair<String, Double>> = emptyList(),
    /**
     * Money taken at the till for sales made in the period, by method: "Cash",
     * "Card", "Bank transfer (X Bank)", … Cash is net of change given back.
     * Due payments received later are NOT in here — they're in
     * [totalDueCollected], counted in the period they came in — and neither are
     * goods taken in exchange.
     */
    val paymentBreakdown: List<Pair<String, Double>> = emptyList(),
    /** How many payments came in during the period against due bills, and their sum. */
    val dueCollectedCount: Int = 0,
    val totalDueCollected: Double = 0.0,
    /** Money handed back for returns during the period, by method. */
    val refundBreakdown: List<Pair<String, Double>> = emptyList(),
    /** Extra charges (labour, delivery, …) on the period's bills, by name. Already part of the amounts above. */
    val extraCharges: List<Pair<String, Double>> = emptyList(),
    /** Total still owed by customers on sales made during this period (due/credit). */
    val outstandingDue: Double = 0.0,
    /** Advance payments received on new advance orders placed during this period. */
    val totalAdvanceReceived: Double = 0.0,
    /**
     * Money received in the period without a bill or sale (Money → Money in),
     * by method. Not part of sales or profit.
     */
    val moneyInCount: Int = 0,
    val moneyInBreakdown: List<Pair<String, Double>> = emptyList()
)

class ReportsViewModel(private val repository: PosRepository) : ViewModel() {
    var range by mutableStateOf(ReportRange.WEEK)
        private set

    /** A custom day count (1-365) picked by the admin, used instead of [range] when non-null. */
    var customDays by mutableStateOf<Int?>(null)
        private set

    var summary by mutableStateOf(ReportSummary())
        private set

    val periodLabel: String
        get() = customDays?.let { "$it days" } ?: range.label

    private fun activeDays(): Int = customDays ?: range.days

    private var loadJob: Job? = null

    /**
     * Works the figures out again. The screen calls this each time it is shown
     * or the app comes back to the front: this view model outlives tab
     * switches, so loading only once would leave old figures up until the app
     * was closed.
     */
    fun refresh() = load()

    fun selectRange(newRange: ReportRange) {
        range = newRange
        customDays = null
        load()
    }

    fun selectCustomDays(days: Int) {
        customDays = days.coerceIn(1, 365)
        load()
    }

    /** Builds a flat table (header row + one row per sale) for the current range, for exporting. */
    suspend fun buildReportRows(): List<List<String>> {
        val days = activeDays()
        val from = DateFmt.daysAgo(days - 1)
        val to = System.currentTimeMillis()
        val sales = repository.salesBetween(from, to)

        val header = listOf(
            "Invoice", "Date", "Customer", "Staff", "Payment method", "Bank",
            "Subtotal", "Discount", "Tax", "Extra charges", "Round off",
            "Total", "Paid", "Of which exchanged goods", "Due", "Returned", "Status"
        )
        val rows = mutableListOf(header)
        sales.forEach { s ->
            val extraTotal = ChargeCodec.decode(s.extraChargesJson).sumOf { it.amount }
            rows.add(
                listOf(
                    s.invoiceNo,
                    DateFmt.full(s.createdAt),
                    s.customerName ?: "",
                    s.staffName ?: "",
                    s.paymentMethod,
                    s.bankName ?: "",
                    Money.format(s.subTotal),
                    Money.format(s.discountAmount),
                    Money.format(s.taxAmount),
                    Money.format(extraTotal),
                    Money.format(s.roundOffAdjustment),
                    Money.format(s.total),
                    Money.format(s.amountPaid),
                    Money.format(s.exchangeCredit ?: 0.0),
                    Money.format(s.dueAmount),
                    Money.format(s.refundedAmount),
                    if (s.isPaid) "Paid" else "Due"
                )
            )
        }
        return rows
    }

    private fun load() {
        loadJob?.cancel() // a slower, older load mustn't overwrite this one
        loadJob = viewModelScope.launch {
            val days = activeDays()
            val from = DateFmt.daysAgo(days - 1)
            val to = System.currentTimeMillis()

            val sales = repository.salesBetween(from, to)
            val expenses = repository.expensesBetween(from, to)

            val itemsBySale = mutableMapOf<Long, List<com.openpos.app.data.entity.SaleItem>>()
            for (sale in sales) {
                itemsBySale[sale.id] = repository.getSaleItems(sale.id)
            }
            val allItems = itemsBySale.values.flatten()

            val totalSales = sales.sumOf { it.total }
            val totalDiscounts = sales.sumOf { it.discountAmount }
            val totalCostOfGoods = allItems.sumOf { it.quantity * it.unitCost }
            val totalExpenses = expenses.sumOf { it.amount }
            val grossProfit = totalSales - totalCostOfGoods
            val netProfit = grossProfit - totalExpenses

            val points = (0 until days).map { i ->
                val dayStart = DateFmt.daysAgo(days - 1 - i)
                val dayEnd = dayStart + 24 * 60 * 60 * 1000
                val daySales = sales.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.total }
                val dayExpenses = expenses.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.amount }
                DayPoint(label = DateFmt.day(dayStart).substringBefore(" "), sales = daySales, expenses = dayExpenses)
            }

            val topProducts = allItems
                .groupBy { it.productName }
                .mapValues { (_, items) -> items.sumOf { it.quantity * it.unitPrice - it.lineDiscount } }
                .toList()
                .sortedByDescending { it.second }
                .take(5)

            // Payments received later against due bills are counted when they
            // came in (totalDueCollected), not under the sale's own method — so
            // take them out of what each sale shows as paid at the till.
            val allDuePayments = repository.allDuePayments()
            val paidLaterBySale = allDuePayments.groupBy { it.saleId }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
            val paymentBreakdown = sales
                .groupBy { sale ->
                    if (sale.paymentMethod == "Bank transfer" && !sale.bankName.isNullOrBlank()) {
                        "Bank transfer (${sale.bankName})"
                    } else {
                        sale.paymentMethod
                    }
                }
                .mapValues { (_, group) ->
                    group.sumOf { sale ->
                        (sale.amountPaid - sale.changeDue - (paidLaterBySale[sale.id] ?: 0.0) -
                            (sale.exchangeCredit ?: 0.0)).coerceAtLeast(0.0)
                    }
                }
                .filterValues { it > 0.0049 }
                .toList()
                .sortedByDescending { it.second }

            val collectedInPeriod = allDuePayments.filter { it.createdAt in from..to }

            // Refunds made before v8 didn't record how (or whether) the money went back.
            val refundBreakdown = repository.refundsBetween(from, to)
                .groupBy { refund ->
                    if (refund.cashBack == null) "Method not recorded"
                    else paymentLabel(refund.paymentMethod, refund.bankName)
                }
                .mapValues { (_, list) -> list.sumOf { it.cashBack ?: it.amount } }
                .filterValues { it > 0.0049 }
                .toList()
                .sortedByDescending { it.second }

            // "Delivery" and "delivery " are the same charge.
            val extraCharges = sales.flatMap { ChargeCodec.decode(it.extraChargesJson) }
                .groupBy { it.label.trim().lowercase() }
                .map { (_, list) -> list.first().label.trim() to list.sumOf { it.amount } }
                .filter { it.second > 0.0049 }
                .sortedByDescending { it.second }

            val outstandingDue = sales.sumOf { it.dueAmount }
            val advanceOrders = repository.rawDb().advanceOrderDao().getAll()
                .filter { it.createdAt in from until to + 1 }
            val totalAdvanceReceived = advanceOrders.sumOf { it.advanceAmount }

            val moneyIn = repository.moneyInBetween(from, to)
            val moneyInBreakdown = moneyIn
                .groupBy { paymentLabel(it.paymentMethod, it.bankName) }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
                .toList()
                .sortedByDescending { it.second }

            summary = ReportSummary(
                totalSales = totalSales,
                totalCostOfGoods = totalCostOfGoods,
                totalDiscounts = totalDiscounts,
                totalExpenses = totalExpenses,
                grossProfit = grossProfit,
                netProfit = netProfit,
                saleCount = sales.size,
                points = points,
                topProducts = topProducts,
                paymentBreakdown = paymentBreakdown,
                dueCollectedCount = collectedInPeriod.size,
                totalDueCollected = collectedInPeriod.sumOf { it.amount },
                refundBreakdown = refundBreakdown,
                extraCharges = extraCharges,
                outstandingDue = outstandingDue,
                totalAdvanceReceived = totalAdvanceReceived,
                moneyInCount = moneyIn.size,
                moneyInBreakdown = moneyInBreakdown
            )
        }
    }
}
