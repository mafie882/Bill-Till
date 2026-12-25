package com.billtill.app.data.outlets

import com.billtill.app.data.BackupJson
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Expense
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * The file an outlet sends to the main shop at the end of a day: everything
 * that happened in that shop on that day, plus what is owed and in stock at
 * the moment the file is made.
 *
 * It is a plain JSON file the owner moves by hand (WhatsApp, Bluetooth, a
 * cable, a cloud folder) — the app never sends anything anywhere. Every field
 * is nullable on purpose, for the same reason as in BackupManager.BackupFile:
 * Gson ignores Kotlin defaults, so a field a file lacks arrives as null and is
 * handled, instead of crashing the import. Sale and item ids only link things
 * inside this one file; they mean nothing on the main shop's phone.
 */
data class OutletDayFile(
    val kind: String? = null,
    val formatVersion: Int? = null,
    val shopCode: String? = null,
    val shopName: String? = null,
    /** The day this file covers, as yyyy-MM-dd in the outlet's own time zone. */
    val day: String? = null,
    /** When the file was made. Of two files for the same shop and day, the later one wins. */
    val exportedAt: Long? = null,
    val currency: String? = null,
    /** Bills made on [day], voided ones excluded (like every report). */
    val sales: List<OutletSale>? = null,
    /** Refunds given on [day], whichever day the bill was from. */
    val refunds: List<OutletRefund>? = null,
    /** Payments received on [day] against due bills, whichever day the bill was from. */
    val duePayments: List<OutletDuePayment>? = null,
    val expenses: List<Expense>? = null,
    val newCustomers: List<OutletCustomerLine>? = null,
    /** Every bill still owed when the file was made (all days, not just [day]). */
    val dues: List<OutletDue>? = null,
    /** Stock of every stock-tracked product when the file was made. */
    val stock: List<OutletStockLine>? = null,
    /**
     * What happened to each product's stock on [day]: the net change of its
     * sales, returns, restocks and corrections. The main shop adds it to its
     * own count when stock is shared (see SharedStock). Null in files from
     * before stock sharing.
     */
    val movements: List<OutletMovement>? = null
)

data class OutletMovement(
    val uid: String? = null,
    val name: String? = null,
    val sku: String? = null,
    val barcode: String? = null,
    /** Net change that day: negative for sales. */
    val net: Double? = null
)

data class OutletSale(
    val sale: Sale? = null,
    val items: List<SaleItem>? = null,
    /**
     * The part of the amount paid that isn't money taken at the till: due
     * payments received against this bill so far, plus returned goods used in
     * an exchange.
     */
    val paidLater: Double? = null
)

data class OutletRefund(
    val invoiceNo: String? = null,
    val refund: Refund? = null,
    /** What came back. Null in files from versions that didn't send it. */
    val items: List<RefundItem>? = null,
    /** VAT and charges given back; absent from older apps' files. */
    val vatBack: Double? = null,
    val chargesBack: Double? = null
)

data class OutletDuePayment(
    val invoiceNo: String? = null,
    val customerName: String? = null,
    val payment: DuePayment? = null
)

data class OutletCustomerLine(val name: String? = null, val phone: String? = null)

data class OutletDue(
    val invoiceNo: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val createdAt: Long? = null,
    val total: Double? = null,
    val dueAmount: Double? = null
)

data class OutletStockLine(
    val uid: String? = null,
    val name: String? = null,
    val sku: String? = null,
    val barcode: String? = null,
    val qty: Double? = null,
    val unit: String? = null,
    val lowAt: Double? = null
)

/**
 * This file with what a damaged one could carry taken out: null entries in
 * lists (Gson allows them, the code doesn't) and stock changes that aren't finite.
 */
fun OutletDayFile.cleaned(): OutletDayFile = copy(
    sales = sales?.filterNotNull()?.map { it.copy(items = it.items?.filterNotNull()) },
    refunds = refunds?.filterNotNull()?.map { it.copy(items = it.items?.filterNotNull()) },
    duePayments = duePayments?.filterNotNull(),
    expenses = expenses?.filterNotNull(),
    newCustomers = newCustomers?.filterNotNull(),
    dues = dues?.filterNotNull(),
    stock = stock?.filterNotNull(),
    movements = movements?.filterNotNull()?.map { it.copy(net = it.net?.takeIf { n -> n.isFinite() }) }
)

/**
 * A day file's JSON, cleaned; null if it is empty. Read with [BackupJson] so a
 * file from an older outlet keeps the defaults of fields it doesn't have.
 */
fun parseOutletDayFile(json: String): OutletDayFile? =
    BackupJson.create().fromJson(json, OutletDayFile::class.java)?.cleaned()

/** Day strings (yyyy-MM-dd) and the milliseconds they cover, in this phone's time zone. */
object OutletDays {
    const val KIND = "billtill-outlet-day"
    const val FORMAT_VERSION = 1
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    private fun format() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }

    fun dayString(millis: Long): String = format().format(java.util.Date(millis))

    /** Midnight at the start of [day], or null if it isn't a real yyyy-MM-dd date. */
    fun startOf(day: String): Long? {
        if (day.length != 10) return null
        val position = ParsePosition(0)
        val date = format().parse(day, position) ?: return null
        return if (position.index == day.length) date.time else null
    }

    fun isValid(day: String): Boolean = startOf(day) != null

    /** The last millisecond of [day]. */
    fun endOf(day: String): Long? = startOf(day)?.let { it + DAY_MILLIS - 1 }
}
