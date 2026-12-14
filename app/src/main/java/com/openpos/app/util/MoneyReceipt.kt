package com.openpos.app.util

import com.openpos.app.i18n.StoredText
import android.content.Context
import android.util.Base64
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.dueClearedByReturns
import com.openpos.app.data.entity.AdvanceOrder
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.MoneyIn
import com.openpos.app.data.entity.Sale
import java.io.File
import java.util.Locale

/**
 * A one-off money receipt — the deposit on an advance order, or a payment
 * received later against a due bill. Not a bill: there are no item lines,
 * just who paid, for what, how much and what's left. Printed and shared
 * with the same bill layout settings as a normal bill (business details,
 * logo, footer, text size, which fields to show).
 */
data class MoneyReceipt(
    /** Printed big at the top, e.g. "ADVANCE RECEIPT". */
    val title: String,
    val number: String,
    val createdAt: Long,
    val customerName: String?,
    val staffName: String?,
    /** Label/value lines under the header: the bill it pays, what was ordered, how it was paid, … */
    val details: List<Pair<String, String>>,
    /** The money lines; the bold one is the amount received. */
    val lines: List<Line>,
    /** The amount taken on this receipt, spelled out when "amount in words" is on. */
    val amountReceived: Double,
    /** Closing line, e.g. "BALANCE DUE: ৳500.00"; null for none. */
    val status: String?,
    val statusIsDue: Boolean = false,
    val note: String? = null
) {
    data class Line(val label: String, val amount: Double, val bold: Boolean = false)
}

/** Payment method as shown: "Bank transfer (DBBL)", "Cash", … in the screen's language, or the bill's when [onBill]. */
fun paymentLabel(method: String?, bankName: String?, onBill: Boolean = false): String {
    val m = StoredText.paymentMethod(method?.ifBlank { null } ?: "Cash", onBill)
    return if (!bankName.isNullOrBlank()) "$m (${bankName.trim()})" else m
}

object MoneyReceipts {

    fun advanceOrder(order: AdvanceOrder): MoneyReceipt {
        val hasTotal = order.totalEstimate > 0.0
        val balance = (order.totalEstimate - order.advanceAmount).coerceAtLeast(0.0)
        val lines = buildList {
            if (hasTotal) add(MoneyReceipt.Line("Order total (estimate)", order.totalEstimate))
            add(MoneyReceipt.Line("Advance received", order.advanceAmount, bold = true))
            if (hasTotal) add(MoneyReceipt.Line("Balance to pay", balance))
        }
        val balanceDue = hasTotal && balance > 0.009
        val status = when (order.status) {
            "FULFILLED" -> "ORDER FULFILLED"
            "CANCELLED" -> "ORDER CANCELLED"
            else -> if (balanceDue) "BALANCE DUE: ${Money.format(balance)}" else "ADVANCE RECEIVED"
        }
        return MoneyReceipt(
            title = "ADVANCE RECEIPT",
            number = order.orderNo,
            createdAt = order.createdAt,
            customerName = order.customerName,
            staffName = null,
            details = listOf("Order" to order.itemsDescription),
            lines = lines,
            amountReceived = order.advanceAmount,
            status = status,
            statusIsDue = order.status == "PENDING" && balanceDue,
            note = order.note
        )
    }

    /** A receipt for money received without a bill or sale. */
    fun moneyIn(entry: MoneyIn): MoneyReceipt = MoneyReceipt(
        title = "MONEY RECEIPT",
        number = String.format(Locale.US, "IN-%06d", entry.id),
        createdAt = entry.createdAt,
        // Listed under details instead, so it prints even with customer names switched off.
        customerName = null,
        staffName = entry.staffName,
        details = listOfNotNull(
            entry.receivedFrom?.let { "Received from" to it },
            entry.phone?.let { "Phone" to it },
            entry.reason?.let { "For" to it },
            "Paid by" to paymentLabel(entry.paymentMethod, entry.bankName)
        ),
        lines = listOf(MoneyReceipt.Line("Amount received", entry.amount, bold = true)),
        amountReceived = entry.amount,
        status = "RECEIVED",
        note = entry.note
    )

