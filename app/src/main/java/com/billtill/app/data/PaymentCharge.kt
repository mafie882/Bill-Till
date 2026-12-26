package com.billtill.app.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/*
 * The charge a customer pays for paying by bKash, Nagad, a bank and so on. It is
 * added on top of the amount paid that way, never on the cash. Plain Kotlin, so
 * it is unit-tested.
 */

/** The owner's rate for one bank name or payment method. */
data class PaymentRate(val name: String, val type: ChargeType, val value: Double)

object PaymentCharge {
    private val gson = Gson()
    private val listType = object : TypeToken<List<PaymentRate>>() {}.type

    fun encode(rates: List<PaymentRate>): String = gson.toJson(rates, listType)

    fun decode(json: String?): List<PaymentRate> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<PaymentRate>>(json, listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** What a payment by [method] goes under: its bank for a bank transfer that names one. Null for cash. */
    fun nameFor(method: String, bankName: String?): String? = when {
        method == "Cash" -> null
        method == "Bank transfer" && !bankName.isNullOrBlank() -> bankName.trim()
        else -> method
    }

    /** The rate for this payment. A bank with none of its own takes the "Bank transfer" one. */
    fun rateFor(rates: List<PaymentRate>, method: String, bankName: String?): PaymentRate? {
        val name = nameFor(method, bankName) ?: return null
        fun find(wanted: String) = rates.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
        return find(name) ?: if (method == "Bank transfer") find(method) else null
    }

    /** The charge on [amount] paid at [rate]. Nothing paid that way is no charge, fixed or not. */
    fun on(rate: PaymentRate?, amount: Double): Double =
        if (rate == null || money(amount) <= 0.0) 0.0
        else ChargeLine(rate.name, rate.type, rate.value).resolve(amount).coerceAtLeast(0.0)

    /** [rates] with [name]'s replaced by [rate], or taken off when that is null. */
    fun with(rates: List<PaymentRate>, name: String, rate: PaymentRate?): List<PaymentRate> =
        rates.filterNot { it.name.equals(name, ignoreCase = true) } + listOfNotNull(rate)
}
