package com.billtill.app.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class ChargeType { PERCENT, FIXED, PER_QUANTITY }

/** A bill line as a charge sees it: its name, quantity and price before discounts and tax. */
data class ChargedLine(val name: String, val quantity: Double, val amount: Double)

/** A named extra charge on a sale (e.g. "Delivery fee", "Labour charge", "VAT"). */
data class ChargeLine(
    val label: String,
    val type: ChargeType,
    /** The percentage (e.g. 5.0 for 5%), the flat amount, or the amount for each unit. */
    val value: Double,
    /** The names of the items a percentage or per-quantity charge is on, null for every item. */
    val items: List<String>? = null
) {
    private fun chosen(lines: List<ChargedLine>) = lines.filter { items == null || it.name in items }

    /** The quantity a PER_QUANTITY charge is multiplied by. */
    fun quantity(lines: List<ChargedLine>): Double = chosen(lines).sumOf { it.quantity }

    /** [subTotal] is all the goods; a percentage on chosen items takes theirs from [lines]. */
    fun resolve(subTotal: Double, lines: List<ChargedLine>): Double = money(
        when (type) {
            ChargeType.PERCENT ->
                (if (items == null) subTotal else money(chosen(lines).sumOf { it.amount })) * (value / 100.0)
            ChargeType.FIXED -> value
            ChargeType.PER_QUANTITY -> value * quantity(lines)
        }
    )

    /** This charge once only [names] are in the cart: null when none of its items is left. */
    fun keptFor(names: Set<String>): ChargeLine? {
        if (items == null) return this
        val left = items.filter { it in names }
        return if (left.isEmpty()) null else copy(items = left)
    }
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
