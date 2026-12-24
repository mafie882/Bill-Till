package com.billtill.app.receipt

/** Pure geometry: closing gaps and pushing blocks down. No Android types. */
object BillLayout {
    /** Blocks overlapping by no more than this still count as one above the other. */
    private const val TOLERANCE = 4f

    /** Blank space under a removed block that goes away with it. */
    private const val MAX_GAP = 12f
    private const val SPACING = 4f
    private const val BOTTOM_MARGIN = 8f

    fun height(elements: List<BillElement>): Float =
        (elements.maxOfOrNull { it.y + it.height } ?: 0f) + BOTTOM_MARGIN

    /** Drops [removed] blocks and closes the blank bands they leave behind. */
    fun collapse(elements: List<BillElement>, removed: Set<String>): List<BillElement> {
        val (gone, kept) = elements.partition { it.id in removed }
        if (gone.isEmpty()) return kept
        val dead = gone.flatMap { g ->
            val bottom = g.y + g.height
            val next = elements.map { it.y }.filter { it >= bottom }.minOrNull() ?: bottom
            var bands = listOf(g.y to minOf(next, bottom + MAX_GAP))
            // A band another block still occupies stays.
            for (k in kept) bands = bands.flatMap { (from, to) ->
                listOf(from to minOf(to, k.y), maxOf(from, k.y + k.height) to to)
                    .filter { it.second > it.first }
                    .distinct()
            }
            bands
        }.sortedBy { it.first }

        val merged = mutableListOf<Pair<Float, Float>>()
        for (band in dead) {
            val last = merged.lastOrNull()
            if (last != null && band.first <= last.second) {
                merged[merged.lastIndex] = last.first to maxOf(last.second, band.second)
            } else merged += band
        }
        return kept.map { e ->
            var shift = 0f
            for ((from, to) in merged) shift += (minOf(to, e.y) - from).coerceAtLeast(0f)
            e.copy(y = e.y - shift)
        }
    }

    /**
     * Gives each block the height [heightOf] says it needs and moves the ones
     * under it down (or up, after a shorter items table), keeping the designed
     * gaps so nothing overlaps.
     */
    fun flow(elements: List<BillElement>, heightOf: (BillElement) -> Float): List<BillElement> {
        val done = mutableListOf<Pair<BillElement, BillElement>>() // designed to placed
        for (e in elements.sortedWith(compareBy({ it.y }, { it.x }))) {
            val above = done.filter { (o, _) -> isAbove(o, e) }
            val nearest = above.filter { (o, _) -> above.none { (q, _) -> isAbove(o, q) } }
            var y = nearest.maxOfOrNull { (o, p) -> p.y + p.height + (e.y - (o.y + o.height)) } ?: e.y
            // A block that starts inside one which grew is pushed clear of it.
            for ((o, p) in done) {
                val sideways = o.x < e.x + e.width && e.x < o.x + o.width
                if (sideways && p.height > o.height && !isAbove(o, e)) y = maxOf(y, p.y + p.height)
            }
            done += e to e.copy(y = y.coerceAtLeast(0f), height = heightOf(e))
        }
        val placed = done.associate { (_, p) -> p.id to p }
        return elements.map { placed.getValue(it.id) } // keep drawing order
    }

    /** Adds [element] under [after] (or at the end), moving what is below down to make room. */
    fun insert(elements: List<BillElement>, element: BillElement, after: BillElement?): List<BillElement> {
        if (after == null) return elements + element.copy(y = height(elements) - BOTTOM_MARGIN + SPACING)
        val bottom = after.y + after.height
        return elements.map {
            if (it.id != after.id && it.y >= bottom - TOLERANCE) it.copy(y = it.y + element.height + SPACING) else it
        } + element.copy(y = bottom + SPACING)
    }

    private fun isAbove(a: BillElement, b: BillElement): Boolean =
        a.y < b.y && a.y + a.height <= b.y + TOLERANCE
}
