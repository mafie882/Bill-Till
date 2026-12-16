package com.openpos.app.receipt

import android.content.Context
import com.openpos.app.R
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import com.openpos.app.i18n.docStr
import kotlin.math.ceil

enum class ReceiptPresetId(val title: String, val subtitle: String) {
    CLASSIC("Classic Receipt", "Balanced thermal layout with header, items, totals & footer"),
    COMPACT("Compact Thermal", "Tight spacing to save paper on fast counter sales"),
    DUE_INVOICE("Due & Credit Slip", "Highlights due balance, payment status & terms clearly"),
    MODERN_QR("Modern + QR", "Clean header, item breakdown, QR summary & polite closing")
}

enum class PreviewScenario(val label: String) {
    PAID("Paid"),
    DUE("Due"),
    NOTES("Notes & Tax"),
    BANGLA("বাংলা")
}

object ReceiptPresets {

    fun all(): List<ReceiptPresetId> = ReceiptPresetId.entries

    fun build(
        context: Context,
        preset: ReceiptPresetId,
        paperWidthMm: Int = SettingsPrefs.paperWidthMm(context)
    ): ReceiptTemplate {
        val paper = ReceiptTemplate.widthFor(paperWidthMm)
        val margin = 8f
        val full = paper - margin * 2

        val baseScale = when (SettingsPrefs.billFontSize(context)) {
            "SMALL" -> 0.88f
            "LARGE" -> 1.2f
            else -> 1f
        }
        val densityScale = when (preset) {
            ReceiptPresetId.COMPACT -> 0.9f
            else -> 1f
        }
        val scale = baseScale * densityScale
        val gap = if (preset == ReceiptPresetId.COMPACT) 2f else 5f

        var y = 8f
        val elements = mutableListOf<BillElement>()

        fun place(el: BillElement, extraGapAfter: Float = 0f) {
            val placed = el.copy(
                x = el.x.coerceIn(0f, (paper - el.width).coerceAtLeast(0f)),
                y = y
            )
            elements += placed
            y += placed.height + gap + extraGapAfter
        }

        fun text(
            content: String,
            size: Float = 20f,
            style: BillFontStyle = BillFontStyle.NORMAL,
            align: BillAlign = BillAlign.LEFT,
            shape: ElementShape = ElementShape.NONE,
            inverted: Boolean = false,
            extraGapAfter: Float = 0f
        ) {
            val s = size * scale
            val h = ceil(s * 1.32f) + if (shape == ElementShape.NONE) 2f else 10f
            place(
                BillElement(
                    type = if ("{{" in content) ElementType.DYNAMIC_FIELD else ElementType.TEXT,
                    content = content,
                    x = margin,
                    y = y,
                    width = full,
                    height = h,
                    fontSize = s,
                    fontStyle = style,
                    textAlign = align,
                    shape = shape,
                    invertedColors = inverted
                ),
                extraGapAfter = extraGapAfter
            )
        }

        fun divider(dashed: Boolean = true) {
            place(
                BillElement(
                    type = ElementType.DIVIDER,
                    content = "",
                    x = margin,
                    y = y,
                    width = full,
                    height = 10f,
                    shape = if (dashed) ElementShape.DASHED_BOX else ElementShape.NONE,
                    borderWidth = if (dashed) 1.5f else 2f
                )
            )
        }

        when (preset) {
            ReceiptPresetId.CLASSIC -> {
                place(
                    BillElement(
                        type = ElementType.LOGO,
                        x = (paper - 120f) / 2f,
                        y = y,
                        width = 120f,
                        height = 88f
                    )
                )
                text("{{shop_name}}", 28f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 19f, align = BillAlign.CENTER)
                text("{{phone}}", 19f, align = BillAlign.CENTER)
                divider(dashed = false)
                text(docStr(R.string.doc_invoice_line, "{{invoice_no}}"), 20f)
                text("{{date}}", 19f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 20f)
                text(docStr(R.string.doc_served_by, "{{staff_name}}"), 19f)
                divider(dashed = true)
                place(
                    BillElement(
                        type = ElementType.ITEMS_TABLE,
                        x = margin,
                        y = y,
                        width = full,
                        height = 100f,
                        fontSize = 20f * scale
                    )
                )
                divider(dashed = false)
                text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", 28f, BillFontStyle.BOLD)
                text("({{total_in_words}})", 17f, BillFontStyle.ITALIC)
                text("{{payments}}", 19f)
                text(docStr(R.string.change) + "||{{change}}", 19f)
                text(docStr(R.string.refunded) + "||{{refunded}}", 19f)
                text(docStr(R.string.doc_due) + "||{{due_amount}}", 26f, BillFontStyle.BOLD, inverted = true)
                text("{{payment_status}}", 22f, BillFontStyle.BOLD, BillAlign.CENTER, extraGapAfter = 4f)
                text("{{footer}}", 20f, align = BillAlign.CENTER)
            }

            ReceiptPresetId.COMPACT -> {
                text("{{shop_name}}", 25f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{phone}}", 18f, align = BillAlign.CENTER)
                divider(dashed = true)
                text("#{{invoice_no}}||{{date}}", 18f)
                text("{{customer_name}}", 18f)
                place(
                    BillElement(
                        type = ElementType.ITEMS_TABLE,
                        x = margin,
                        y = y,
                        width = full,
                        height = 90f,
                        fontSize = 19f * scale
                    )
                )
                divider(dashed = true)
                text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", 25f, BillFontStyle.BOLD)
                text("{{payments}}", 18f)
                text(docStr(R.string.doc_due) + "||{{due_amount}}", 22f, BillFontStyle.BOLD)
                text("{{footer}}", 18f, align = BillAlign.CENTER)
            }

            ReceiptPresetId.DUE_INVOICE -> {
                place(
                    BillElement(
                        type = ElementType.LOGO,
                        x = (paper - 104f) / 2f,
                        y = y,
                        width = 104f,
                        height = 76f
                    )
                )
                text("{{shop_name}}", 27f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}} • {{phone}}", 18f, align = BillAlign.CENTER)
                divider(dashed = false)
                text(docStr(R.string.doc_invoice_line, "{{invoice_no}}"), 21f, BillFontStyle.BOLD)
                text("{{date}}||{{staff_name}}", 18f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 21f, BillFontStyle.BOLD)
                divider(dashed = true)
                place(
                    BillElement(
                        type = ElementType.ITEMS_TABLE,
                        x = margin,
                        y = y,
                        width = full,
                        height = 100f,
                        fontSize = 20f * scale
                    )
                )
                divider(dashed = false)
                text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", 26f, BillFontStyle.BOLD)
                text("{{payments}}", 19f)
                text(docStr(R.string.doc_due) + "||{{due_amount}}", 28f, BillFontStyle.BOLD, inverted = true)
                text("({{total_in_words}})", 17f, BillFontStyle.ITALIC, extraGapAfter = 4f)
                text("{{footer}}", 19f, align = BillAlign.CENTER)
            }

            ReceiptPresetId.MODERN_QR -> {
                text("{{shop_name}}", 30f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 19f, align = BillAlign.CENTER)
                text("{{phone}}", 19f, align = BillAlign.CENTER)
                divider(dashed = true)
                text("{{invoice_no}}||{{date}}", 19f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 19f)
                place(
                    BillElement(
                        type = ElementType.ITEMS_TABLE,
                        x = margin,
                        y = y,
                        width = full,
                        height = 100f,
                        fontSize = 20f * scale
                    )
                )
                divider(dashed = true)
                text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", 28f, BillFontStyle.BOLD)
                text("{{payments}}", 19f)
                text(docStr(R.string.change) + "||{{change}}", 19f)
                text(docStr(R.string.doc_due) + "||{{due_amount}}", 24f, BillFontStyle.BOLD)
                val qrSize = minOf(128f, full * 0.36f)
                place(
                    BillElement(
                        type = ElementType.QR_CODE,
                        content = "{{qr_payload}}",
                        x = (paper - qrSize) / 2f,
                        y = y,
                        width = qrSize,
                        height = qrSize
                    )
                )
                text("{{footer}}", 20f, align = BillAlign.CENTER)
            }
        }

