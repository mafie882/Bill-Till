package com.billtill.app.util

import com.billtill.app.i18n.Lang
import kotlin.math.roundToLong

/**
 * Spells out a money amount in words for printing on a bill — e.g.
 * "One Thousand Two Hundred Fifty Taka and Fifty Paisa Only". Uses the
 * South Asian numbering system (thousand / lakh / crore) rather than
 * million/billion, since that's what matches a hand-written Taka bill.
 * Spelt in Bangla when the screen (or, with [onBill], the bill) is in Bangla.
 */
object NumberToWords {
    private val ones = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val tens = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    private fun twoDigits(n: Int): String = when {
        n < 20 -> ones[n]
        else -> tens[n / 10] + if (n % 10 != 0) " ${ones[n % 10]}" else ""
    }

    private fun threeDigits(n: Int): String {
        val hundred = n / 100
        val rest = n % 100
        return buildString {
            if (hundred > 0) append("${ones[hundred]} Hundred")
            if (rest > 0) {
                if (hundred > 0) append(" ")
                append(twoDigits(rest))
            }
        }
    }

    /** Converts a non-negative whole number using the lakh/crore grouping. */
    private fun wholeNumberInWords(n: Long): String {
        if (n == 0L) return "Zero"
        var remaining = n
        val crore = remaining / 10000000; remaining %= 10000000
        val lakh = remaining / 100000; remaining %= 100000
        val thousand = remaining / 1000; remaining %= 1000
        val hundreds = remaining

        val parts = mutableListOf<String>()
        // The crore part is spelt in full (it can pass 999: "Two Thousand Crore"), not as three digits.
        if (crore > 0) parts += "${wholeNumberInWords(crore)} Crore"
        if (lakh > 0) parts += "${threeDigits(lakh.toInt())} Lakh"
        if (thousand > 0) parts += "${threeDigits(thousand.toInt())} Thousand"
        if (hundreds > 0) parts += threeDigits(hundreds.toInt())
        return parts.joinToString(" ")
    }

    /** Bangla has its own word for every number up to 99. */
    private val bangla = """
        শূন্য এক দুই তিন চার পাঁচ ছয় সাত আট নয় দশ এগারো বারো তেরো চৌদ্দ পনেরো ষোলো সতেরো আঠারো উনিশ
        বিশ একুশ বাইশ তেইশ চব্বিশ পঁচিশ ছাব্বিশ সাতাশ আটাশ ঊনত্রিশ ত্রিশ একত্রিশ বত্রিশ তেত্রিশ চৌত্রিশ পঁয়ত্রিশ ছত্রিশ সাঁইত্রিশ আটত্রিশ ঊনচল্লিশ
        চল্লিশ একচল্লিশ বিয়াল্লিশ তেতাল্লিশ চুয়াল্লিশ পঁয়তাল্লিশ ছেচল্লিশ সাতচল্লিশ আটচল্লিশ ঊনপঞ্চাশ পঞ্চাশ একান্ন বাহান্ন তিপ্পান্ন চুয়ান্ন পঞ্চান্ন ছাপ্পান্ন সাতান্ন আটান্ন ঊনষাট
        ষাট একষট্টি বাষট্টি তেষট্টি চৌষট্টি পঁয়ষট্টি ছেষট্টি সাতষট্টি আটষট্টি ঊনসত্তর সত্তর একাত্তর বাহাত্তর তিয়াত্তর চুয়াত্তর পঁচাত্তর ছিয়াত্তর সাতাত্তর আটাত্তর ঊনআশি
        আশি একাশি বিরাশি তিরাশি চুরাশি পঁচাশি ছিয়াশি সাতাশি আটাশি ঊননব্বই নব্বই একানব্বই বিরানব্বই তিরানব্বই চুরানব্বই পঁচানব্বই ছিয়ানব্বই সাতানব্বই আটানব্বই নিরানব্বই
    """.trim().split(Regex("\\s+"))

    private fun wholeNumberInBangla(n: Long): String {
        if (n == 0L) return bangla[0]
        val parts = mutableListOf<String>()
        val crore = n / 10000000
        if (crore > 0) parts += "${wholeNumberInBangla(crore)} কোটি"
        var rest = (n % 10000000).toInt()
        if (rest >= 100000) parts += "${bangla[rest / 100000]} লক্ষ"
        rest %= 100000
        if (rest >= 1000) parts += "${bangla[rest / 1000]} হাজার"
        rest %= 1000
        if (rest >= 100) parts += "${bangla[rest / 100]}শত"
        rest %= 100
        if (rest > 0) parts += bangla[rest]
        return parts.joinToString(" ")
    }

    /**
     * @param currencyName major unit name, e.g. "Taka"
     * @param subUnitName minor unit name, e.g. "Paisa"
     */
    fun amountInWords(
        amount: Double,
        currencyName: String = "Taka",
        subUnitName: String = "Paisa",
        onBill: Boolean = false
    ): String {
        val rounded = (amount.coerceAtLeast(0.0) * 100).roundToLong()
        val whole = rounded / 100
        val fraction = (rounded % 100).toInt()

        if (if (onBill) Lang.isBanglaBill else Lang.screenLanguage == "bn") {
            val taka = "${wholeNumberInBangla(whole)} টাকা"
            return if (fraction > 0) "$taka ${bangla[fraction]} পয়সা মাত্র" else "$taka মাত্র"
        }

        val wholeWords = "${wholeNumberInWords(whole)} $currencyName"
        return if (fraction > 0) {
            "$wholeWords and ${twoDigits(fraction)} $subUnitName Only"
        } else {
            "$wholeWords Only"
        }
    }
}
