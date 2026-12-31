package com.billtill.app.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class ChargeType { PERCENT, FIXED, PER_QUANTITY }

/** A named extra charge on a sale (e.g. "Delivery fee", "Labour charge", "VAT"). */
data class ChargeLine(
    val label: String,
    val type: ChargeType,
    /** The percentage (e.g. 5.0 for 5%), the flat amount, or the amount for each unit. */
    val value: Double,
    /** PER_QUANTITY only: the name of the item whose quantity is charged, null for every item. */
    val item: String? = null
) {
    /** The quantity a PER_QUANTITY charge is multiplied by; [quantities] is each line's name and quantity. */
    fun quantity(quantities: List<Pair<String, Double>>): Double =
        quantities.filter { item == null || it.first == item }.sumOf { it.second }

    /** [base] is the goods subtotal, for a percentage. */
    fun resolve(base: Double, quantities: List<Pair<String, Double>>): Double = money(
        when (type) {
            ChargeType.PERCENT -> base * (value / 100.0)
            ChargeType.FIXED -> value
            ChargeType.PER_QUANTITY -> value * quantity(quantities)
        }
    )
}

/** A charge already resolved to a currency amount at the time of sale, for the receipt/record. */
data class ResolvedCharge(val label: String, val amount: Double)

object ChargeCodec {
    private val gson = Gson()
    private val listType = object : TypeToken<List<ResolvedCharge>>() {}.type
    private val chargeLineListType = object : TypeToken<List<ChargeLine>>() {}.type

    fun encode(charges: List<ResolvedCharge>): String = gson.toJson(charges, listType)

    fun decode(json: String?): List<ResolvedCharge> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<ResolvedCharge>>(json, listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun encodeLines(charges: List<ChargeLine>): String = gson.toJson(charges, chargeLineListType)

    fun decodeLines(json: String?): List<ChargeLine> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<ChargeLine>>(json, chargeLineListType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
