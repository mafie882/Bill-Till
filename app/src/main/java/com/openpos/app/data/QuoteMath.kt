package com.openpos.app.data

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.floor
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/*
 * The sums behind the Quote calculator: weight from size, size from weight,
 * and price either way. Plain Kotlin on purpose, so it is unit-tested.
 */

const val METRES_PER_FOOT = 0.3048
private const val SQM_PER_SQFT = METRES_PER_FOOT * METRES_PER_FOOT

/** A unit a length is typed in. */
enum class LengthUnit(val mm: Double, val label: String) {
    FT(304.8, "ft"), IN(25.4, "in"), MM(1.0, "mm"), M(1000.0, "m")
}

/** What a quantity counts. A product's price is per one of these (or per its own unit, [OTHER]). */
enum class Measure { KG, TON, METRE, FOOT, SQM, SQFT, PIECE, OTHER }

/** The measure a product's unit of sale stands for. */
fun measureOfUnit(unit: String): Measure = when (unit.trim().lowercase().replace(".", "")) {
    "kg", "kgs" -> Measure.KG
    "ton", "tons", "mt" -> Measure.TON
    "m", "metre", "meter" -> Measure.METRE
    "ft", "feet", "foot", "rft" -> Measure.FOOT
    "sqm" -> Measure.SQM
    "sqft", "sft" -> Measure.SQFT
    "pcs", "pc", "piece", "pieces", "sheet", "sheets" -> Measure.PIECE
    else -> Measure.OTHER
}

/** The cross-section of the goods, which with the material gives their weight. */
enum class Shape { SHEET, FLAT, ROUND_PIPE, BOX_PIPE, ANGLE, ROD, SQUARE_BAR, OTHER }

/** Densities in kg per cubic metre. */
enum class Material(val density: Double) {
    MS(7850.0), GI(7850.0), SS(7930.0), ALUMINIUM(2710.0), COPPER(8960.0), BRASS(8500.0)
}

/** What the shop's own weight figure is per. */
enum class WeightPer { METRE, FOOT, PIECE, SQFT }

/**
 * A product's weight and size details (Product.specJson). Lengths are in mm.
 * [widthMm] is the sheet or flat bar width, the pipe or rod diameter, or the
 * first side; [heightMm] is the second side of a box pipe or angle.
 */
@Serializable
data class ProductSpec(
    val shape: String = Shape.SHEET.name,
    val material: String = Material.MS.name,
    val thicknessMm: Double? = null,
    val widthMm: Double? = null,
    val heightMm: Double? = null,
    /** The length of one standard sheet or piece. */
    val lengthMm: Double? = null,
    /** The shop's own weight figure; it wins over the calculated one. */
    val ownKg: Double? = null,
    val ownKgPer: String = WeightPer.PIECE.name,
    /** Other sheet sizes on offer, in feet, like "8x4, 6x3". */
    val sizes: String = "",
    val widthUnit: String = LengthUnit.FT.name,
    val lengthUnit: String = LengthUnit.FT.name
) {
    val shapeValue: Shape get() = Shape.values().firstOrNull { it.name == shape } ?: Shape.OTHER
    val materialValue: Material get() = Material.values().firstOrNull { it.name == material } ?: Material.MS
}

object SpecCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(spec: ProductSpec): String = json.encodeToString(spec)

    fun decode(text: String?): ProductSpec? =
        if (text.isNullOrBlank()) null
        else try {
            json.decodeFromString<ProductSpec>(text)
        } catch (e: Exception) {
            null
        }
}

/** Sheet-metal gauge numbers and their thickness in mm. */
object Gauges {
    val numbers = (8..30).toList()

    private val swg = listOf(
        4.064, 3.658, 3.251, 2.946, 2.642, 2.337, 2.032, 1.829, 1.626, 1.422, 1.219, 1.016,
        0.914, 0.813, 0.711, 0.610, 0.559, 0.508, 0.457, 0.417, 0.376, 0.345, 0.315
    )
    private val bwg = listOf(
        4.191, 3.759, 3.404, 3.048, 2.769, 2.413, 2.108, 1.829, 1.651, 1.473, 1.245, 1.067,
        0.889, 0.813, 0.711, 0.635, 0.559, 0.508, 0.457, 0.406, 0.356, 0.330, 0.305
    )

