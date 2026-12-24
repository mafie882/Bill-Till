package com.billtill.app.ui.reports

import java.util.Calendar
import java.util.TimeZone

/** Longer charts than this are labelled with months ("Sep 2026") instead of days ("16 Dec"). */
internal const val MAX_DAYS_LABELLED_BY_DATE = 120

/** A date under the chart: the bar it belongs to, and where its text starts. */
internal data class DateLabel(val index: Int, val left: Float)

/** The bars that may carry a label: any of them, or on a long chart the first day of each month. */
internal fun dateLabelCandidates(
    dayStarts: List<Long>,
    timeZone: TimeZone = TimeZone.getDefault()
): List<Int> {
    if (dayStarts.size <= MAX_DAYS_LABELLED_BY_DATE) return dayStarts.indices.toList()
    val cal = Calendar.getInstance(timeZone)
    return dayStarts.indices.filter {
        cal.timeInMillis = dayStarts[it]
        cal.get(Calendar.DAY_OF_MONTH) == 1
    }
}

/**
 * Picks which of the [candidates] get their label drawn under a chart of [bars]
 * equal slots, [width] wide: every one if they fit, otherwise every second,
 * third… counting back from the last, so the newest is always dated. A label is
 * centred under its bar, pushed inwards where it would leave the chart, and
 * stays at least [gap] away from the next one.
 */
internal fun placeDateLabels(
    candidates: List<Int>,
    bars: Int,
    width: Float,
    gap: Float,
    labelWidth: (Int) -> Float
): List<DateLabel> {
    val slot = width / bars
    for (step in 1..candidates.size) {
        val placed = ArrayList<DateLabel>()
        var fits = true
        for (at in candidates.lastIndex downTo 0 step step) {
            val index = candidates[at]
            val w = labelWidth(index)
            val left = ((index + 0.5f) * slot - w / 2).coerceIn(0f, maxOf(0f, width - w))
            val next = placed.lastOrNull()
            if (next != null && left + w + gap > next.left) {
                fits = false
                break
            }
            placed.add(DateLabel(index, left))
        }
        if (fits) return placed.asReversed()
    }
    return emptyList()
}
