package com.billtill.app.data

/** Units that are counted one at a time. Anything else (kg, ft, m, sqft, a custom one) is measured. */
private val COUNTED_UNITS = setOf("pcs", "pc", "piece", "pieces", "box", "dozen", "pack", "sheet", "পিস", "টি")

/** Whether the Sell screen should ask how much, rather than add one. */
fun isSoldByMeasure(unit: String): Boolean {
    val name = unit.trim().lowercase()
    return name.isNotEmpty() && name !in COUNTED_UNITS
}