    fun swgMm(gauge: Int): Double? = swg.getOrNull(gauge - numbers.first())
    fun bwgMm(gauge: Int): Double? = bwg.getOrNull(gauge - numbers.first())
}

/** A sheet size in mm. */
data class SheetSize(val lengthMm: Double, val widthMm: Double, val label: String)

private fun positive(value: Double?): Double? = value?.takeIf { it.isFinite() && it > 0.0 }

/**
 * A typed length in mm, or null if it isn't one. In feet, "8'6" and 8'6" mean
 * eight feet six inches. [text] must use the digits 0-9.
 */
fun parseLengthMm(text: String, unit: LengthUnit): Double? {
    val clean = text.trim()
    if (unit == LengthUnit.FT && (clean.contains('\'') || clean.contains('"'))) {
        val match = Regex("""^(?:([0-9]*\.?[0-9]+)\s*')?\s*(?:([0-9]*\.?[0-9]+)\s*"?)?$""")
            .find(clean) ?: return null
        val feet = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val inches = match.groupValues[2].toDoubleOrNull() ?: 0.0
        return positive(feet * LengthUnit.FT.mm + inches * LengthUnit.IN.mm)
    }
    return positive(clean.toDoubleOrNull())?.let { it * unit.mm }
}

/** "8x4, 6x3" (length x width in feet) as sizes; parts that aren't a size are left out. */
fun parseSizes(text: String): List<SheetSize> = text.split(',', ';', '\n').mapNotNull { part ->
    val sides = part.trim().split('x', 'X', '×', '*')
    if (sides.size != 2) return@mapNotNull null
    val length = parseLengthMm(sides[0], LengthUnit.FT) ?: return@mapNotNull null
    val width = parseLengthMm(sides[1], LengthUnit.FT) ?: return@mapNotNull null
    SheetSize(length, width, part.trim())
}

/** Kilograms in one metre worked out from the size, or null if the size isn't filled in. */
fun sizeKgPerMetre(spec: ProductSpec, widthMm: Double? = spec.widthMm): Double? {
    val t = positive(spec.thicknessMm)
    val w = positive(widthMm)
    val h = positive(spec.heightMm)
    val areaSqMm = when (spec.shapeValue) {
        Shape.SHEET, Shape.FLAT -> if (w != null && t != null) w * t else null
        Shape.ROUND_PIPE -> if (w != null && t != null && 2 * t < w) PI * (w - t) * t else null
        Shape.BOX_PIPE ->
            if (w != null && h != null && t != null && 2 * t < minOf(w, h)) {
                w * h - (w - 2 * t) * (h - 2 * t)
            } else null
        Shape.ANGLE -> if (w != null && h != null && t != null && t < minOf(w, h)) (w + h - t) * t else null
        Shape.ROD -> w?.let { PI * it * it / 4 }
        Shape.SQUARE_BAR -> w?.let { it * it }
        Shape.OTHER -> null
    } ?: return null
    return areaSqMm * spec.materialValue.density / 1_000_000.0
}

private val wideShapes = setOf(Shape.SHEET, Shape.FLAT)

/**
 * How much of each measure there is in the same amount of the goods (one metre
 * of them, or one piece when no length is known), so any of them converts into
 * any other. A measure that can't be known from the details is missing.
 */
class Rates(private val per: Map<Measure, Double>) {
    val measures: Set<Measure> get() = per.keys
    operator fun get(measure: Measure): Double? = per[measure]
    fun convert(amount: Double, from: Measure, to: Measure): Double? {
        val a = per[from] ?: return null
        val b = per[to] ?: return null
        return amount / a * b
    }
}

/**
 * The rates for a product sold per [priceMeasure]. [widthMm] and [lengthMm]
 * are the customer's own sheet or piece size; the product's are the default.
 * A different width only means something for sheets and flat bars.
 */
