package com.billtill.app.util

import com.billtill.app.data.money
import com.billtill.app.data.parseAmount
import com.billtill.app.i18n.Lang
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Money {
    // Change this symbol if you want a different currency — there's no
    // region lock of any kind, it's just a display string.
    var symbol: String = "$"

    fun format(amount: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.US)
        nf.minimumFractionDigits = 2
        nf.maximumFractionDigits = 2
        return "$symbol${nf.format(money(amount))}"
    }
}

object DateFmt {
    private val cache = HashMap<Pair<String, Locale>, SimpleDateFormat>()

    // Month names follow the chosen language; digits stay 0-9 (see [com.billtill.app.i18n.Lang]).
    private fun format(pattern: String, locale: Locale, millis: Long): String =
        cache.getOrPut(pattern to locale) {
            SimpleDateFormat(pattern, locale).apply {
                numberFormat = NumberFormat.getIntegerInstance(Locale.US).apply { isGroupingUsed = false }
            }
        }.format(Date(millis))

    private const val DATE_TIME = "dd MMM yyyy, hh:mm a"
    private const val DATE = "dd MMM yyyy"
    private const val TIME = "hh:mm a"

    fun full(millis: Long): String = format(DATE_TIME, Lang.screenLocale, millis)
    fun day(millis: Long): String = format(DATE, Lang.screenLocale, millis)
    /** Short labels for under a chart: "16 Dec", or "Dec 2026" on a long one. */
    fun chartDay(millis: Long): String = format("d MMM", Lang.screenLocale, millis)
    fun chartMonth(millis: Long): String = format("MMM yyyy", Lang.screenLocale, millis)
    /** Day and time without the year, for short-lived things like held orders. */
    fun short(millis: Long): String = format("MMM d, h:mm a", Lang.screenLocale, millis)

    /** As [full] and [day], in the language of bills and receipts. */
    fun billFull(millis: Long): String = format(DATE_TIME, Lang.billLocale, millis)
    fun billDay(millis: Long): String = format(DATE, Lang.billLocale, millis)
    /** The time of day only, for a bill. */
    fun billTime(millis: Long): String = format(TIME, Lang.billLocale, millis)

    fun startOfDay(millis: Long = System.currentTimeMillis()): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = millis
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun daysAgo(days: Int): Long = startOfDay() - days.toLong() * 24 * 60 * 60 * 1000

    /**
     * The date picker reports a chosen day as midnight UTC. This reads that
     * calendar day (year/month/day in UTC) and returns midnight of the same
     * day in the phone's own time zone, so "9 Dec" means 9 Dec locally.
     */
    fun localDayStartFromUtc(utcMillis: Long): Long {
        val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        utc.timeInMillis = utcMillis
        val local = java.util.Calendar.getInstance()
        local.clear()
        local.set(
            utc.get(java.util.Calendar.YEAR),
            utc.get(java.util.Calendar.MONTH),
            utc.get(java.util.Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        return local.timeInMillis
    }

    /** The reverse of [localDayStartFromUtc]: midnight UTC of the local day [millis] falls on. */
    fun utcDayFromLocal(millis: Long): Long {
        val local = java.util.Calendar.getInstance()
        local.timeInMillis = millis
        val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        utc.clear()
        utc.set(
            local.get(java.util.Calendar.YEAR),
            local.get(java.util.Calendar.MONTH),
            local.get(java.util.Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        return utc.timeInMillis
    }

    /** Last millisecond of the local day that [localDayStartFromUtc] would start. */
    fun localDayEndFromUtc(utcMillis: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = localDayStartFromUtc(utcMillis)
        cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
        return cal.timeInMillis - 1
    }
}

/**
 * A quantity or stock count, for showing and for filling in an edit field:
 * 2, 1.5, 0.125. Six places only drops floating-point noise. Don't use
 * [trimZeros] for these: it rounds to two places, so 0.125 kg becomes 0.13.
 */
fun Double.qtyText(): String {
    if (!isFinite()) return toString()
    val exact = BigDecimal.valueOf(this).setScale(6, RoundingMode.HALF_UP)
    return if (exact.signum() == 0) "0" else exact.stripTrailingZeros().toPlainString()
}

fun Double.trimZeros(): String {
    return if (this == this.toLong().toDouble()) this.toLong().toString()
    else String.format(Locale.US, "%.2f", this)
}

/** Bangla digits, as a Bangla keyboard types them, read as 0-9. */
fun String.latinDigits(): String =
    if (none { it in '\u09E6'..'\u09EF' }) this
    else map { if (it in '\u09E6'..'\u09EF') '0' + (it - '\u09E6') else it }.joinToString("")

/** What an amount or quantity field holds, or null if it isn't a number. */
fun String.toAmountOrNull(): Double? = parseAmount(latinDigits())
