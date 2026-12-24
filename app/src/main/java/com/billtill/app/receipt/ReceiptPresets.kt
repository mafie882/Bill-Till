package com.billtill.app.receipt

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.StringRes
import com.billtill.app.R
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.i18n.docStr
import kotlin.math.ceil

/** The ready-made layouts offered in the bill designer. */
enum class ReceiptPreset(@StringRes val title: Int, @StringRes val detail: Int) {
    CLASSIC(R.string.layout_classic, R.string.layout_classic_detail),
    COMPACT(R.string.layout_compact, R.string.layout_compact_detail),
    DUE(R.string.layout_due, R.string.layout_due_detail),
    QR(R.string.layout_qr, R.string.layout_qr_detail),
    MODERN(R.string.layout_modern, R.string.layout_modern_detail),
    COLUMNS(R.string.layout_columns, R.string.layout_columns_detail),
    ELEGANT(R.string.layout_elegant, R.string.layout_elegant_detail)
}

/** Made-up bills the designer can show a design with. */
enum class PreviewScenario(@StringRes val label: Int) {
    PAID(R.string.preview_paid),
    DUE(R.string.preview_due),
    NOTES(R.string.preview_notes),
    BANGLA(R.string.preview_bangla),
    REFUND(R.string.preview_refund),
    VOID(R.string.preview_void),
    LONG(R.string.preview_long),

    /** The other papers (receipts, quotation) are looked at with these; the sale bill doesn't list them. */
    SAMPLE(R.string.preview_sample),
    BALANCE(R.string.preview_balance)
}

/**
 * Every layout must print the total, the payments, change, a refund and the
 * amount due. Those lines hide themselves on bills they don't apply to; a
 * layout without one would hand a customer a bill that leaves money out.
 */
object ReceiptPresets {