        val rawTemplate = ReceiptTemplate(paperWidthMm = paperWidthMm, elements = elements)
        return ReceiptRenderer(BillData.sample(context)).normalize(rawTemplate)
    }

    fun previewData(
        context: Context,
        scenario: PreviewScenario,
        duePayments: List<DuePayment> = emptyList()
    ): BillData {
        val now = System.currentTimeMillis()
        return when (scenario) {
            PreviewScenario.PAID -> BillData.of(
                context = context,
                sale = Sale(
                    invoiceNo = "INV-2026-104",
                    createdAt = now,
                    subTotal = 1450.0,
                    discountAmount = 50.0,
                    taxAmount = 0.0,
                    total = 1400.0,
                    amountPaid = 1400.0,
                    dueAmount = 0.0,
                    changeDue = 100.0,
                    isPaid = true,
                    paymentMethod = "CASH",
                    customerName = docStr(R.string.doc_sample_customer),
                    staffName = docStr(R.string.doc_sample_staff)
                ),
                items = listOf(
                    SaleItem(saleId = 0, productId = null, productName = docStr(R.string.doc_sample_item), quantity = 2.0, unitPrice = 500.0),
                    SaleItem(saleId = 0, productId = null, productName = docStr(R.string.doc_sample_item_other), quantity = 1.0, unitPrice = 450.0)
                ),
                duePayments = duePayments
            )

            PreviewScenario.DUE -> BillData.of(
                context = context,
                sale = Sale(
                    invoiceNo = "INV-2026-105",
                    createdAt = now,
                    subTotal = 2400.0,
                    discountAmount = 0.0,
                    taxAmount = 0.0,
                    total = 2400.0,
                    amountPaid = 1000.0,
                    dueAmount = 1400.0,
                    isPaid = false,
                    paymentMethod = "BKASH",
                    customerName = "Karim Traders",
                    staffName = docStr(R.string.doc_sample_staff)
                ),
                items = listOf(
                    SaleItem(saleId = 0, productId = null, productName = "Wholesale Pack A", quantity = 3.0, unitPrice = 600.0),
                    SaleItem(saleId = 0, productId = null, productName = "Wholesale Pack B", quantity = 2.0, unitPrice = 300.0)
                ),
                duePayments = duePayments
            )

            PreviewScenario.NOTES -> BillData.of(
                context = context,
                sale = Sale(
                    invoiceNo = "INV-2026-106",
                    createdAt = now,
                    subTotal = 1800.0,
                    discountAmount = 150.0,
                    taxAmount = 120.0,
                    total = 1770.0,
                    amountPaid = 1770.0,
                    dueAmount = 0.0,
                    isPaid = true,
                    paymentMethod = "CARD",
                    customerName = "Nadia Rahman",
                    staffName = docStr(R.string.doc_sample_staff),
                    note = "Deliver before 6 PM; ring bell at gate."
                ),
                items = listOf(
                    SaleItem(
                        saleId = 0,
                        productId = null,
                        productName = "Special Gift Box",
                        quantity = 2.0,
                        unitPrice = 900.0,
                        note = "Gift wrap included"
                    )
                ),
                duePayments = duePayments
            )

            PreviewScenario.BANGLA -> BillData.of(
                context = context,
                sale = Sale(
                    invoiceNo = "INV-2026-107",
                    createdAt = now,
                    subTotal = 950.0,
                    discountAmount = 50.0,
                    taxAmount = 0.0,
                    total = 900.0,
                    amountPaid = 900.0,
                    dueAmount = 0.0,
                    isPaid = true,
                    paymentMethod = "CASH",
                    customerName = "রফিকুল ইসলাম",
                    staffName = "সুমাইয়া"
                ),
                items = listOf(
                    SaleItem(saleId = 0, productId = null, productName = "প্রিমিয়াম চা পাতা ২৫০ গ্রাম", quantity = 2.0, unitPrice = 350.0),
                    SaleItem(saleId = 0, productId = null, productName = "খাঁটি সরিষার তেল ১ লিটার", quantity = 1.0, unitPrice = 250.0)
                ),
                duePayments = duePayments
            )
        }
    }
}
