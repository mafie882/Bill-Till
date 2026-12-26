package com.billtill.app.receipt

import android.content.Context
import com.billtill.app.R
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.docStr
import kotlin.math.ceil

/**
 * The starting layout of every paper but the sale bill: one block per line, so each line can be
 * reworded, moved, restyled or deleted in the designer. Lines that don't apply to a receipt
 * (no total on an advance order, no phone on a money-in) hide themselves when they print.
 */
object DocDefaults {

    fun build(context: Context, kind: DocKind, paperWidthMm: Int): ReceiptTemplate {
        val paper = ReceiptTemplate.widthFor(paperWidthMm)
        val full = paper - 16f
        val scale = when (SettingsPrefs.billFontSize(context)) {
            "SMALL" -> 0.85f
            "LARGE" -> 1.25f
            else -> 1f
        }
        val order = SettingsPrefs.billFieldOrder(context)
        val elements = mutableListOf<BillElement>()
        var y = 8f

        fun add(element: BillElement) {
            elements += element.copy(y = y)
            y += element.height + 4f
        }

        fun text(
            content: String,
            size: Float = 22f,
            style: BillFontStyle = BillFontStyle.NORMAL,
            align: BillAlign = BillAlign.LEFT,
            inverted: Boolean = false,
            showWhen: ShowWhen = ShowWhen.ALWAYS
        ) = add(
            BillElement(
                type = if ("{{" in content) ElementType.DYNAMIC_FIELD else ElementType.TEXT,
                content = content, x = 8f, y = y, width = full,
                height = ceil(size * scale * 1.3f) + 4f, fontSize = size * scale,
                fontStyle = style, textAlign = align, invertedColors = inverted, showWhen = showWhen
            )
        )

        fun divider(shape: ElementShape = ElementShape.NONE) =
            add(BillElement(type = ElementType.DIVIDER, x = 8f, y = y, width = full, height = 10f, shape = shape))

        fun gap(height: Float) =
            add(BillElement(type = ElementType.SPACER, x = 8f, y = y, width = full, height = height))

        fun header() {
            add(BillElement(type = ElementType.LOGO, x = (paper - 128f) / 2, y = y, width = 128f, height = 96f))
            text("{{shop_name}}", 30f, BillFontStyle.BOLD, BillAlign.CENTER)
            order.forEach {
                if (it == "ADDRESS") text("{{address}}", 20f, align = BillAlign.CENTER)
                if (it == "PHONE") text("{{phone}}", 20f, align = BillAlign.CENTER)
            }
            divider()
        }

        if (kind == DocKind.QUOTATION) {
            header()
            text(docStr(R.string.doc_quotation, "{{quote_no}}"), 26f, BillFontStyle.BOLD, BillAlign.CENTER)
            text("{{date}}", 20f, align = BillAlign.CENTER)
            text(docStr(R.string.for_customer, "{{customer_name}}"))
            divider(ElementShape.DASHED_BOX)
            add(
                BillElement(
                    type = ElementType.ITEMS_TABLE, x = 8f, y = y, width = full, height = 100f,
                    fontSize = 22f * scale
                )
            )
            divider()
            text(docStr(R.string.doc_estimated_total) + "||{{grand_total}}", 28f, BillFontStyle.BOLD)
            gap(8f)
            text(docStr(R.string.doc_estimate_disclaimer), 18f, BillFontStyle.ITALIC)
        } else {
            header()
            text("{{title}}", 26f, BillFontStyle.BOLD, BillAlign.CENTER)
            text("{{receipt_no}}", 22f, align = BillAlign.CENTER)
            text("{{date}}", 20f, align = BillAlign.CENTER)
            order.forEach {
                if (it == "CUSTOMER") text(docStr(R.string.mr_customer_line, "{{customer_name}}"))
                if (it == "STAFF") text(docStr(R.string.mr_received_by_line, "{{staff_name}}"), 20f)
            }
            when (kind) {
                DocKind.ADVANCE_RECEIPT -> {
                    text(docStr(R.string.doc_order) + ": {{order}}")
                    text(docStr(R.string.doc_paid_by) + ": {{paid_by}}")
                    divider(ElementShape.DASHED_BOX)
                    text(docStr(R.string.doc_order_total) + "||{{order_total}}")
                    text(docStr(R.string.doc_advance_line) + "||{{advance}}", style = BillFontStyle.BOLD)
                    text(docStr(R.string.doc_balance_to_pay) + "||{{balance_to_pay}}")
                }

                DocKind.DUE_RECEIPT -> {
                    text(docStr(R.string.doc_for_bill) + ": {{for_bill}}")
                    text(docStr(R.string.doc_bill_date) + ": {{bill_date}}")
                    text(docStr(R.string.doc_paid_by) + ": {{paid_by}}")
                    divider(ElementShape.DASHED_BOX)
                    text(docStr(R.string.doc_bill_total) + "||{{bill_total}}")
                    text("{{paid_before_label}}||{{paid_before}}")
                    text(docStr(R.string.doc_due_before) + "||{{due_before}}")
                    text(docStr(R.string.doc_received_now) + "||{{received_now}}", style = BillFontStyle.BOLD)
                    text(docStr(R.string.doc_balance_due) + "||{{balance_due}}")
                }

                else -> { // money in
                    text(docStr(R.string.received_from) + ": {{received_from}}")
                    text(docStr(R.string.phone) + ": {{received_phone}}")
                    text(docStr(R.string.doc_for) + ": {{reason}}")
                    text(docStr(R.string.doc_paid_by) + ": {{paid_by}}")
                    divider(ElementShape.DASHED_BOX)
                    text(docStr(R.string.amount_received) + "||{{amount_received}}", style = BillFontStyle.BOLD)
                }
            }
            // Both hide themselves when the payment had no charge.
            text("{{charge_label}}||{{charge}}")
            text(docStr(R.string.total_paid) + "||{{total_paid}}", style = BillFontStyle.BOLD)
            divider()
            text(docStr(R.string.doc_received_in_words, "{{total_in_words}}"), 20f)
            // Money still owed stands out; a settled one is plainly marked.
            text("{{status}}", 24f, BillFontStyle.BOLD, BillAlign.CENTER, inverted = true, showWhen = ShowWhen.DUE)
            text("** {{status}} **", 24f, BillFontStyle.BOLD, BillAlign.CENTER, showWhen = ShowWhen.PAID)
            text(docStr(R.string.mr_note_line, "{{note}}"))
            gap(48f)
            text(docStr(R.string.doc_received_by_label) + " ________________")
            gap(8f)
            text("{{footer}}", align = BillAlign.CENTER)
        }

        return ReceiptRenderer(DocData.sample(context, kind, null, BillData.loadLogo(context)))
            .normalize(ReceiptTemplate(paperWidthMm = paperWidthMm, elements = elements))
    }
}
