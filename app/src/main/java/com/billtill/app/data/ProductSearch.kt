package com.billtill.app.data

import com.billtill.app.util.latinDigits

/** What finds a product on the Sell and Labels screens. Plain Kotlin, so it is unit-tested. */
object ProductSearch {

    /** [query] anywhere in the name, nickname, SKU or barcode; Bangla and English digits are the same. */
    fun matches(query: String, name: String, nickname: String?, sku: String?, barcode: String?): Boolean {
        val wanted = query.latinDigits().trim()
        return wanted.isEmpty() || listOf(name, nickname, sku, barcode)
            .any { it?.latinDigits()?.contains(wanted, ignoreCase = true) == true }
    }

    /** [query] is the whole nickname: such a product goes first, as "S" is also inside many names. */
    fun isExactNickname(query: String, nickname: String?): Boolean {
        val wanted = query.latinDigits().trim()
        return wanted.isNotEmpty() && nickname?.latinDigits()?.trim().equals(wanted, ignoreCase = true)
    }
}
