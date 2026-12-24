package com.billtill.app.data

/** The names offered for an extra charge: the built-in ones, then the owner's own. Plain Kotlin. */
object ChargeNames {

    /** [builtIn] followed by [own], each name once in any letter case. */
    fun offered(builtIn: List<String>, own: List<String>): List<String> =
        (builtIn + own).distinctBy { it.lowercase() }

    /** [own] with [name] added at the end, unless it is blank or already offered. */
    fun remember(builtIn: List<String>, own: List<String>, name: String): List<String> {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || offered(builtIn, own).any { it.equals(clean, ignoreCase = true) }) return own
        return own + clean
    }
}
