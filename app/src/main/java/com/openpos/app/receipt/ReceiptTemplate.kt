package com.openpos.app.receipt

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class ElementType { LOGO, TEXT, DYNAMIC_FIELD, ITEMS_TABLE, DIVIDER, QR_CODE, BARCODE, SPACER }

@Serializable
enum class ElementShape { NONE, RECTANGLE, ROUNDED_RECT, PILL, CIRCLE, DASHED_BOX }

@Serializable
enum class BillFontStyle { NORMAL, BOLD, ITALIC, BOLD_ITALIC, MONOSPACE }

@Serializable
enum class BillAlign { LEFT, CENTER, RIGHT }

/** The typeface family of a text block (the style, bold or italic, is separate). */
@Serializable
enum class BillFontFamily { DEFAULT, SERIF, CONDENSED, CURSIVE }

/** Where a text sits inside a block that is taller than it needs. */
@Serializable
enum class BillVAlign { TOP, MIDDLE, BOTTOM }

/** A change of letter case applied when the bill is printed; the typed text is kept. */
@Serializable
enum class TextCase { AS_TYPED, UPPER, LOWER, TITLE }

/** How a divider is drawn. A divider saved as a dashed box (older designs) still counts as dashed. */
@Serializable
enum class LineStyle { SOLID, DASHED, DOTTED, DOUBLE, CUT }

/** A condition a block can wait for: it only prints on bills where it holds. */
@Serializable
enum class ShowWhen { ALWAYS, PAID, DUE, HAS_DISCOUNT, HAS_REFUND, HAS_CUSTOMER, VOIDED }

/** [LIST] is the original: name on one line, quantity and price under it. */
@Serializable
enum class TableLayout { LIST, COLUMNS }

/**
 * One block on the bill. Positions and sizes are in template units (dp on the
 * designer canvas), and one unit prints as one printer dot.
 *
 * Every field after [invertedColors] was added later and has a default that
 * prints as before, so a design saved by an older version loads unchanged.
 */
@Serializable
data class BillElement(
    val id: String = UUID.randomUUID().toString(),
    val type: ElementType,
    /** Text with optional {{placeholders}}; unused by the logo, items table, divider and spacer. */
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
    val invertedColors: Boolean = false,
    val fontFamily: BillFontFamily = BillFontFamily.DEFAULT,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    /** Extra space between letters, as a fraction of the text size (0 = none). */
    val letterSpacing: Float = 0f,
    /** Line height as a multiple of normal (1 = normal). */
    val lineSpacing: Float = 1f,
    val textCase: TextCase = TextCase.AS_TYPED,
    val verticalAlign: BillVAlign = BillVAlign.MIDDLE,
    val lineStyle: LineStyle = LineStyle.SOLID,
    val showWhen: ShowWhen = ShowWhen.ALWAYS,
    /** A locked block can't be dragged, resized or nudged by accident. It still follows the layout. */
    val locked: Boolean = false,
    val tableLayout: TableLayout = TableLayout.LIST,
    val serialNumbers: Boolean = false,
    val tableHeader: Boolean = true,
    /** A barcode's text under the bars. */
    val caption: Boolean = true
) {
    val isText: Boolean get() = type == ElementType.TEXT || type == ElementType.DYNAMIC_FIELD

    /** The line a divider is drawn with, whichever way it was set. */
    val lineKind: LineStyle get() = if (shape == ElementShape.DASHED_BOX) LineStyle.DASHED else lineStyle
}

@Serializable
data class ReceiptTemplate(
    val paperWidthMm: Int = 58,
    val canvasHeightDp: Float = 0f,
    val elements: List<BillElement> = emptyList(),
    /** A border around the whole bill. */
    val pageFrame: Boolean = false,
    /** Blank paper added after the bill, so the printer feeds it past the tear bar. */
    val feedMm: Int = 0
) {
    /** Canvas width in template units, which is also the printer's dot width. */
    val widthDp: Float get() = widthFor(paperWidthMm)

    /** The height printed: the bill plus the extra feed (8 dots to the millimetre). */
    val printHeightDp: Float get() = canvasHeightDp + feedMm * DOTS_PER_MM

    /** The same design on another paper width: blocks move and stretch sideways. */
    fun resizedTo(mm: Int): ReceiptTemplate {
        val ratio = widthFor(mm) / widthDp
        if (ratio == 1f) return copy(paperWidthMm = mm)
        val paper = widthFor(mm)
        return copy(
            paperWidthMm = mm,
            elements = elements.map { e ->
                if (e.type == ElementType.LOGO || e.type == ElementType.QR_CODE || e.type == ElementType.BARCODE) {
                    // Pictures keep their size and stay at the same relative place, unless they
                    // would no longer fit: a full-width barcode from 80 mm paper is brought in
                    // to the side margins on 58 mm, or its right end would be cut off.
                    val width = e.width.coerceAtMost((paper - 2 * SIDE_MARGIN).coerceAtLeast(8f))
                    val x = (e.x + e.width / 2) * ratio - width / 2
                    e.copy(x = x.coerceIn(0f, (paper - width).coerceAtLeast(0f)), width = width)
                } else {
                    e.copy(x = e.x * ratio, width = e.width * ratio)
                }
            }
        )
    }

    /**
     * A copy that is safe to lay out and print even if it came from a file
     * somebody else made: sizes within sane limits, no more blocks than a bill
     * could need, no two blocks with one id. A design made in the designer
     * comes out unchanged.
     */
    fun sanitized(): ReceiptTemplate {
        val paper = widthDp
        fun Float.within(min: Float, max: Float) = if (isNaN()) min else coerceIn(min, max)
        val seen = HashSet<String>()
        val clean = elements.take(MAX_ELEMENTS).map { e ->
            val w = e.width.within(8f, paper)
            e.copy(
                id = if (e.id.isNotBlank() && seen.add(e.id)) e.id else UUID.randomUUID().toString(),
                content = e.content.take(MAX_CONTENT),
                x = e.x.within(0f, paper - w),
                y = e.y.within(0f, MAX_Y),
                width = w,
                height = e.height.within(4f, MAX_HEIGHT),
                fontSize = e.fontSize.within(8f, 96f),
                borderWidth = e.borderWidth.within(0f, 8f),
                letterSpacing = e.letterSpacing.within(0f, 0.5f),
                lineSpacing = e.lineSpacing.within(0.8f, 3f)
            )
        }
        return copy(elements = clean, feedMm = feedMm.coerceIn(0, MAX_FEED_MM), canvasHeightDp = 0f)
    }

    fun toJson(): String = json.encodeToString(this)

    companion object {
        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true; coerceInputValues = true }

        const val MAX_ELEMENTS = 150
        const val MAX_CONTENT = 2000
        const val MAX_FEED_MM = 40
        private const val MAX_Y = 6000f
        private const val MAX_HEIGHT = 1500f
        private const val DOTS_PER_MM = 8f

        /** The side margin the ready-made layouts and new blocks start from. */
        const val SIDE_MARGIN = 8f

        fun widthFor(mm: Int): Float = if (mm >= 80) 576f else 384f

        /** Null if [text] isn't a readable template. */
        fun fromJson(text: String): ReceiptTemplate? =
            runCatching { json.decodeFromString<ReceiptTemplate>(text) }.getOrNull()
    }
}
