package com.billtill.app.ui.receipt

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.receipt.BillAlign
import com.billtill.app.receipt.BillFontFamily
import com.billtill.app.receipt.LetterWidth
import com.billtill.app.receipt.BillFontStyle
import com.billtill.app.receipt.BillVAlign
import com.billtill.app.receipt.ElementShape
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.LineStyle
import com.billtill.app.receipt.ShowWhen
import com.billtill.app.receipt.TableLayout
import com.billtill.app.receipt.TextCase

/** The words the designer's chips and sheets show for each choice. Read them while drawing, never keep them. */

internal fun ElementType.label() = str(
    when (this) {
        ElementType.LOGO -> R.string.logo
        ElementType.TEXT -> R.string.el_text
        ElementType.DYNAMIC_FIELD -> R.string.el_dynamic_field
        ElementType.ITEMS_TABLE -> R.string.block_items
        ElementType.DIVIDER -> R.string.block_divider
        ElementType.QR_CODE -> R.string.block_qr
        ElementType.BARCODE -> R.string.block_barcode
        ElementType.SPACER -> R.string.block_spacer
    }
)

internal fun BillFontStyle.label() = str(
    when (this) {
        BillFontStyle.NORMAL -> R.string.font_normal
        BillFontStyle.BOLD -> R.string.font_bold
        BillFontStyle.ITALIC -> R.string.font_italic
        BillFontStyle.BOLD_ITALIC -> R.string.font_bold_italic
        BillFontStyle.MONOSPACE -> R.string.font_monospace
    }
)

internal fun BillAlign.label() = str(
    when (this) {
        BillAlign.LEFT -> R.string.align_left
        BillAlign.CENTER -> R.string.align_center
        BillAlign.RIGHT -> R.string.align_right
    }
)

internal fun ElementShape.label() = str(
    when (this) {
        ElementShape.NONE -> R.string.shape_none
        ElementShape.RECTANGLE -> R.string.shape_rectangle
        ElementShape.ROUNDED_RECT -> R.string.shape_rounded
        ElementShape.PILL -> R.string.shape_pill
        ElementShape.CIRCLE -> R.string.shape_circle
        ElementShape.DASHED_BOX -> R.string.shape_dashed
    }
)

internal fun BillFontFamily.label() = str(
    when (this) {
        BillFontFamily.DEFAULT -> R.string.family_default
        BillFontFamily.SERIF -> R.string.family_serif
        BillFontFamily.CONDENSED -> R.string.family_condensed
        BillFontFamily.CURSIVE -> R.string.family_cursive
        BillFontFamily.CASUAL -> R.string.family_casual
        BillFontFamily.TYPEWRITER -> R.string.family_typewriter
        BillFontFamily.SMALL_CAPS -> R.string.family_small_caps
        BillFontFamily.HEAVY -> R.string.family_heavy
    }
)

internal fun LetterWidth.label() = str(
    when (this) {
        LetterWidth.NARROW -> R.string.width_narrow
        LetterWidth.NORMAL -> R.string.width_normal
        LetterWidth.WIDE -> R.string.width_wide
    }
)

internal fun TextCase.label() = str(
    when (this) {
        TextCase.AS_TYPED -> R.string.case_as_typed
        TextCase.UPPER -> R.string.case_upper
        TextCase.LOWER -> R.string.case_lower
        TextCase.TITLE -> R.string.case_title
    }
)

internal fun BillVAlign.label() = str(
    when (this) {
        BillVAlign.TOP -> R.string.valign_top
        BillVAlign.MIDDLE -> R.string.valign_middle
        BillVAlign.BOTTOM -> R.string.valign_bottom
    }
)

internal fun LineStyle.label() = str(
    when (this) {
        LineStyle.SOLID -> R.string.ls_solid
        LineStyle.DASHED -> R.string.ls_dashed
        LineStyle.DOTTED -> R.string.ls_dotted
        LineStyle.DOUBLE -> R.string.ls_double
        LineStyle.CUT -> R.string.ls_cut
    }
)

internal fun ShowWhen.label() = str(
    when (this) {
        ShowWhen.ALWAYS -> R.string.when_always
        ShowWhen.PAID -> R.string.when_paid
        ShowWhen.DUE -> R.string.when_due
        ShowWhen.HAS_DISCOUNT -> R.string.when_discount
        ShowWhen.HAS_REFUND -> R.string.when_refund
        ShowWhen.HAS_CUSTOMER -> R.string.when_customer
        ShowWhen.VOIDED -> R.string.when_void
    }
)

internal fun TableLayout.label() = str(
    when (this) {
        TableLayout.LIST -> R.string.table_list
        TableLayout.COLUMNS -> R.string.table_columns
    }
)

/** The next choice of an enum, going round to the first after the last. */
internal inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }
