package com.openpos.app.receipt

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class ElementType { LOGO, TEXT, DYNAMIC_FIELD, ITEMS_TABLE, DIVIDER, QR_CODE }

@Serializable
enum class ElementShape { NONE, RECTANGLE, ROUNDED_RECT, PILL, CIRCLE, DASHED_BOX }

@Serializable
enum class BillFontStyle { NORMAL, BOLD, ITALIC, BOLD_ITALIC, MONOSPACE }

@Serializable
enum class BillAlign { LEFT, CENTER, RIGHT }

/**
 * One block on the bill. Positions and sizes are in template units (dp on the
 * designer canvas), and one unit prints as one printer dot.
 */
@Serializable
data class BillElement(
    val id: String = UUID.randomUUID().toString(),
    val type: ElementType,
    /** Text with optional {{placeholders}}; unused by the logo, items table and divider. */
    val content: String = "",
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fontSize: Float = 22f,
    val fontStyle: BillFontStyle = BillFontStyle.NORMAL,
    val textAlign: BillAlign = BillAlign.LEFT,
    val shape: ElementShape = ElementShape.NONE,
    /** Outline width of the shape, or thickness of a divider. */
    val borderWidth: Float = 2f,
    val invertedColors: Boolean = false
)

@Serializable
data class ReceiptTemplate(
    val paperWidthMm: Int = 58,
    val canvasHeightDp: Float = 0f,
    val elements: List<BillElement> = emptyList()
) {
    /** Canvas width in template units, which is also the printer's dot width. */
    val widthDp: Float get() = widthFor(paperWidthMm)

    /** The same design on another paper width: blocks move and stretch sideways. */
    fun resizedTo(mm: Int): ReceiptTemplate {
        val ratio = widthFor(mm) / widthDp
        if (ratio == 1f) return copy(paperWidthMm = mm)
        return copy(
            paperWidthMm = mm,
            elements = elements.map { e ->
                if (e.type == ElementType.LOGO || e.type == ElementType.QR_CODE) {
                    // Pictures keep their size and stay at the same relative place.
                    val x = (e.x + e.width / 2) * ratio - e.width / 2
                    e.copy(x = x.coerceIn(0f, (widthFor(mm) - e.width).coerceAtLeast(0f)))
                } else {
                    e.copy(x = e.x * ratio, width = e.width * ratio)
                }
            }
        )
    }

    fun toJson(): String = json.encodeToString(this)

    companion object {
        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        fun widthFor(mm: Int): Float = if (mm >= 80) 576f else 384f

        /** Null if [text] isn't a readable template. */
        fun fromJson(text: String): ReceiptTemplate? =
            runCatching { json.decodeFromString<ReceiptTemplate>(text) }.getOrNull()
    }
}