    /** A receipt for [payment], one of the payments received later against [sale]. */
    fun duePayment(sale: Sale, payment: DuePayment): MoneyReceipt {
        val dueAfter = (payment.dueBefore - payment.amount).coerceAtLeast(0.0)
        val paidBefore = (sale.total - payment.dueBefore).coerceAtLeast(0.0)
        val stillDue = dueAfter > 0.009
        return MoneyReceipt(
            title = "PAYMENT RECEIPT",
            number = payment.receiptNo ?: "PAY-${payment.id}",
            createdAt = payment.createdAt,
            customerName = sale.customerName,
            staffName = payment.staffName,
            details = listOf(
                "For bill" to sale.invoiceNo,
                "Bill date" to DateFmt.full(sale.createdAt),
                "Paid by" to paymentLabel(payment.paymentMethod, payment.bankName)
            ),
            lines = listOf(
                MoneyReceipt.Line("Bill total", sale.total),
                // After a return, part of the old due was cleared without being paid.
                MoneyReceipt.Line(
                    if (sale.dueClearedByReturns() > 0) "Paid or returned before" else "Paid before",
                    paidBefore
                ),
                MoneyReceipt.Line("Due before", payment.dueBefore),
                MoneyReceipt.Line("Received now", payment.amount, bold = true),
                MoneyReceipt.Line("Balance due", dueAfter)
            ),
            amountReceived = payment.amount,
            status = if (stillDue) "BALANCE DUE: ${Money.format(dueAfter)}" else "BILL FULLY PAID",
            statusIsDue = stillDue,
            note = payment.note
        )
    }
}

/** The bill-layout settings a money receipt is printed with, read once. */
class ReceiptLayout(context: Context) {
    val businessName = SettingsPrefs.businessName(context)
    val businessAddress = SettingsPrefs.businessAddress(context)
    val businessPhone = SettingsPrefs.businessPhone(context)
    val logoPath = SettingsPrefs.businessLogoPath(context)
    val footerMessage = SettingsPrefs.footerMessage(context)
    val showStaffName = SettingsPrefs.showStaffNameOnBill(context)
    val showAmountInWords = SettingsPrefs.showAmountInWordsOnBill(context)
    val showCustomerName = SettingsPrefs.showCustomerNameOnBill(context)
    val showBusinessAddress = SettingsPrefs.showBusinessAddressOnBill(context)
    val showBusinessPhone = SettingsPrefs.showBusinessPhoneOnBill(context)
    val fontSize = SettingsPrefs.billFontSize(context)
    val fieldOrder = SettingsPrefs.billFieldOrder(context)
    val paperWidthMm = SettingsPrefs.paperWidthMm(context)
}

object MoneyReceiptRender {

    /** Plain text, for the share sheet (WhatsApp, SMS, …). */
    fun text(context: Context, r: MoneyReceipt): String {
        val l = ReceiptLayout(context)
        val sb = StringBuilder()
        if (l.businessName.isNotBlank()) sb.appendLine(l.businessName)
        l.fieldOrder.forEach { key ->
            when (key) {
                "ADDRESS" -> if (l.showBusinessAddress && l.businessAddress.isNotBlank()) sb.appendLine(l.businessAddress)
                "PHONE" -> if (l.showBusinessPhone && l.businessPhone.isNotBlank()) sb.appendLine(l.businessPhone)
            }
        }
        if (l.businessName.isNotBlank()) sb.appendLine()
        sb.appendLine(r.title)
        sb.appendLine(r.number)
        sb.appendLine(DateFmt.full(r.createdAt))
        l.fieldOrder.forEach { key ->
            when (key) {
                "CUSTOMER" -> if (l.showCustomerName && !r.customerName.isNullOrBlank()) sb.appendLine("Customer: ${r.customerName}")
                "STAFF" -> if (l.showStaffName && !r.staffName.isNullOrBlank()) sb.appendLine("Received by: ${r.staffName}")
            }
        }
        r.details.forEach { (label, value) -> sb.appendLine("$label: $value") }
        sb.appendLine("------------------------------")
        r.lines.forEach { sb.appendLine("${it.label}: ${Money.format(it.amount)}") }
        if (l.showAmountInWords) sb.appendLine("Received (in words): ${NumberToWords.amountInWords(r.amountReceived)}")
        r.status?.let { sb.appendLine(it) }
        if (!r.note.isNullOrBlank()) sb.appendLine("Note: ${r.note}")
        sb.appendLine(l.footerMessage)
        return sb.toString()
    }

    /** ESC/POS bytes for a 58 mm / 80 mm Bluetooth thermal printer. */
    fun thermal(context: Context, r: MoneyReceipt): ByteArray {
        val l = ReceiptLayout(context)
        return EscPos.buildMoneyReceipt(
            storeName = l.businessName.ifBlank { "OpenPOS" },
            receipt = r,
            businessAddress = l.businessAddress,
            businessPhone = l.businessPhone,
            paperWidthMm = l.paperWidthMm,
            footerMessage = l.footerMessage,
            showStaffName = l.showStaffName,
            showAmountInWords = l.showAmountInWords,
            showCustomerName = l.showCustomerName,
            showBusinessAddress = l.showBusinessAddress,
            showBusinessPhone = l.showBusinessPhone,
            fontSize = l.fontSize,
            fieldOrder = l.fieldOrder
        )
    }

