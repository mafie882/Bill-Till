package com.billtill.app.data

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.data.entity.StaffUser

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
    const val VOID_SALES = "VOID_SALES"
    const val MANAGE_CREDIT_DUE = "MANAGE_CREDIT_DUE"
    const val MANAGE_PRODUCTS = "MANAGE_PRODUCTS"
    const val RESTOCK = "RESTOCK"
    const val ADJUST_STOCK = "ADJUST_STOCK"
    const val MANAGE_EXPENSES = "MANAGE_EXPENSES"
    const val DELETE_CUSTOMERS = "DELETE_CUSTOMERS"

    /** Each key with what it allows, in the app's current language. */
    val all: List<Pair<String, String>>
        get() = listOf(
            VIEW_REPORTS to str(R.string.perm_view_reports),
            GIVE_DISCOUNTS to str(R.string.perm_discounts),
            PROCESS_REFUNDS to str(R.string.perm_refunds),
            VOID_SALES to str(R.string.perm_void),
            MANAGE_CREDIT_DUE to str(R.string.perm_money),
            MANAGE_PRODUCTS to str(R.string.perm_products),
            RESTOCK to str(R.string.perm_restock),
            ADJUST_STOCK to str(R.string.perm_adjust_stock),
            MANAGE_EXPENSES to str(R.string.perm_expenses),
            DELETE_CUSTOMERS to str(R.string.perm_delete_customers)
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
        str(R.string.last_admin_delete, original.name)
    } else {
        str(R.string.last_admin_change, original.name)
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
