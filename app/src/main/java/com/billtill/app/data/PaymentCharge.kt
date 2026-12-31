package com.billtill.app.data

import com.billtill.app.util.toAmountOrNull
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.MoneyIn
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/*
 * The charge a customer pays for paying by bKash, Nagad, a bank and so on. It is
 * added on top of the amount paid that way, never on the cash. Plain Kotlin, so
 * it is unit-tested.
 */

/** The owner's rate for one bank name or payment method. */
data class PaymentRate(val name: String, val type: ChargeType, val value: Double)

/** All the money taken for a due payment, an advance or money in: the amount and its charge. */
fun DuePayment.received(): Double = money(amount + (charge ?: 0.0))
fun AdvanceOrder.received(): Double = money(advanceAmount + (charge ?: 0.0))
fun MoneyIn.received(): Double = money(amount + (charge ?: 0.0))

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

    /** What a payment by [method] goes under: its bank or mobile service when it names one. Null for cash. */
    fun nameFor(method: String, bankName: String?): String? = when {
        method == "Cash" -> null
        PaymentOptions.pricedByDetail(method) && !bankName.isNullOrBlank() -> bankName.trim()
        else -> method
    }

    /** The rate for this payment. A bank or mobile service with none of its own takes the method's. */
    fun rateFor(rates: List<PaymentRate>, method: String, bankName: String?): PaymentRate? {
        val name = nameFor(method, bankName) ?: return null
        fun find(wanted: String) = rates.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
        return find(name) ?: if (PaymentOptions.pricedByDetail(method)) find(method) else null
    }

    /** The charge on [amount] paid at [rate]. Nothing paid that way is no charge, fixed or not. */
    fun on(rate: PaymentRate?, amount: Double): Double =
        if (rate == null || money(amount) <= 0.0) 0.0
        else ChargeLine(rate.name, rate.type, rate.value).resolve(amount, emptyList()).coerceAtLeast(0.0)

    /**
     * The charge to take on [amount]: the rate's, unless the cashier typed another
     * (0 waives it). No rate, or nothing paid that way, is no charge.
     */
    fun charge(rate: PaymentRate?, typed: String, amount: Double): Double = when {
        rate == null || money(amount) <= 0.0 -> 0.0
        typed.isBlank() -> on(rate, amount)
        else -> money(typed.toAmountOrNull() ?: 0.0)
    }

    class Merged(val rates: List<PaymentRate>, val added: Int, val changed: Int)

    /**
     * The main shop's [incoming] rates taken into an outlet's [local] ones: a
     * rate of the same name is replaced, and the outlet's other rates stay.
     */
    fun merge(local: List<PaymentRate>, incoming: List<PaymentRate>): Merged {
        var rates = local
        var added = 0
        var changed = 0
        for (rate in incoming) {
            val old = rates.firstOrNull { it.name.equals(rate.name, ignoreCase = true) }
            if (old != null && old.type == rate.type && old.value == rate.value) continue
            if (old == null) added++ else changed++
            rates = with(rates, rate.name, rate)
        }
        return Merged(rates, added, changed)
    }

    /** [rates] with [name]'s replaced by [rate], or taken off when that is null. */
    fun with(rates: List<PaymentRate>, name: String, rate: PaymentRate?): List<PaymentRate> =
        rates.filterNot { it.name.equals(name, ignoreCase = true) } + listOfNotNull(rate)
}
