package com.billtill.app.data

/*
 * The ways a customer can pay, as the owner set them up. Plain Kotlin, so it is
 * unit-tested. The stored words stay English (see StoredText).
 */
object PaymentOptions {
    const val CASH = "Cash"
    const val BANK = "Bank transfer"
    const val MOBILE = "Mobile payment"
    const val CHEQUE = "Cheque"
    private const val OTHER = "Other"

    /** The methods the app comes with. All but cash can be switched off. */
    val builtIn = listOf(CASH, "Card", BANK, MOBILE, CHEQUE, OTHER)

    /** Words the app saves on bills itself, so no method may be called them. */
    private val reserved = listOf("Advance", "Exchange")

    val defaultMobileNames = listOf("bKash", "Nagad")

    /** What is offered: the built-in methods left on, then the owner's own, with "Other" last. */
    fun methods(hidden: Collection<String>, custom: List<String>): List<String> {
        val on = builtIn.filter { it == CASH || it !in hidden }
        return on.filter { it != OTHER } + custom + on.filter { it == OTHER }
    }

    /** Whether a payment by [method] also names a bank or a mobile service. */
    fun takesDetail(method: String): Boolean = method == BANK || method == MOBILE || method == CHEQUE

    /** Whether that name has its own charge rate. A cheque is charged as a cheque, whichever bank it is from. */
    fun pricedByDetail(method: String): Boolean = method == BANK || method == MOBILE

    /** bKash and Nagad used to be in the bank list. */
    fun isMobileWallet(name: String): Boolean = defaultMobileNames.any { it.equals(name.trim(), ignoreCase = true) }

    /** Whether [name] can be added as a method of the owner's own. */
    fun canAdd(name: String, custom: List<String>): Boolean {
        val wanted = name.trim()
        return wanted.isNotEmpty() && "||" !in wanted &&
            (builtIn + reserved + custom).none { it.equals(wanted, ignoreCase = true) }
    }
}
