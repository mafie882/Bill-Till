package com.openpos.app.util

import com.openpos.app.receipt.ReceiptTemplate
import com.openpos.app.receipt.ReceiptRenderer
import com.openpos.app.receipt.ElementType
import com.openpos.app.receipt.BillFontStyle
import com.openpos.app.receipt.BillElement
import com.openpos.app.receipt.BillData
import com.openpos.app.receipt.BillAlign
import com.openpos.app.i18n.Lang
import com.openpos.app.i18n.docStr
import com.openpos.app.R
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
            if (hasTotal) add(MoneyReceipt.Line(docStr(R.string.doc_order_total), order.totalEstimate))
            add(MoneyReceipt.Line(docStr(R.string.doc_advance_line), order.advanceAmount, bold = true))
            if (hasTotal) add(MoneyReceipt.Line(docStr(R.string.doc_balance_to_pay), balance))
        }
        val balanceDue = hasTotal && balance > 0.009
        val status = when (order.status) {
            "FULFILLED" -> docStr(R.string.doc_order_fulfilled)
            "CANCELLED" -> docStr(R.string.doc_order_cancelled)
            else -> if (balanceDue) docStr(R.string.doc_balance_due_line, Money.format(balance)) else docStr(R.string.doc_advance_received)
        }
        return MoneyReceipt(
            title = docStr(R.string.doc_advance_receipt),
            number = order.orderNo,
            createdAt = order.createdAt,
            customerName = order.customerName,
            staffName = null,
            details = listOf(docStr(R.string.doc_order) to order.itemsDescription),
            lines = lines,
            amountReceived = order.advanceAmount,
            status = status,
            statusIsDue = order.status == "PENDING" && balanceDue,
            note = order.note
        )
    }

    /** A receipt for money received without a bill or sale. */
    fun moneyIn(entry: MoneyIn): MoneyReceipt = MoneyReceipt(
        title = docStr(R.string.doc_money_receipt),
        number = String.format(Locale.US, "IN-%06d", entry.id),
        createdAt = entry.createdAt,
        // Listed under details instead, so it prints even with customer names switched off.
        customerName = null,
        staffName = entry.staffName,
        details = listOfNotNull(
            entry.receivedFrom?.let { docStr(R.string.received_from) to it },
            entry.phone?.let { docStr(R.string.phone) to it },
            entry.reason?.let { docStr(R.string.doc_for) to it },
            docStr(R.string.doc_paid_by) to paymentLabel(entry.paymentMethod, entry.bankName, onBill = true)
        ),
        lines = listOf(MoneyReceipt.Line(docStr(R.string.amount_received), entry.amount, bold = true)),
        amountReceived = entry.amount,
        status = docStr(R.string.doc_received_status),
        note = entry.note
    )

    /** A receipt for [payment], one of the payments received later against [sale]. */
    fun duePayment(sale: Sale, payment: DuePayment): MoneyReceipt {
        val dueAfter = (payment.dueBefore - payment.amount).coerceAtLeast(0.0)
        val paidBefore = (sale.total - payment.dueBefore).coerceAtLeast(0.0)
        val stillDue = dueAfter > 0.009
        return MoneyReceipt(
            title = docStr(R.string.doc_payment_receipt),
            number = payment.receiptNo ?: "PAY-${payment.id}",
            createdAt = payment.createdAt,
            customerName = sale.customerName,
            staffName = payment.staffName,
            details = listOf(
                docStr(R.string.doc_for_bill) to sale.invoiceNo,
                docStr(R.string.doc_bill_date) to DateFmt.billFull(sale.createdAt),
                docStr(R.string.doc_paid_by) to paymentLabel(payment.paymentMethod, payment.bankName, onBill = true)
            ),
            lines = listOf(
                MoneyReceipt.Line(docStr(R.string.doc_bill_total), sale.total),
                // After a return, part of the old due was cleared without being paid.
                MoneyReceipt.Line(
                    if (sale.dueClearedByReturns() > 0) docStr(R.string.doc_paid_or_returned) else docStr(R.string.doc_paid_before),
                    paidBefore
                ),
                MoneyReceipt.Line(docStr(R.string.doc_due_before), payment.dueBefore),
                MoneyReceipt.Line(docStr(R.string.doc_received_now), payment.amount, bold = true),
                MoneyReceipt.Line(docStr(R.string.doc_balance_due), dueAfter)
            ),
            amountReceived = payment.amount,
            status = if (stillDue) docStr(R.string.doc_balance_due_line, Money.format(dueAfter)) else docStr(R.string.doc_bill_fully_paid),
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
        sb.appendLine(DateFmt.billFull(r.createdAt))
        l.fieldOrder.forEach { key ->
            when (key) {
                "CUSTOMER" -> if (l.showCustomerName && !r.customerName.isNullOrBlank()) sb.appendLine(docStr(R.string.mr_customer_line, r.customerName))
                "STAFF" -> if (l.showStaffName && !r.staffName.isNullOrBlank()) sb.appendLine(docStr(R.string.mr_received_by_line, r.staffName))
            }
        }
        r.details.forEach { (label, value) -> sb.appendLine("$label: $value") }
        sb.appendLine("------------------------------")
        r.lines.forEach { sb.appendLine("${it.label}: ${Money.format(it.amount)}") }
        if (l.showAmountInWords) sb.appendLine(docStr(R.string.doc_received_in_words, NumberToWords.amountInWords(r.amountReceived, onBill = true)))
        r.status?.let { sb.appendLine(it) }
        if (!r.note.isNullOrBlank()) sb.appendLine(docStr(R.string.mr_note_line, r.note))
        sb.appendLine(l.footerMessage)
        return sb.toString()
    }

    /** ESC/POS bytes for a 58 mm / 80 mm Bluetooth thermal printer. */
    fun thermal(context: Context, r: MoneyReceipt): ByteArray {
        val l = ReceiptLayout(context)
        if (needsPicture(l, r)) return picture(l, r)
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

    /** The printer's built-in letters can't print Bangla, whether it is our wording or what was typed. */
    private fun needsPicture(l: ReceiptLayout, r: MoneyReceipt): Boolean {
        if (Lang.isBanglaBill) return true
        val typed = listOf(
            l.businessName, l.businessAddress, l.businessPhone, l.footerMessage,
            r.customerName, r.staffName, r.note
        ) + r.details.map { it.second }
        // ৳ is in the Bengali block too, but English receipts have always gone out as text with it.
        return typed.any { s -> s != null && s.any { it in '\u0980'..'\u09FF' && it != '৳' } }
    }

    /** The same receipt as [EscPos.buildMoneyReceipt], drawn by the bill renderer and sent as a picture. */
    private fun picture(l: ReceiptLayout, r: MoneyReceipt): ByteArray {
        val paper = ReceiptTemplate.widthFor(l.paperWidthMm)
        val width = paper - 16f
        val scale = when (l.fontSize) {
            "SMALL" -> 0.85f
            "LARGE" -> 1.25f
            else -> 1f
        }
        val elements = mutableListOf<BillElement>()
        var y = 8f

        fun add(element: BillElement) {
            elements += element
            y += element.height + 2f
        }

        // "||" splits a line into left and right, so typed words must not contain it.
        fun clean(s: String) = s.replace("||", "|")

        // Each block starts one line high; the renderer grows it to fit and moves the rest down.
        fun text(content: String, size: Float = 22f, bold: Boolean = false, center: Boolean = false) = add(
            BillElement(
                type = ElementType.TEXT, content = content, x = 8f, y = y, width = width,
                height = size * scale, fontSize = size * scale,
                fontStyle = if (bold) BillFontStyle.BOLD else BillFontStyle.NORMAL,
                textAlign = if (center) BillAlign.CENTER else BillAlign.LEFT
            )
        )

        fun divider() = add(BillElement(type = ElementType.DIVIDER, x = 8f, y = y, width = width, height = 10f))

        text(clean(l.businessName.ifBlank { "OpenPOS" }), 30f, bold = true, center = true)
        l.fieldOrder.forEach { key ->
            when (key) {
                "ADDRESS" -> if (l.showBusinessAddress && l.businessAddress.isNotBlank()) text(clean(l.businessAddress), 20f, center = true)
                "PHONE" -> if (l.showBusinessPhone && l.businessPhone.isNotBlank()) text(clean(l.businessPhone), 20f, center = true)
            }
        }
        y += 12f
        text(r.title, 26f, bold = true, center = true)
        text(r.number, center = true)
        text(DateFmt.billFull(r.createdAt), 20f, center = true)
        l.fieldOrder.forEach { key ->
            when (key) {
                "CUSTOMER" -> if (l.showCustomerName && !r.customerName.isNullOrBlank()) text(clean(docStr(R.string.mr_customer_line, r.customerName)))
                "STAFF" -> if (l.showStaffName && !r.staffName.isNullOrBlank()) text(clean(docStr(R.string.mr_received_by_line, r.staffName)))
            }
        }
        r.details.forEach { (label, value) -> text(clean("$label: $value")) }
        divider()
        r.lines.forEach { text(clean(it.label) + "||" + Money.format(it.amount), bold = it.bold) }
        divider()
        if (l.showAmountInWords) text("(${NumberToWords.amountInWords(r.amountReceived, onBill = true)})", 20f)
        r.status?.let { text(if (r.statusIsDue) it else "** $it **", bold = true, center = true) }
        if (!r.note.isNullOrBlank()) text(clean(docStr(R.string.mr_note_line, r.note)))
        y += 48f
        text(docStr(R.string.doc_received_by_label) + " ________________")
        y += 8f
        text(clean(l.footerMessage), center = true)

        val renderer = ReceiptRenderer(BillData(emptyMap(), emptyList(), emptyList(), null))
        return EscPos.buildRaster(renderer.bitmap(ReceiptTemplate(paperWidthMm = l.paperWidthMm, elements = elements)))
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
            append("<div><strong>${docStr(R.string.doc_no_label)}</strong> ${esc(r.number)}</div>")
            append("<div><strong>${docStr(R.string.doc_date_label)}</strong> ${esc(DateFmt.billFull(r.createdAt))}</div>")
            l.fieldOrder.forEach { key ->
                when (key) {
                    "CUSTOMER" -> if (l.showCustomerName && !r.customerName.isNullOrBlank()) append("<div><strong>${docStr(R.string.doc_customer_label)}</strong> ${esc(r.customerName)}</div>")
                    "STAFF" -> if (l.showStaffName && !r.staffName.isNullOrBlank()) append("<div><strong>${docStr(R.string.doc_received_by_label)}</strong> ${esc(r.staffName)}</div>")
                }
            }
            r.details.forEach { (label, value) -> append("<div><strong>${esc(label)}:</strong> ${esc(value)}</div>") }
        }
        val rows = r.lines.joinToString("") { line ->
            val cls = if (line.bold) " class=\"grand\"" else ""
            "<tr$cls><td class=\"label\">${esc(line.label)}</td><td class=\"num\">${esc(Money.format(line.amount))}</td></tr>"
        }
        val words = if (l.showAmountInWords) {
            "<div class=\"words\">${esc(docStr(R.string.doc_received_in_words, NumberToWords.amountInWords(r.amountReceived, onBill = true)))}</div>"
        } else ""
        val status = r.status?.let {
            "<div class=\"status ${if (r.statusIsDue) "due" else "paid"}\">${esc(it)}</div>"
        } ?: ""
        val note = if (!r.note.isNullOrBlank()) "<div class=\"note\"><strong>${docStr(R.string.doc_note_label)}</strong> ${esc(r.note)}</div>" else ""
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
              .title { text-align: center; font-size: 18px; font-weight: bold; letter-spacing: ${if (Lang.isBanglaBill) 0 else 1}px;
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
              <div class="sign"><div>${docStr(R.string.doc_customer_signature)}</div><div>${docStr(R.string.doc_received_by_sign)}</div></div>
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