fun ratesFor(
    spec: ProductSpec?,
    priceMeasure: Measure,
    widthMm: Double? = null,
    lengthMm: Double? = null
): Rates {
    val per = LinkedHashMap<Measure, Double>()
    val wide = spec != null && spec.shapeValue in wideShapes
    val standardWidth = spec?.widthMm?.let { positive(it) }.takeIf { wide }
    val width = if (wide) positive(widthMm) ?: standardWidth else null
    val standardLength = positive(spec?.lengthMm)
    val length = positive(lengthMm) ?: standardLength
    // A weight figure per metre, foot or sheet is for the standard width.
    val widthFactor = if (width != null && standardWidth != null) width / standardWidth else 1.0

    val own = positive(spec?.ownKg)
    val ownPer = WeightPer.values().firstOrNull { it.name == spec?.ownKgPer } ?: WeightPer.PIECE
    val ownKgPerMetre = own?.let {
        when (ownPer) {
            WeightPer.METRE -> it * widthFactor
            WeightPer.FOOT -> it / METRES_PER_FOOT * widthFactor
            WeightPer.PIECE -> standardLength?.let { std -> it / (std / 1000) * widthFactor }
            WeightPer.SQFT -> width?.let { w -> it * (w / 1000) / SQM_PER_SQFT }
        }
    }
    val kgPerMetre = ownKgPerMetre ?: spec?.let { sizeKgPerMetre(it, width ?: it.widthMm) }

    val lengthKnown = kgPerMetre != null || length != null || width != null ||
        priceMeasure == Measure.METRE || priceMeasure == Measure.FOOT
    if (own != null && ownPer == WeightPer.PIECE && standardLength == null) {
        // A weight per piece with no piece length: only pieces and weight are known.
        per[Measure.PIECE] = 1.0
        per[Measure.KG] = own
        per[Measure.TON] = own / 1000
    } else if (lengthKnown) {
        per[Measure.METRE] = 1.0
        per[Measure.FOOT] = 1.0 / METRES_PER_FOOT
        if (kgPerMetre != null) {
            per[Measure.KG] = kgPerMetre
            per[Measure.TON] = kgPerMetre / 1000
        }
        if (width != null) {
            per[Measure.SQM] = width / 1000
            per[Measure.SQFT] = width / 1000 / SQM_PER_SQFT
        }
        if (length != null) per[Measure.PIECE] = 1000 / length
    }

    // The product can always be counted in the unit it is sold in.
    if (per[priceMeasure] == null) {
        when (priceMeasure) {
            Measure.KG -> { per[Measure.KG] = 1.0; per[Measure.TON] = 0.001 }
            Measure.TON -> { per[Measure.TON] = 1.0; per[Measure.KG] = 1000.0 }
            // Unconnected to any length: keep it apart from other measures.
            else -> if (per.isEmpty()) per[priceMeasure] = 1.0
        }
    }
    return Rates(per)
}

/** What the customer gave: a number of some measure, or a sum of money. */
sealed class Ask {
    data class Quantity(val amount: Double, val measure: Measure) : Ask()
    data class Money(val amount: Double) : Ask()
}

/** The product as sold: its details, price per unit and tax. */
data class Priced(
    val spec: ProductSpec?,
    val unit: String,
    val price: Double,
    val taxPercent: Double = 0.0
) {
    val measure: Measure get() = measureOfUnit(unit)
}

data class QuoteAnswer(
    val kg: Double? = null,
    val metres: Double? = null,
    val sqft: Double? = null,
    val pieces: Double? = null,
    /** The quantity to put on the bill, in the product's unit; null if it can't be worked out. */
    val billQty: Double? = null,
    val goods: Double? = null,
    val tax: Double? = null,
    /** True when a price for the standard size was scaled to the customer's size. */
    val proRata: Boolean = false
) {
    val total: Double? get() = goods?.let { it + (tax ?: 0.0) }
}

private const val QTY_PLACES = 4

private fun rounded(value: Double, mode: RoundingMode = RoundingMode.HALF_UP): Double =
    BigDecimal.valueOf(value).setScale(QTY_PLACES, mode).toDouble()

/**
 * Works out every figure for [ask]. Prices per metre, foot or piece are for the
 * product's standard size, so another width or length is charged in proportion;
 * prices per weight or area need no such step.
 */
