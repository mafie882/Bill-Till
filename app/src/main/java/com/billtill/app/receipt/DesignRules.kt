package com.billtill.app.receipt

/** Plain-Kotlin rules of the bill designer. No Android types, so they are unit-tested. */

object TextTools {
    /** [text] in the letter case [mode] asks for. */
    fun applyCase(text: String, mode: TextCase): String = when (mode) {
        TextCase.AS_TYPED -> text
        TextCase.UPPER -> text.uppercase()
        TextCase.LOWER -> text.lowercase()
        TextCase.TITLE -> title(text)
    }

    /** "rice & dal-mix" becomes "Rice & Dal-Mix"; "1st" and "A4" keep their digits in place. */
    private fun title(text: String): String {
        val out = StringBuilder(text.length)
        var wordStart = true
        for (c in text) {
            when {
                c.isLetter() -> {
                    out.append(if (wordStart) c.uppercaseChar() else c.lowercaseChar())
                    wordStart = false
                }
                // A word that starts with a digit stays as typed ("1st").
                c.isDigit() -> { out.append(c); wordStart = false }
                // Apostrophes stay inside a word ("don't").
                c == '\'' || c == '\u2019' -> out.append(c)
                else -> { out.append(c); wordStart = true }
            }
        }
        return out.toString()
    }
}

object ColumnFit {
    /** The item name keeps at least this share of the items table's width. */
    private const val NAME_SHARE = 0.25f

    /** Figures are never printed smaller than this share of the table's text size. */
    private const val MIN_SCALE = 0.7f

    /** Room for rounding each of the three figure columns up to whole dots. */
    private const val ROUNDING = 6f

    /**
     * How much to shrink the quantity, price and amount columns, [figures] dots wide at full
     * size, so the name keeps its share of a table [width] wide. [fixed] is what the item numbers
     * and the gaps take. 1 means full size; null means they can't fit and the table prints as a list.
     */
    fun figureScale(width: Float, fixed: Float, figures: Float): Float? {
        val room = width * (1 - NAME_SHARE) - fixed - ROUNDING
        if (figures <= room) return 1f
        val scale = room / figures
        return if (scale >= MIN_SCALE) scale else null
    }
}

object BlockOrder {
    /**
     * Swaps [id] with the block above it ([direction] below zero) or under it
     * (above zero), by their order down the bill. The two trade places; the
     * gap between them stays, and nothing else moves. Returns [elements]
     * unchanged when there is no neighbour that way.
     */
    fun move(elements: List<BillElement>, id: String, direction: Int): List<BillElement> {
        if (direction == 0) return elements
        val order = elements.sortedWith(compareBy({ it.y }, { it.x }))
        val i = order.indexOfFirst { it.id == id }
        val j = i + if (direction < 0) -1 else 1
        if (i < 0 || j !in order.indices) return elements

        val mover = order[i]
        val other = order[j]
        // Before the swap, whichever of the two is higher up the bill.
        val oldUpper = if (direction < 0) other else mover
        val oldLower = if (direction < 0) mover else other
        val top = oldUpper.y
        val gap = (oldLower.y - (oldUpper.y + oldUpper.height)).coerceAtLeast(0f)
        // After it, the mover is above the other when it moved up.
        val newUpper = if (direction < 0) mover else other
        val newLower = if (direction < 0) other else mover
        return elements.map {
            when (it.id) {
                newUpper.id -> it.copy(y = top)
                newLower.id -> it.copy(y = top + newUpper.height + gap)
                else -> it
            }
        }
    }
}

object BlockStyles {
    /**
     * [target] with the look of [source]: the text style (size, weight, typeface, alignment,
     * spacing, letter case), the outline and the inverted colours, or a divider's line.
     * Its place, size, text, conditions and lock stay as they were. Only the parts both
     * blocks have are copied, so a text style never lands on a divider or the logo.
     */
    fun apply(source: BillElement, target: BillElement): BillElement {
        fun hasText(e: BillElement) = e.isText || e.type == ElementType.ITEMS_TABLE
        fun hasBox(e: BillElement) =
            e.type != ElementType.DIVIDER && e.type != ElementType.SPACER && e.type != ElementType.LOGO

        var out = target
        if (hasText(source) && hasText(target)) {
            out = out.copy(
                fontSize = source.fontSize,
                fontStyle = source.fontStyle,
                fontFamily = source.fontFamily,
                textAlign = source.textAlign,
                underline = source.underline,
                strikethrough = source.strikethrough,
                letterSpacing = source.letterSpacing,
                lineSpacing = source.lineSpacing,
                textCase = source.textCase,
                letterWidth = source.letterWidth,
                extraDark = source.extraDark
            )
            if (source.isText && target.isText) out = out.copy(verticalAlign = source.verticalAlign)
        }
        if (hasBox(source) && hasBox(target)) {
            // A round outline would cut through a tall list of items.
            val round = source.shape == ElementShape.PILL || source.shape == ElementShape.CIRCLE
            val shape = if (target.type == ElementType.ITEMS_TABLE && round) ElementShape.ROUNDED_RECT else source.shape
            out = out.copy(shape = shape, borderWidth = source.borderWidth, invertedColors = source.invertedColors)
        }
        if (source.type == ElementType.DIVIDER && target.type == ElementType.DIVIDER) {
            out = out.copy(lineStyle = source.lineKind, shape = ElementShape.NONE, borderWidth = source.borderWidth)
        }
        return out
    }
}

object BillRules {
    /** Which of the conditions in [ShowWhen] hold for a bill with these facts. */
    fun tags(
        voided: Boolean,
        paid: Boolean,
        hasDiscount: Boolean,
        hasRefund: Boolean,
        hasCustomer: Boolean
    ): Set<ShowWhen> = buildSet {
        add(ShowWhen.ALWAYS)
        when {
            voided -> add(ShowWhen.VOIDED)
            paid -> add(ShowWhen.PAID)
            else -> add(ShowWhen.DUE)
        }
        if (hasDiscount) add(ShowWhen.HAS_DISCOUNT)
        if (hasRefund) add(ShowWhen.HAS_REFUND)
        if (hasCustomer) add(ShowWhen.HAS_CUSTOMER)
    }

    /** A block with no condition always shows; otherwise the bill must meet it. */
    fun shows(condition: ShowWhen, tags: Set<ShowWhen>): Boolean =
        condition == ShowWhen.ALWAYS || condition in tags
}

/**
 * The block with [family] picked as its typeface. Monospace (a *Font* choice)
 * draws its own letters whatever the typeface is, so picking a typeface leaves it.
 */
fun BillElement.withFamily(family: BillFontFamily): BillElement = copy(
    fontFamily = family,
    fontStyle = if (fontStyle == BillFontStyle.MONOSPACE) BillFontStyle.NORMAL else fontStyle
)
