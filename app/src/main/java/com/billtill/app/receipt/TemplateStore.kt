package com.billtill.app.receipt

import com.billtill.app.i18n.docStr
import com.billtill.app.R
import android.content.Context
import com.billtill.app.data.SettingsPrefs
import kotlin.math.ceil

/**
 * The saved bill design. It lives in SettingsPrefs, so backups carry it.
 * Until the owner saves one, the default is built from the bill settings.
 */
object TemplateStore {

    /** The saved design of [kind] on the printer's paper, or its default. */
    fun load(context: Context, kind: DocKind = DocKind.SALE_BILL): ReceiptTemplate {
        val mm = SettingsPrefs.paperWidthMm(context)
        // Sanitized like a design from My designs or a file: a restored backup can hold anything.
        return stored(context, kind)?.let(ReceiptTemplate::fromJson)?.sanitized()?.resizedTo(mm)
            ?: default(context, mm, kind)
    }

    fun save(context: Context, template: ReceiptTemplate, kind: DocKind = DocKind.SALE_BILL) =
        setStored(context, kind, template.toJson())

    private fun stored(context: Context, kind: DocKind): String? {
        val key = kind.settingKey ?: return SettingsPrefs.receiptTemplate(context)
        return SettingsPrefs.docTemplate(context, key)
    }

    private fun setStored(context: Context, kind: DocKind, json: String?) {
        val key = kind.settingKey
        if (key == null) SettingsPrefs.setReceiptTemplate(context, json) else SettingsPrefs.setDocTemplate(context, key, json)
    }

    /** The designs saved under a name ("My designs"), newest first. */
    fun savedDesigns(context: Context): List<SavedDesign> =
        DesignLibrary.decode(SettingsPrefs.savedDesigns(context))

    fun setSavedDesigns(context: Context, list: List<SavedDesign>) =
        SettingsPrefs.setSavedDesigns(context, if (list.isEmpty()) null else DesignLibrary.encode(list))

    /** Forgets the saved design and returns the default, on [paperWidthMm] paper (the saved width if not given). */
    fun reset(context: Context, paperWidthMm: Int? = null, kind: DocKind = DocKind.SALE_BILL): ReceiptTemplate {
        setStored(context, kind, null)
        return paperWidthMm?.let { default(context, it, kind) } ?: load(context, kind)
    }

    /**
     * The starting layout. Every block is always present; what is switched off
     * or empty is hidden when printing. The saved field order and text size of
     * the old bill settings carry over.
     */
    fun default(context: Context, paperWidthMm: Int, kind: DocKind = DocKind.SALE_BILL): ReceiptTemplate {
        if (kind != DocKind.SALE_BILL) return DocDefaults.build(context, kind, paperWidthMm)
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
            elements += element
            y += element.height + 4f
        }

        fun text(
            content: String,
            size: Float = 22f,
            style: BillFontStyle = BillFontStyle.NORMAL,
            align: BillAlign = BillAlign.LEFT,
            inverted: Boolean = false
        ) = add(
            BillElement(
                type = if ("{{" in content) ElementType.DYNAMIC_FIELD else ElementType.TEXT,
                content = content, x = 8f, y = y, width = full,
                height = ceil(size * scale * 1.3f) + 4f, fontSize = size * scale,
                fontStyle = style, textAlign = align, invertedColors = inverted
            )
        )

        fun divider(shape: ElementShape = ElementShape.NONE) =
            add(BillElement(type = ElementType.DIVIDER, x = 8f, y = y, width = full, height = 10f, shape = shape))

        add(BillElement(type = ElementType.LOGO, x = (paper - 128f) / 2, y = y, width = 128f, height = 96f))
        text("{{shop_name}}", 30f, BillFontStyle.BOLD, BillAlign.CENTER)
        order.forEach {
            if (it == "ADDRESS") text("{{address}}", 20f, align = BillAlign.CENTER)
            if (it == "PHONE") text("{{phone}}", 20f, align = BillAlign.CENTER)
        }
        divider()
        text(docStr(R.string.doc_invoice_line, "{{invoice_no}}"))
        text("{{date}}", 20f)
        order.forEach {
            if (it == "CUSTOMER") text(docStr(R.string.mr_customer_line, "{{customer_name}}"))
            if (it == "STAFF") text(docStr(R.string.doc_served_by, "{{staff_name}}"), 20f)
        }
        divider(ElementShape.DASHED_BOX)
        add(
            BillElement(
                type = ElementType.ITEMS_TABLE, x = 8f, y = y, width = full, height = 100f,
                fontSize = 22f * scale
            )
        )
        divider()
        text(docStr(R.string.doc_total_caps) + "||{{grand_total}}", 30f, BillFontStyle.BOLD)
        text("({{total_in_words}})", 18f, BillFontStyle.ITALIC)
        text("{{payments}}", 20f)
        text(docStr(R.string.change) + "||{{change}}", 20f)
        text(docStr(R.string.refunded) + "||{{refunded}}", 20f)
        text(docStr(R.string.doc_due) + "||{{due_amount}}", 28f, BillFontStyle.BOLD, inverted = true)
        text("{{payment_status}}", 24f, BillFontStyle.BOLD, BillAlign.CENTER)
        y += 8f
        text("{{footer}}", align = BillAlign.CENTER)

        return ReceiptRenderer(BillData.sample(context))
            .normalize(ReceiptTemplate(paperWidthMm = paperWidthMm, elements = elements))
    }
}