    /** A full-page HTML receipt for [A4Printer] (any printer, or "Save as PDF"). */
    fun html(context: Context, r: MoneyReceipt): String {
        val l = ReceiptLayout(context)
        val fontSizePx = when (l.fontSize) {
            "SMALL" -> 12
            "LARGE" -> 17
            else -> 14
        }
        val logoDataUri = l.logoPath?.let { path ->
            try {
                val bytes = File(path).takeIf { it.exists() }?.readBytes()
                if (bytes != null) "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP) else null
            } catch (e: Exception) {
                null
            }
        }
        val headerLines = buildString {
            l.fieldOrder.forEach { key ->
                when (key) {
                    "ADDRESS" -> if (l.showBusinessAddress && l.businessAddress.isNotBlank()) append("<div class=\"muted\">${esc(l.businessAddress)}</div>")
                    "PHONE" -> if (l.showBusinessPhone && l.businessPhone.isNotBlank()) append("<div class=\"muted\">${esc(l.businessPhone)}</div>")
                }
            }
        }
        val metaLines = buildString {
            append("<div><strong>No:</strong> ${esc(r.number)}</div>")
            append("<div><strong>Date:</strong> ${esc(DateFmt.full(r.createdAt))}</div>")
            l.fieldOrder.forEach { key ->
                when (key) {
                    "CUSTOMER" -> if (l.showCustomerName && !r.customerName.isNullOrBlank()) append("<div><strong>Customer:</strong> ${esc(r.customerName)}</div>")
                    "STAFF" -> if (l.showStaffName && !r.staffName.isNullOrBlank()) append("<div><strong>Received by:</strong> ${esc(r.staffName)}</div>")
                }
            }
            r.details.forEach { (label, value) -> append("<div><strong>${esc(label)}:</strong> ${esc(value)}</div>") }
        }
        val rows = r.lines.joinToString("") { line ->
            val cls = if (line.bold) " class=\"grand\"" else ""
            "<tr$cls><td class=\"label\">${esc(line.label)}</td><td class=\"num\">${esc(Money.format(line.amount))}</td></tr>"
        }
        val words = if (l.showAmountInWords) {
            "<div class=\"words\">Received (in words): ${esc(NumberToWords.amountInWords(r.amountReceived))}</div>"
        } else ""
        val status = r.status?.let {
            "<div class=\"status ${if (r.statusIsDue) "due" else "paid"}\">${esc(it)}</div>"
        } ?: ""
        val note = if (!r.note.isNullOrBlank()) "<div class=\"note\"><strong>Note:</strong> ${esc(r.note)}</div>" else ""
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            <style>
              body { font-family: sans-serif; color: #111; padding: 24px; font-size: ${fontSizePx}px; }
              .header { text-align: center; margin-bottom: 20px; }
              .header h1 { margin: 0 0 4px 0; font-size: 22px; }
              .header .muted { color: #555; font-size: 13px; }
              .title { text-align: center; font-size: 18px; font-weight: bold; letter-spacing: 1px;
                       border-top: 2px solid #111; border-bottom: 2px solid #111; padding: 6px 0; margin-bottom: 16px; }
              .meta div { margin-bottom: 4px; }
              .meta { margin-bottom: 16px; }
              table { width: 360px; margin-left: auto; border-collapse: collapse; }
              td { padding: 6px; border-bottom: 1px solid #ddd; }
              td.num { text-align: right; }
              td.label { color: #444; }
              tr.grand td { font-weight: bold; font-size: 16px; color: #111; border-top: 2px solid #111; border-bottom: 2px solid #111; }
              .words { font-size: 12px; color: #555; text-align: right; margin-top: 8px; }
              .status { text-align: right; font-weight: bold; margin-top: 10px; }
              .status.paid { color: #2e7d32; }
              .status.due { color: #c62828; }
              .note { margin-top: 16px; font-size: 13px; color: #333; }
              .sign { margin-top: 56px; display: flex; justify-content: space-between; font-size: 12px; color: #555; }
              .sign div { border-top: 1px solid #999; padding-top: 4px; width: 200px; text-align: center; }
              .footer { text-align: center; margin-top: 32px; color: #555; font-size: 13px; }
              .logo { display: block; max-width: 120px; max-height: 120px; margin: 0 auto 8px auto; }
            </style>
            </head>
            <body>
              <div class="header">
                ${if (logoDataUri != null) "<img class=\"logo\" src=\"$logoDataUri\" />" else ""}
                ${if (l.businessName.isNotBlank()) "<h1>${esc(l.businessName)}</h1>" else ""}
                $headerLines
              </div>
              <div class="title">${esc(r.title)}</div>
              <div class="meta">$metaLines</div>
              <table>$rows</table>
              $words
              $status
              $note
              <div class="sign"><div>Customer signature</div><div>Received by</div></div>
              <div class="footer">${esc(l.footerMessage)}</div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
