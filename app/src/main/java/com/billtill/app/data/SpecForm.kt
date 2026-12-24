package com.billtill.app.data

import com.billtill.app.util.latinDigits
import com.billtill.app.util.qtyText
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The weight and size fields of the product edit screen, as typed. */
@Serializable
data class SpecForm(
    val shape: String = Shape.SHEET.name,
    val material: String = Material.MS.name,
    val thickness: String = "",
    val width: String = "",
    val height: String = "",
    val length: String = "",
    val ownKg: String = "",
    val ownKgPer: String = WeightPer.PIECE.name,
    val sizes: String = "",
    val widthUnit: String = LengthUnit.FT.name,
    val lengthUnit: String = LengthUnit.FT.name
) {
    private val widthIn get() = lengthUnitOf(widthUnit)
    private val lengthIn get() = lengthUnitOf(lengthUnit)

    private val isEmpty: Boolean
        get() = listOf(thickness, width, height, length, ownKg, sizes).all { it.isBlank() }

    /** False if a filled-in field isn't a number or a length above zero. */
    val valid: Boolean
        get() {
            fun number(text: String) =
                text.isBlank() || (text.trim().latinDigits().toDoubleOrNull()?.let { it > 0 && it.isFinite() } == true)
            fun size(text: String, unit: LengthUnit) =
                text.isBlank() || parseLengthMm(text.latinDigits(), unit) != null
            return number(thickness) && number(ownKg) && size(width, widthIn) &&
                size(height, widthIn) && size(length, lengthIn)
        }

    /** What gets saved on the product, or null when nothing is filled in. */
    fun toJson(): String? {
        if (isEmpty) return null
        fun size(text: String, unit: LengthUnit) =
            if (text.isBlank()) null else parseLengthMm(text.latinDigits(), unit)
        return SpecCodec.encode(
            ProductSpec(
                shape = shape,
                material = material,
                thicknessMm = thickness.trim().latinDigits().toDoubleOrNull()?.takeIf { it.isFinite() },
                widthMm = size(width, widthIn),
                heightMm = size(height, widthIn),
                lengthMm = size(length, lengthIn),
                ownKg = ownKg.trim().latinDigits().toDoubleOrNull()?.takeIf { it.isFinite() },
                ownKgPer = ownKgPer,
                sizes = sizes.trim().latinDigits(),
                widthUnit = widthUnit,
                lengthUnit = lengthUnit
            )
        )
    }

    fun encode(): String = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): SpecForm =
            if (text.isBlank()) SpecForm() else json.decodeFromString<SpecForm>(text)

        /** The fields filled with a saved product's details. */
        fun of(specJson: String?): SpecForm {
            val spec = SpecCodec.decode(specJson) ?: return SpecForm()
            val widthIn = lengthUnitOf(spec.widthUnit)
            val lengthIn = lengthUnitOf(spec.lengthUnit)
            return SpecForm(
                shape = spec.shape,
                material = spec.material,
                thickness = spec.thicknessMm?.qtyText().orEmpty(),
                width = spec.widthMm?.let { (it / widthIn.mm).qtyText() }.orEmpty(),
                height = spec.heightMm?.let { (it / widthIn.mm).qtyText() }.orEmpty(),
                length = spec.lengthMm?.let { (it / lengthIn.mm).qtyText() }.orEmpty(),
                ownKg = spec.ownKg?.qtyText().orEmpty(),
                ownKgPer = spec.ownKgPer,
                sizes = spec.sizes,
                widthUnit = spec.widthUnit,
                lengthUnit = spec.lengthUnit
            )
        }
    }
}

fun lengthUnitOf(name: String): LengthUnit =
    LengthUnit.values().firstOrNull { it.name == name } ?: LengthUnit.FT
