package com.billtill.app.data

import kotlin.math.PI
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/*
 * A product's weight and size details, and the weight worked out from them.
 * Plain Kotlin on purpose, so it is unit-tested.
 */

const val METRES_PER_FOOT = 0.3048

/** A unit a length is typed in. */
enum class LengthUnit(val mm: Double, val label: String) {
    FT(304.8, "ft"), IN(25.4, "in"), MM(1.0, "mm"), M(1000.0, "m")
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
