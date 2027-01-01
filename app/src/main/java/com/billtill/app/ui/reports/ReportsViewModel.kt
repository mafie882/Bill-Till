package com.billtill.app.ui.reports

import com.billtill.app.util.chargeLabel
import com.billtill.app.data.ResolvedCharge
import com.billtill.app.data.money
import com.billtill.app.data.received
import com.billtill.app.data.nonTillCredit
import androidx.annotation.StringRes
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.discountGiven
import com.billtill.app.data.rateDiscount
import com.billtill.app.data.goodsAmount
import com.billtill.app.data.moneyAtSale
import com.billtill.app.data.paymentParts
import com.billtill.app.data.roundOffShown
import com.billtill.app.data.outlets.ShopFigures
import com.billtill.app.data.outlets.ShopSale
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.ReportCell
import com.billtill.app.util.paymentLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReportRange(@StringRes private val labelRes: Int, val days: Int) {
    DAY(R.string.range_today, 1),
    WEEK(R.string.range_7, 7),
    MONTH(R.string.range_30, 30),
    QUARTER(R.string.range_90, 90),
    YEAR(R.string.range_365, 365);

    val label: String get() = str(labelRes)
}

data class DayPoint(val dayStart: Long, val sales: Double, val expenses: Double)

data class ReportSummary(
    /** What the goods sold for, before returns: no VAT, no extra charges. */
    val totalSales: Double = 0.0,
    /** What was given for returns made in the period. */
    val totalReturns: Double = 0.0,
    /** Cost of what was sold, less the cost of what returns put back into stock. */
    val totalCostOfGoods: Double = 0.0,
    val totalDiscounts: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val grossProfit: Double = 0.0,
    val netProfit: Double = 0.0,
    val saleCount: Int = 0,
    /** VAT and extra charges, less what returns gave back. No part of sales or profit. */
    val totalVat: Double = 0.0,
    val totalCharges: Double = 0.0,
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
    /** Round-offs on the period's bills, without the big reductions counted as discounts. */
    val totalRoundOff: Double = 0.0,
    /** Total still owed by customers on sales made during this period (due/credit). */
    val outstandingDue: Double = 0.0,
    /** Advance payments received on new advance orders placed during this period. */
    val totalAdvanceReceived: Double = 0.0,
    /** Advance money handed back to customers in this period. */
    val totalAdvanceGivenBack: Double = 0.0,
    /** Advances, taken earlier, that paid part of this period's bills. */
    val totalAdvanceUsed: Double = 0.0,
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
        get() = customDays?.let { str(R.string.days_count, it) } ?: range.label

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

    /**
     * Builds a flat table (header row + one row per sale) for the current range,
     * for exporting. Amounts carry their number, so Excel gets real numbers.
     */
    suspend fun buildReportRows(): List<List<ReportCell>> {
        val days = activeDays()
        val from = DateFmt.daysAgo(days - 1)
        val to = System.currentTimeMillis()
        val sales = repository.salesBetween(from, to)
        val duePayments = repository.countedDuePayments().groupBy { it.saleId }
        val offersBySale = repository.saleItemsBetween(from, to).groupBy { it.saleId }
            .mapValues { (_, list) -> list.sumOf { it.lineDiscount } }
        val rateCutsBySale = repository.saleItemsBetween(from, to).groupBy { it.saleId }
            .mapValues { (_, list) -> list.sumOf { it.rateDiscount() } }

        val header = listOf(
            str(R.string.rep_invoice), str(R.string.rep_date), str(R.string.rep_customer), str(R.string.rep_staff), str(R.string.payment_method), str(R.string.rep_bank),
            str(R.string.subtotal), str(R.string.discount), str(R.string.tax), str(R.string.extra_charges), str(R.string.round_off),
            str(R.string.sales), str(R.string.total), str(R.string.rep_paid), str(R.string.rep_exchanged_goods), str(R.string.rep_advance_used), str(R.string.rep_due), str(R.string.rep_returned), str(R.string.rep_status)
        ).map { ReportCell(it) }
        val rows = mutableListOf(header)
        fun text(value: String) = ReportCell(value)
        fun amount(value: Double) = ReportCell(Money.format(value), value)
        sales.forEach { s ->
            val extraTotal = ChargeCodec.decode(s.extraChargesJson).sumOf { it.amount }
            rows.add(
                listOf(
                    text(s.invoiceNo),
                    text(DateFmt.full(s.createdAt)),
                    text(s.customerName ?: ""),
                    text(s.staffName ?: ""),
                    // A split bill says what each method took.
                    text(
                        if (s.splitMethod == null) StoredText.paymentMethod(s.paymentMethod)
                        else s.paymentParts(s.moneyAtSale(duePayments[s.id].orEmpty()) - s.changeDue)
                            .joinToString(" + ") { "${StoredText.paymentMethod(it.method)} ${Money.format(it.amount)}" }
                    ),
                    text(s.paymentParts(s.amountPaid).mapNotNull { it.bankName }.distinct().joinToString(" + ")),
                    // Before any lowered rate, so that the discount beside it isn't taken off twice.
                    amount(money(s.subTotal + (rateCutsBySale[s.id] ?: 0.0))),
                    amount(money(s.discountGiven() + (offersBySale[s.id] ?: 0.0) + (rateCutsBySale[s.id] ?: 0.0))),
                    amount(s.taxAmount),
                    amount(extraTotal),
                    amount(s.roundOffShown()),
                    amount(s.goodsAmount()),
                    amount(s.total),
                    amount(s.amountPaid - s.changeDue),
                    amount(s.exchangeCredit ?: 0.0),
                    amount(s.advanceCredit ?: 0.0),
                    amount(s.dueAmount),
                    amount(s.refundedAmount),
                    text(if (s.isPaid) str(R.string.rep_paid) else str(R.string.rep_due))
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

            // Worked out off the screen's thread, so the tab keeps responding meanwhile.
            summary = withContext(Dispatchers.Default) {
                val sales = repository.salesBetween(from, to)
                val expenses = repository.expensesBetween(from, to)

                val itemsBySale = repository.saleItemsBetween(from, to).groupBy { it.saleId }
                val refunds = repository.refundsBetween(from, to)
                val returns = ShopFigures.shopReturns(repository, refunds)
                val figures = ShopFigures.of(
                    sales = sales.map { ShopSale(it, itemsBySale[it.id].orEmpty(), paidLater = 0.0) },
                    returns = returns,
                    duePayments = emptyList(),
                    expenses = expenses,
                    owedNow = 0.0,
                    owedCount = 0
                )

                val points = (0 until days).map { i ->
                    val dayStart = DateFmt.daysAgo(days - 1 - i)
                    val dayEnd = dayStart + 24 * 60 * 60 * 1000
                    // A day with more returned than sold draws as an empty bar.
                    val daySales = (
                        sales.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.goodsAmount() } -
                            returns.filter { it.refund.createdAt in dayStart until dayEnd }
                                .sumOf { it.refund.amount - it.vatBack - it.chargesBack }
                        ).coerceAtLeast(0.0)
                    val dayExpenses = expenses.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.amount }
                    DayPoint(dayStart = dayStart, sales = daySales, expenses = dayExpenses)
                }

                // Payments received later against due bills are counted when they
                // came in (totalDueCollected), not under the sale's own method — so
                // take them out of what each sale shows as paid at the till.
                val allDuePayments = repository.countedDuePayments()
                val paidLaterBySale = allDuePayments.groupBy { it.saleId }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                val paymentBreakdown = sales
                    .flatMap { sale ->
                        val atTill = (sale.amountPaid - sale.changeDue - (paidLaterBySale[sale.id] ?: 0.0) -
                            sale.nonTillCredit()).coerceAtLeast(0.0)
                        sale.paymentParts(atTill)
                    }
                    .groupBy { ShopFigures.paymentLabel(it.method, it.bankName) }
                    .mapValues { (_, parts) -> parts.sumOf { it.amount } }
                    .filterValues { it > 0.0049 }
                    .toList()
                    .sortedByDescending { it.second }

                val collectedInPeriod = allDuePayments.filter { it.createdAt in from..to }

                // Refunds made before v8 didn't record how (or whether) the money went back.
                val refundBreakdown = refunds
                    .groupBy { refund ->
                        if (refund.cashBack == null) str(R.string.method_not_recorded)
                        else paymentLabel(refund.paymentMethod, refund.bankName)
                    }
                    .mapValues { (_, list) -> list.sumOf { it.cashBack ?: it.amount } }
                    .filterValues { it > 0.0049 }
                    .toList()
                    .sortedByDescending { it.second }

                // "Delivery" and "delivery " are the same charge.
                val advanceOrders = repository.rawDb().advanceOrderDao().getAll()
                val advancesInPeriod = advanceOrders.filter { it.createdAt in from..to }
                val moneyIn = repository.moneyInBetween(from, to)
                // Charges on money taken apart from a bill: due payments, advances and money in.
                fun paymentCharge(method: String?, bank: String?, charge: Double?) =
                    charge?.takeIf { it > 0.0 }?.let { ResolvedCharge(chargeLabel(method, bank), it) }
                val laterCharges =
                    collectedInPeriod.mapNotNull { paymentCharge(it.paymentMethod, it.bankName, it.charge) } +
                        advancesInPeriod.mapNotNull { paymentCharge(it.paymentMethod, it.bankName, it.charge) } +
                        moneyIn.mapNotNull { paymentCharge(it.paymentMethod, it.bankName, it.charge) }

                val extraCharges = (sales.flatMap { ChargeCodec.decode(it.extraChargesJson) } + laterCharges)
                    .groupBy { it.label.trim().lowercase() }
                    .map { (_, list) -> list.first().label.trim() to list.sumOf { it.amount } }
                    .filter { it.second > 0.0049 }
                    .sortedByDescending { it.second }
                    .toMutableList()
                // Returns don't record which charge they gave back, so it gets a row of its own.
                val chargesReturned = money(returns.filter { it.refund.costBack != null }.sumOf { it.chargesBack })
                if (chargesReturned > 0.0049) extraCharges.add(str(R.string.charges_given_back) to -chargesReturned)

                val outstandingDue = sales.sumOf { it.dueAmount }
                val totalAdvanceReceived = advancesInPeriod.sumOf { it.received() }
                val totalAdvanceGivenBack = advanceOrders.filter { (it.givenBackAt ?: -1L) in from..to }
                    .sumOf { it.givenBackAmount ?: 0.0 }

                val moneyInBreakdown = moneyIn
                    .groupBy { paymentLabel(it.paymentMethod, it.bankName) }
                    .mapValues { (_, list) -> list.sumOf { it.received() } }
                    .toList()
                    .sortedByDescending { it.second }

                ReportSummary(
                    totalSales = figures.totalSales,
                    totalReturns = figures.returns,
                    totalCostOfGoods = figures.cost,
                    totalDiscounts = figures.discounts,
                    totalExpenses = figures.expenses,
                    grossProfit = figures.grossProfit,
                    netProfit = figures.netProfit,
                    saleCount = sales.size,
                    totalVat = figures.vat,
                    totalCharges = money(figures.charges + laterCharges.sumOf { it.amount }),
                    points = points,
                    topProducts = figures.topProducts(),
                    paymentBreakdown = paymentBreakdown,
                    dueCollectedCount = collectedInPeriod.size,
                    totalDueCollected = collectedInPeriod.sumOf { it.received() },
                    refundBreakdown = refundBreakdown,
                    extraCharges = extraCharges,
                    totalRoundOff = figures.roundOff,
                    outstandingDue = outstandingDue,
                    totalAdvanceReceived = totalAdvanceReceived,
                    totalAdvanceGivenBack = totalAdvanceGivenBack,
                    totalAdvanceUsed = sales.sumOf { it.advanceCredit ?: 0.0 },
                    moneyInCount = moneyIn.size,
                    moneyInBreakdown = moneyInBreakdown
                )
            }
        }
    }
}
