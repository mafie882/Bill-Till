package com.billtill.app.data

/** The SKU a product is given when its field is left blank, in plain Kotlin so it can be tested. */
object ProductCodes {
    private const val DIGITS = 5

    /**
     * A single shop counts "P-00001", "P-00002", … A main shop or outlet puts
     * its own code in front ("OUT1-P00001"), so two shops don't make the same
     * SKU for different products. [billPrefix] is what this shop's bills start with.
     */
    fun skuPrefix(billPrefix: String): String = if (billPrefix == "INV") "P-" else "$billPrefix-P"

    /** One above the highest number any of [existing] has after [prefix]. */
    fun nextSku(existing: Collection<String?>, prefix: String): String {
        val highest = existing.mapNotNull { sku ->
            val text = sku?.trim() ?: return@mapNotNull null
            if (!text.startsWith(prefix, ignoreCase = true)) return@mapNotNull null
            val number = text.substring(prefix.length)
            // Anything longer was typed by hand, not counted here.
            if (number.length > 9 || number.any { it !in '0'..'9' }) null else number.toIntOrNull()
        }.maxOrNull() ?: 0
        return prefix + (highest + 1).toString().padStart(DIGITS, '0')
    }
}