fun answer(item: Priced, ask: Ask, widthMm: Double? = null, lengthMm: Double? = null): QuoteAnswer {
    val sold = item.measure
    val asked = ratesFor(item.spec, sold, widthMm, lengthMm)
    val standard = ratesFor(item.spec, sold)

    // Sold in a unit the details say nothing about ("box", or a piece of no
    // stated length): it can still be counted and bought for a sum of money.
    val unconnected = standard[sold] == null || standard.measures == setOf(sold)
    if (unconnected) {
        val qty = when {
            ask is Ask.Quantity && ask.measure == sold && ask.amount.isFinite() && ask.amount > 0 ->
                rounded(ask.amount)
            ask is Ask.Money && ask.amount.isFinite() && ask.amount > 0 && item.price > 0 ->
                rounded(ask.amount / (item.price * (1 + item.taxPercent / 100)), RoundingMode.DOWN)
            else -> null
        }
        if (qty != null) {
            val goods = if (item.price > 0) qty * item.price else null
            return QuoteAnswer(
                pieces = qty.takeIf { sold == Measure.PIECE },
                billQty = qty,
                goods = goods,
                tax = goods?.let { it * item.taxPercent / 100 }
            )
        }
    }

    // How many units to bill for one unit of [from] in the customer's size.
    fun billPerUnit(from: Measure): Double? {
        val byLength = sold == Measure.METRE || sold == Measure.FOOT || sold == Measure.PIECE
        val metres = asked.convert(1.0, from, Measure.METRE)
        if (!byLength || metres == null) return asked.convert(1.0, from, sold)
        val width = asked[Measure.SQM]
        val standardWidth = standard[Measure.SQM]
        val factor = if (width != null && standardWidth != null) width / standardWidth else 1.0
        return standard.convert(metres, Measure.METRE, sold)?.times(factor)
    }

    val anchor: Measure
    val amount: Double
    val billQty: Double?
    when (ask) {
        is Ask.Quantity -> {
            if (!ask.amount.isFinite() || ask.amount <= 0 || asked[ask.measure] == null) return QuoteAnswer()
            anchor = ask.measure
            amount = ask.amount
            billQty = billPerUnit(anchor)?.let { rounded(amount * it) }
        }
        is Ask.Money -> {
            val unitTotal = item.price * (1 + item.taxPercent / 100)
            if (!ask.amount.isFinite() || ask.amount <= 0 || unitTotal <= 0) return QuoteAnswer()
            // Rounded down, so the total never goes over the customer's money.
            val qty = rounded(ask.amount / unitTotal, RoundingMode.DOWN)
            billQty = qty
            // Back from billed units to the customer's size.
            anchor = listOf(Measure.METRE, sold, Measure.PIECE, Measure.KG).firstOrNull { billPerUnit(it) != null }
                ?: sold
            val per = billPerUnit(anchor) ?: return QuoteAnswer()
            amount = qty / per
        }
    }

    fun to(measure: Measure) = asked.convert(amount, anchor, measure)
    val goods = billQty?.let { if (item.price > 0) it * item.price else null }
    val standardEquivalent = asked.convert(amount, anchor, sold)
    return QuoteAnswer(
        kg = to(Measure.KG),
        metres = to(Measure.METRE),
        sqft = to(Measure.SQFT),
        pieces = to(Measure.PIECE),
        billQty = billQty,
        goods = goods,
        tax = goods?.let { it * item.taxPercent / 100 },
        proRata = billQty != null && standardEquivalent != null &&
            kotlin.math.abs(billQty - standardEquivalent) > 0.001
    )
}

/** The price of one [measure] of the standard size, or null if it can't be worked out. */
fun pricePer(item: Priced, measure: Measure): Double? {
    if (item.price <= 0) return null
    val units = ratesFor(item.spec, item.measure).convert(1.0, measure, item.measure) ?: return null
    return item.price * units
}

/** Whole pieces in [pieces], forgiving floating-point noise (2.9999999 is 3). */
fun wholePieces(pieces: Double): Long = floor(pieces + 1e-6).toLong()
