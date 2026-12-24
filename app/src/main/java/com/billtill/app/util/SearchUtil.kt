package com.billtill.app.util

import com.billtill.app.data.entity.Customer
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Forgiving search used by the customer picker and by the sales-history and
 * quotation lists.
 *
 * The query is split into words and EVERY word has to match something, so
 * "rahim 0171" finds the bills for a customer called Rahim whose phone
 * contains 0171. A word can match a text field (invoice number, name), a
 * phone number (digits only, so "0171-123" still finds "01711 23…"), or the
 * date the bill/quote was made ("dec", "09 dec 2026", "09/12/2026", "2026-12").
 * Bangla digits and Bangla month names are understood too.
 */
object SearchUtil {

    // Formatted dates a typed word can match. Only ever used from the UI
    // thread (like DateFmt), so sharing the SimpleDateFormat instances is fine.
    private val dateFormats: List<SimpleDateFormat> = listOf(
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()),
        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH),
        SimpleDateFormat("dd/MM/yyyy", Locale.US),
        SimpleDateFormat("dd-MM-yyyy", Locale.US),
        SimpleDateFormat("yyyy-MM-dd", Locale.US),
        // Bangla month names, with the 0-9 the screens show.
        SimpleDateFormat("dd MMM yyyy", Locale("bn")).apply {
            numberFormat = NumberFormat.getIntegerInstance(Locale.US).apply { isGroupingUsed = false }
        }
    )

    private val whitespace = Regex("\\s+")

    private fun dateStrings(millis: Long): List<String> {
        val date = Date(millis)
        return dateFormats.map { it.format(date).latinDigits().lowercase() }
    }

    private fun looksLikePhoneWord(word: String): Boolean =
        word.any { it.isDigit() } && word.all { it.isDigit() || it == '+' || it == '-' }

    /**
     * @param textFields plain text to search (invoice number, customer name, …); nulls are ignored
     * @param phone a phone number to search, compared by digits only
     * @param millis the bill/quote date, so dates can be searched as text
     */
    fun matches(
        query: String,
        textFields: List<String?>,
        phone: String? = null,
        millis: Long? = null
    ): Boolean {
        val words = query.latinDigits().trim().lowercase().split(whitespace).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true

        val texts = textFields.filterNotNull().map { it.latinDigits().lowercase() }
        val phoneDigits = phone?.latinDigits()?.filter { it.isDigit() }.orEmpty()
        val dates = if (millis != null) dateStrings(millis) else emptyList()

        return words.all { word ->
            texts.any { it.contains(word) } ||
                dates.any { it.contains(word) } ||
                (phoneDigits.isNotEmpty() &&
                    looksLikePhoneWord(word) &&
                    phoneDigits.contains(word.filter { it.isDigit() }))
        }
    }

    /** True if [customer] matches [query] by name or phone number. */
    fun matchesCustomer(customer: Customer, query: String): Boolean =
        matches(query, listOf(customer.name), phone = customer.phone)
}
