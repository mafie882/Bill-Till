package com.openpos.app.ui.quote

import com.openpos.app.R
import com.openpos.app.data.LengthUnit
import com.openpos.app.data.METRES_PER_FOOT
import com.openpos.app.data.Measure
import com.openpos.app.data.Priced
import com.openpos.app.data.ProductSpec
import com.openpos.app.data.QuoteAnswer
import com.openpos.app.data.Shape
import com.openpos.app.data.lengthUnitOf
import com.openpos.app.data.parseSizes
import com.openpos.app.data.pricePer
import com.openpos.app.data.ratesFor
import com.openpos.app.data.wholePieces
import com.openpos.app.i18n.docStr
import com.openpos.app.i18n.str
import com.openpos.app.util.Money
import java.math.BigDecimal
import java.math.RoundingMode

/** A figure with at most three decimals. */
internal fun Double.qtyShort(): String {
    val value = BigDecimal.valueOf(this).setScale(3, RoundingMode.HALF_UP)
    return if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()
}

/** The screen's words, or the bill's when the text goes to the customer. */
internal class Words(private val forCustomer: Boolean) {
    operator fun invoke(id: Int, vararg args: Any?): String =
        if (forCustomer) docStr(id, *args) else str(id, *args)
}

/**
 * The standing facts about a product: weights and prices per foot, metre and
 * sheet, for the size asked about, and the sheet sizes on offer.
 */
internal fun factLines(item: Priced, widthMm: Double?, lengthMm: Double?, words: Words): List<String> {
    val rates = ratesFor(item.spec, item.measure, widthMm, lengthMm)
    val lines = mutableListOf<String>()
    fun weight(measure: Measure, label: Int) {
        rates.convert(1.0, measure, Measure.KG)?.let { lines += words(label, it.qtyShort()) }
    }
    weight(Measure.FOOT, R.string.fact_weight_foot)
    weight(Measure.METRE, R.string.fact_weight_metre)
    weight(Measure.SQFT, R.string.fact_weight_sqft)
    weight(Measure.PIECE, R.string.fact_weight_piece)
    val feet = rates.convert(1.0, Measure.KG, Measure.FOOT)
    val metres = rates.convert(1.0, Measure.KG, Measure.METRE)
    if (feet != null && metres != null) lines += words(R.string.fact_length_kg, feet.qtyShort(), metres.qtyShort())

    fun price(measure: Measure, label: Int) {
        pricePer(item, measure)?.let { lines += words(label, Money.format(it)) }
    }
    price(Measure.KG, R.string.fact_price_kg)
    price(Measure.FOOT, R.string.fact_price_foot)
    price(Measure.METRE, R.string.fact_price_metre)
    price(Measure.SQFT, R.string.fact_price_sqft)
    price(Measure.PIECE, R.string.fact_price_piece)
    if (item.price > 0 && item.measure == Measure.OTHER) {
        lines += words(R.string.fact_price_unit, Money.format(item.price), item.unit)
    }
    return lines
}

/** Each other sheet size with its weight and price. */
internal fun sizeLines(item: Priced, words: Words): List<String> {
    val spec = item.spec ?: return emptyList()
    if (spec.shapeValue != Shape.SHEET) return emptyList()
    return parseSizes(spec.sizes).map { size ->
        val a = com.openpos.app.data.answer(
            item, com.openpos.app.data.Ask.Quantity(1.0, Measure.PIECE), size.widthMm, size.lengthMm
        )
        listOfNotNull(
            "${size.label} ft",
            a.kg?.let { words(R.string.kg_value, it.qtyShort()) },
            a.total?.let { Money.format(it) }
        ).joinToString(" · ")
    }
}

/** What the customer's question comes to. */
internal fun answerLines(item: Priced, a: QuoteAnswer, budget: Double?, words: Words): List<String> {
    val lines = mutableListOf<String>()
    a.kg?.let { lines += words(R.string.answer_weight, it.qtyShort()) }
    a.metres?.let { lines += words(R.string.answer_length, (it / METRES_PER_FOOT).qtyShort(), it.qtyShort()) }
    a.sqft?.let { lines += words(R.string.answer_area, it.qtyShort()) }
    a.pieces?.let { lines += words(R.string.answer_pieces, it.qtyShort()) }
    val total = a.total ?: return lines
    lines += if (item.taxPercent > 0) {
        words(R.string.answer_price_tax, Money.format(total), item.taxPercent.qtyShort())
    } else {
        words(R.string.answer_price, Money.format(total))
    }
    // For a sum of money: what it buys in whole sheets, and what is left over.
    val pieces = a.pieces
    if (budget != null && pieces != null && a.billQty != null) {
        val whole = wholePieces(pieces)
        if (whole >= 1) {
            val cost = total * (whole / pieces)
            lines += words(R.string.answer_whole_pieces, whole.toString(), Money.format(cost), Money.format(budget - cost))
        }
    }
    return lines
}

/** A sheet or section size in the units the product is described in, e.g. "8 ft × 4 ft × 1 mm". */
internal fun sizeText(spec: ProductSpec?, widthMm: Double?, lengthMm: Double?): String {
    if (spec == null) return ""
    val widthIn = lengthUnitOf(spec.widthUnit)
    val lengthIn = lengthUnitOf(spec.lengthUnit)
    fun show(mm: Double?, unit: LengthUnit) = mm?.let { "${(it / unit.mm).qtyShort()} ${unit.label}" }
    val thickness = spec.thicknessMm?.let { "${it.qtyShort()} mm" }
    val width = widthMm ?: spec.widthMm
    val length = show(lengthMm ?: spec.lengthMm, lengthIn)
    val parts = when (spec.shapeValue) {
        Shape.SHEET, Shape.FLAT -> listOf(length, show(width, widthIn), thickness)
        else -> listOf(show(width, widthIn), show(spec.heightMm, widthIn), thickness, length)
    }
    return parts.filterNotNull().joinToString(" × ")
}

/** The description printed under the line on a quotation or bill. */
internal fun lineNote(size: String, askedByPieces: Boolean, a: QuoteAnswer): String {
    val pieces = a.pieces
    val metres = a.metres
    return listOfNotNull(
        if (askedByPieces && pieces != null) docStr(R.string.note_pieces, pieces.qtyShort()) else null,
        if (!askedByPieces && metres != null) "${(metres / METRES_PER_FOOT).qtyShort()} ft" else null,
        size.ifBlank { null },
        a.kg?.let { "≈ " + docStr(R.string.kg_value, it.qtyShort()) }
    ).joinToString(", ")
}