    /** [preset] on this paper, not yet fitted to its text: pass it through [ReceiptRenderer.normalize]. */
    fun build(context: Context, preset: ReceiptPreset, paperWidthMm: Int): ReceiptTemplate {
        val paper = ReceiptTemplate.widthFor(paperWidthMm)
        val margin = 8f
        val full = paper - margin * 2

        val compact = preset == ReceiptPreset.COMPACT
        val scale = when (SettingsPrefs.billFontSize(context)) {
            "SMALL" -> 0.88f
            "LARGE" -> 1.2f
            else -> 1f
        } * if (compact) 0.9f else 1f
        val gap = if (compact) 2f else 5f

        var y = 8f
        val elements = mutableListOf<BillElement>()
        /** The typeface family of the text and items table placed from here on. */
        var family = BillFontFamily.DEFAULT

        fun place(element: BillElement) {
            elements += element.copy(y = y)
            y += element.height + gap
        }

        fun text(
            content: String,
            size: Float = 20f,
            style: BillFontStyle = BillFontStyle.NORMAL,
            align: BillAlign = BillAlign.LEFT,
            inverted: Boolean = false,
            shape: ElementShape = ElementShape.NONE
        ) = place(
            BillElement(
                type = if ("{{" in content) ElementType.DYNAMIC_FIELD else ElementType.TEXT,
                content = content, x = margin, y = y, width = full,
                height = ceil(size * scale * 1.32f) + 2f, fontSize = size * scale,
                fontStyle = style, textAlign = align, invertedColors = inverted,
                shape = shape, fontFamily = family
            )
        )

        fun divider(dashed: Boolean) = place(
            BillElement(
                type = ElementType.DIVIDER, x = margin, y = y, width = full, height = 10f,
                shape = if (dashed) ElementShape.DASHED_BOX else ElementShape.NONE,
                borderWidth = if (dashed) 1.5f else 2f
            )
        )

        /** A divider in one of the newer line styles. */
        fun line(style: LineStyle, height: Float = 12f) = place(
            BillElement(
                type = ElementType.DIVIDER, x = margin, y = y, width = full, height = height,
                lineStyle = style, borderWidth = 2f
            )
        )

        fun logo(width: Float, height: Float) = place(
            BillElement(type = ElementType.LOGO, x = (paper - width) / 2f, y = y, width = width, height = height)
        )

        fun items(size: Float, columns: Boolean = false, serial: Boolean = false) = place(
            BillElement(
                type = ElementType.ITEMS_TABLE, x = margin, y = y, width = full, height = 100f, fontSize = size * scale,
                tableLayout = if (columns) TableLayout.COLUMNS else TableLayout.LIST,
                serialNumbers = serial, fontFamily = family
            )
        )

        fun total(size: Float) =
            text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", size, BillFontStyle.BOLD)

        /** "Items: 3 || Qty: 5". */
        fun counts(size: Float) = text(
            docStr(R.string.doc_items_line, "{{item_count}}") + "||" + docStr(R.string.doc_qty_line, "{{total_qty}}"),
            size
        )

        /** Payments, change and refund. Every layout has all three. */
        fun paid(size: Float) {
            text("{{payments}}", size)
            text(docStr(R.string.change) + "||{{change}}", size)
            text(docStr(R.string.refunded) + "||{{refunded}}", size)
        }

        fun due(size: Float, inverted: Boolean = false) =
            text(docStr(R.string.doc_due) + "||{{due_amount}}", size, BillFontStyle.BOLD, inverted = inverted)

        fun barcode(height: Float) = place(
            BillElement(
                type = ElementType.BARCODE, content = "{{invoice_no}}", x = margin, y = y, width = full,
                height = height, fontSize = 18f * scale
            )
        )

        var frame = false

        // Address and phone always get a line each: on one line, an empty one
        // would leave its separator behind.
        when (preset) {
            ReceiptPreset.CLASSIC -> {
                logo(120f, 88f)
                text("{{shop_name}}", 28f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 19f, align = BillAlign.CENTER)
                text("{{phone}}", 19f, align = BillAlign.CENTER)
                divider(dashed = false)
                text(docStr(R.string.doc_invoice_line, "{{invoice_no}}"))
                text("{{date}}", 19f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"))
                text(docStr(R.string.doc_served_by, "{{staff_name}}"), 19f)
                divider(dashed = true)
                items(20f)
                divider(dashed = false)
                total(28f)
                text("({{total_in_words}})", 17f, BillFontStyle.ITALIC)
                paid(19f)
                due(26f, inverted = true)
                text("{{payment_status}}", 22f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{footer}}", align = BillAlign.CENTER)
            }

            ReceiptPreset.COMPACT -> {
                text("{{shop_name}}", 25f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{phone}}", 18f, align = BillAlign.CENTER)
                divider(dashed = true)
                text("#{{invoice_no}}||{{date}}", 18f)
                text("{{customer_name}}", 18f)
                items(19f)
                divider(dashed = true)
                total(25f)
                paid(18f)
                due(22f)
                text("{{footer}}", 18f, align = BillAlign.CENTER)
            }

            ReceiptPreset.DUE -> {
                logo(104f, 76f)
                text("{{shop_name}}", 27f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 18f, align = BillAlign.CENTER)
                text("{{phone}}", 18f, align = BillAlign.CENTER)
                divider(dashed = false)
                text(docStr(R.string.doc_invoice_line, "{{invoice_no}}"), 21f, BillFontStyle.BOLD)
                text("{{date}}||{{staff_name}}", 18f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 21f, BillFontStyle.BOLD)
                divider(dashed = true)
                items(20f)
                divider(dashed = false)
                total(26f)
                paid(19f)
                due(28f, inverted = true)
                text("{{payment_status}}", 21f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("({{total_in_words}})", 17f, BillFontStyle.ITALIC)
                text("{{footer}}", 19f, align = BillAlign.CENTER)
            }

            ReceiptPreset.QR -> {
                text("{{shop_name}}", 30f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 19f, align = BillAlign.CENTER)
                text("{{phone}}", 19f, align = BillAlign.CENTER)
                divider(dashed = true)
                text("{{invoice_no}}||{{date}}", 19f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 19f)
                items(20f)
                divider(dashed = true)
                total(28f)
                paid(19f)
                due(24f)
                text("{{payment_status}}", 20f, BillFontStyle.BOLD, BillAlign.CENTER)
                val side = 160f
                place(
                    BillElement(
                        type = ElementType.QR_CODE, content = "{{qr_payload}}",
                        x = (paper - side) / 2f, y = y, width = side, height = side
                    )
                )
                text("{{footer}}", align = BillAlign.CENTER)
            }

            ReceiptPreset.MODERN -> {
                frame = true
                logo(104f, 76f)
                text("{{shop_name}}", 27f, BillFontStyle.BOLD, BillAlign.CENTER, inverted = true, shape = ElementShape.ROUNDED_RECT)
                text("{{address}}", 18f, align = BillAlign.CENTER)
                text("{{phone}}", 18f, align = BillAlign.CENTER)
                line(LineStyle.DOTTED)
                text("{{invoice_no}}||{{date}}", 18f, BillFontStyle.BOLD)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 18f)
                text(docStr(R.string.doc_served_by, "{{staff_name}}"), 18f)
                line(LineStyle.DOTTED)
                items(19f, columns = true, serial = true)
                counts(18f)
                line(LineStyle.DOUBLE)
                total(26f)
                paid(18f)
                due(24f, inverted = true)
                text("{{payment_status}}", 21f, BillFontStyle.BOLD, BillAlign.CENTER, shape = ElementShape.ROUNDED_RECT)
                text("{{footer}}", 18f, align = BillAlign.CENTER)
            }

            ReceiptPreset.COLUMNS -> {
                text("{{shop_name}}", 26f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 18f, align = BillAlign.CENTER)
                text("{{phone}}", 18f, align = BillAlign.CENTER)
                divider(dashed = true)
                text("{{invoice_no}}||{{date}}", 18f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 18f)
                items(19f, columns = true, serial = true)
                divider(dashed = true)
                counts(18f)
                total(26f)
                paid(18f)
                due(22f)
                text("{{payment_status}}", 20f, BillFontStyle.BOLD, BillAlign.CENTER)
                barcode(70f)
                text("{{footer}}", 18f, align = BillAlign.CENTER)
            }

            ReceiptPreset.ELEGANT -> {
                family = BillFontFamily.SERIF
                logo(104f, 76f)
                text("{{shop_name}}", 30f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{address}}", 18f, BillFontStyle.ITALIC, BillAlign.CENTER)
                text("{{phone}}", 18f, BillFontStyle.ITALIC, BillAlign.CENTER)
                line(LineStyle.DOUBLE)
                text("{{invoice_no}}||{{date}}", 18f)
                text(docStr(R.string.mr_customer_line, "{{customer_name}}"), 18f)
                line(LineStyle.DOUBLE)
                items(19f)
                line(LineStyle.DOUBLE)
                total(27f)
                text("({{total_in_words}})", 17f, BillFontStyle.ITALIC)
                paid(18f)
                due(24f, inverted = true)
                text("{{payment_status}}", 21f, BillFontStyle.BOLD, BillAlign.CENTER)
                text("{{footer}}", 20f, BillFontStyle.ITALIC, BillAlign.CENTER)
                line(LineStyle.CUT, height = 20f)
            }
        }

        return ReceiptTemplate(paperWidthMm = paperWidthMm, elements = elements, pageFrame = frame)
    }

    /** A made-up bill for [scenario], with this shop's real details and settings. Call on the main thread. */
    fun previewData(context: Context, scenario: PreviewScenario, logo: Bitmap?): BillData {
        fun item(name: String, quantity: Double, price: Double, note: String? = null) =
            SaleItem(saleId = 0, productId = null, productName = name, quantity = quantity, unitPrice = price, note = note)

        val first = docStr(R.string.doc_sample_item)
        val second = docStr(R.string.doc_sample_item_other)
        val paid = Sale(
            invoiceNo = "INV-000123-482", createdAt = System.currentTimeMillis(),
            subTotal = 1450.0, discountAmount = 50.0, total = 1400.0, amountPaid = 1400.0, changeDue = 100.0,
            customerName = docStr(R.string.doc_sample_customer), staffName = docStr(R.string.doc_sample_staff)
        )
        val (sale, items) = when (scenario) {
            PreviewScenario.PAID, PreviewScenario.SAMPLE ->
                paid to listOf(item(first, 2.0, 500.0), item(second, 1.0, 450.0))

            PreviewScenario.DUE, PreviewScenario.BALANCE -> paid.copy(
                subTotal = 2400.0, discountAmount = 0.0, total = 2400.0,
                amountPaid = 1000.0, changeDue = 0.0, dueAmount = 1400.0, isPaid = false,
                paymentMethod = "Mobile payment"
            ) to listOf(item(first, 3.0, 600.0), item(second, 2.0, 300.0))

            PreviewScenario.NOTES -> paid.copy(
                subTotal = 1800.0, discountAmount = 150.0, taxAmount = 120.0, total = 1770.0,
                amountPaid = 1770.0, changeDue = 0.0, paymentMethod = "Card",
                note = docStr(R.string.additional_info)
            ) to listOf(item(first, 2.0, 900.0, docStr(R.string.doc_sample_item_note)))

            PreviewScenario.BANGLA -> paid.copy(
                subTotal = 950.0, total = 900.0, amountPaid = 900.0,
                customerName = docStr(R.string.doc_sample_bn_customer), staffName = docStr(R.string.doc_sample_bn_staff)
            ) to listOf(
                item(docStr(R.string.doc_sample_bn_item), 2.0, 350.0),
                item(docStr(R.string.doc_sample_bn_item_other), 1.0, 250.0)
            )

            PreviewScenario.REFUND -> paid.copy(refundedAmount = 450.0) to
                listOf(item(first, 2.0, 500.0), item(second, 1.0, 450.0))

            PreviewScenario.VOID -> paid.copy(isVoided = true) to
                listOf(item(first, 2.0, 500.0), item(second, 1.0, 450.0))

            PreviewScenario.LONG -> {
                val lines = (1..12).map { n -> item("$first $n", (n % 3 + 1).toDouble(), 100.0 + n * 25.0) }
                val sum = lines.sumOf { it.quantity * it.unitPrice }
                paid.copy(
                    subTotal = sum, discountAmount = 0.0, total = sum, amountPaid = sum, changeDue = 0.0
                ) to lines
            }
        }
        return BillData.of(context, sale, items, emptyList(), logo)
    }
}
