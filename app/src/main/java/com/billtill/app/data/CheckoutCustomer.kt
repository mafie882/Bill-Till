package com.billtill.app.data

import com.billtill.app.data.outlets.CustomerMerge
import com.billtill.app.data.outlets.phoneDigits
import com.billtill.app.data.outlets.samePhone
import com.billtill.app.data.outlets.textKey

/**
 * Who a bill is for when the cashier typed a customer instead of picking one:
 * a saved customer, or a new one to save. Matching is [CustomerMerge]'s, so a
 * phone number decides first and nothing already written is changed.
 */
object CheckoutCustomer {
    sealed interface Result {
        /** Already saved. [fillPhone] is set when that customer had no number. */
        data class Saved(val id: Long, val fillPhone: String? = null) : Result
        data class New(val name: String, val phone: String?) : Result
        /** No name, or several saved customers it could be: the bill isn't linked. */
        object Unlinked : Result
    }

    fun resolve(name: String?, phone: String?, known: List<CustomerMerge.Known>): Result {
        val key = textKey(name) ?: return Result.Unlinked
        val number = phone?.trim()?.ifEmpty { null }
        val digits = phoneDigits(number)
        if (digits != null) {
            // Several people can share a number: the one with this name comes first.
            val owners = known.filter { k -> phoneDigits(k.phone)?.let { samePhone(it, digits) } == true }
            val owner = owners.firstOrNull { textKey(it.name) == key } ?: owners.firstOrNull()
            if (owner != null) return Result.Saved(owner.id)
        }
        val named = known.filter { textKey(it.name) == key }
        // With no number to tell them apart, never add a second customer of the same name.
        if (digits == null && named.size > 1) return Result.Unlinked

        val plan = CustomerMerge.plan(listOf(CustomerMerge.Wanted(name.orEmpty(), number, null, null)), known)
        plan.add.firstOrNull()?.let { return Result.New(it.name, it.phone) }
        plan.fill.firstOrNull()?.let { return Result.Saved(it.knownId, it.phone.takeIf { digits != null }) }
        return named.singleOrNull()?.let { Result.Saved(it.id) } ?: Result.Unlinked
    }
}
