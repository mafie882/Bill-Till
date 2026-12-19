package com.openpos.app.receipt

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
