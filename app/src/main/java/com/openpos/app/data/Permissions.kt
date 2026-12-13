package com.openpos.app.data

import com.openpos.app.data.entity.StaffUser

/**
 * Optional extra abilities a CASHIER account can be granted by an admin,
 * beyond the basic Sell screen. An ADMIN account always has every
 * permission regardless of this list — these only matter when
 * SettingsPrefs.requireStaffPin() is on and the logged-in account is a
 * CASHIER.
 */
object Permission {
    const val VIEW_REPORTS = "VIEW_REPORTS"
    const val GIVE_DISCOUNTS = "GIVE_DISCOUNTS"
    const val PROCESS_REFUNDS = "PROCESS_REFUNDS"
    const val MANAGE_CREDIT_DUE = "MANAGE_CREDIT_DUE"
    const val MANAGE_PRODUCTS = "MANAGE_PRODUCTS"
    const val RESTOCK = "RESTOCK"
    const val ADJUST_STOCK = "ADJUST_STOCK"
    const val MANAGE_EXPENSES = "MANAGE_EXPENSES"

    val all = listOf(
        VIEW_REPORTS to "View sales reports",
        GIVE_DISCOUNTS to "Give discounts and change the amount due at checkout",
        PROCESS_REFUNDS to "Process refunds",
        MANAGE_CREDIT_DUE to "Manage money: due, borrow, advance orders and money in",
        MANAGE_PRODUCTS to "Add, edit and duplicate products, and manage categories",
        RESTOCK to "Restock inventory",
        ADJUST_STOCK to "Correct stock counts (after a count, or for damaged or lost stock)",
        MANAGE_EXPENSES to "View and record expenses"
    )
}

/** True if this account is an active admin: the only kind that can open the PIN lock's admin areas. */
fun StaffUser.isActiveAdmin(): Boolean = role == "ADMIN" && isActive

/**
 * Why [changed] can't be saved (or, when [changed] is null, why [original]
 * can't be deleted) while the PIN lock is on, or null if it's fine.
 *
 * With the lock on, only an admin PIN opens Settings, and Settings is the
 * only place to turn the lock off. Removing the last active admin would lock
 * the owner out for good — and the only way back would be reinstalling the
 * app, which wipes every sale and product.
 */
fun lastAdminProblem(
    requireStaffPin: Boolean,
    allStaff: List<StaffUser>,
    original: StaffUser,
    changed: StaffUser?
): String? {
    if (!requireStaffPin || !original.isActiveAdmin()) return null
    if (changed != null && changed.isActiveAdmin()) return null
    val otherAdmins = allStaff.count { it.id != original.id && it.isActiveAdmin() }
    if (otherAdmins > 0) return null
    return if (changed == null) {
        "${original.name} is the only active admin. With the PIN lock on, deleting this account " +
            "would lock everyone out of Settings. Add another admin first, or turn the PIN lock off."
    } else {
        "${original.name} is the only active admin. With the PIN lock on, it must stay an active " +
            "admin, or nobody could open Settings. Add another admin first, or turn the PIN lock off."
    }
}

/** The name of another account already using [pin], or null if it's free. */
fun pinTakenBy(allStaff: List<StaffUser>, pin: String, exceptId: Long): String? =
    allStaff.firstOrNull { it.id != exceptId && it.pin == pin }?.name

private const val SEP = ","

fun StaffUser.permissionSet(): Set<String> =
    if (permissions.isBlank()) emptySet() else permissions.split(SEP).filter { it.isNotBlank() }.toSet()

fun permissionsToString(keys: Set<String>): String = keys.joinToString(SEP)

/** True for an ADMIN always, or for a CASHIER that's been granted [key]. */
fun StaffUser.hasPermission(key: String): Boolean =
    role == "ADMIN" || permissionSet().contains(key)
