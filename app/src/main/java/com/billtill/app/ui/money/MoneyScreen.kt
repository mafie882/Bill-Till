package com.billtill.app.ui.money

import androidx.annotation.StringRes
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.billtill.app.data.Permission
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.common.RequiresPermission
import com.billtill.app.ui.expenses.ExpensesTab
import com.billtill.app.ui.sales.AdvanceOrdersTab
import com.billtill.app.ui.sales.DueTab

private enum class MoneyTab(@StringRes val labelRes: Int, val permission: String) {
    DUE(R.string.tab_due, Permission.MANAGE_CREDIT_DUE),
    BORROW(R.string.tab_borrow, Permission.MANAGE_CREDIT_DUE),
    ADVANCE(R.string.tab_advance, Permission.MANAGE_CREDIT_DUE),
    EXPENSES(R.string.tab_expenses, Permission.MANAGE_EXPENSES),
    MONEY_IN(R.string.tab_money_in, Permission.MANAGE_CREDIT_DUE)
}

/**
 * Everything about money apart from selling: who owes this shop (due), what
 * this shop owes (borrowed money and items), deposits for orders (advance),
 * expenses, and money received without a bill. A cashier sees only the tabs
 * their permissions cover.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyScreen(
    cartViewModel: CartViewModel,
    onOpenReceipt: (Long) -> Unit,
    onAddExpense: () -> Unit,
    onEditExpense: (Long) -> Unit
) {
    val tabs = MoneyTab.entries.filter { cartViewModel.can(it.permission) }
    // Deleting a money record can hide cash, so with the PIN lock on it is for admins.
    val canDelete = !cartViewModel.requireStaffPin || cartViewModel.loggedInStaffRole == "ADMIN"
    if (tabs.isEmpty()) {
        // Neither permission: show the usual "ask an admin" message.
        RequiresPermission(cartViewModel, Permission.MANAGE_CREDIT_DUE) {}
        return
    }
    // Saved by name, so coming back from a bill or an expense lands on the same tab.
    var selectedName by rememberSaveable { mutableStateOf(MoneyTab.DUE.name) }
    val selected = tabs.firstOrNull { it.name == selectedName } ?: tabs.first()

    Scaffold(topBar = { TopAppBar(title = { Text(str(R.string.money)) }) }) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = tabs.indexOf(selected)) {
                tabs.forEach { tab ->
                    // No side padding, so five labels fit on a narrow phone.
                    Tab(selected = tab == selected, onClick = { selectedName = tab.name }) {
                        Text(
                            str(tab.labelRes),
                            maxLines = 1,
                            softWrap = false,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                    }
                }
            }
            when (selected) {
                MoneyTab.DUE -> DueTab(onOpenReceipt, cartViewModel.loggedInStaffId, cartViewModel.loggedInStaffName)
                MoneyTab.BORROW -> BorrowTab(onOpenReceipt, canDelete)
                MoneyTab.ADVANCE -> AdvanceOrdersTab(canDelete)
                MoneyTab.EXPENSES -> ExpensesTab(onAdd = onAddExpense, onEdit = onEditExpense)
                MoneyTab.MONEY_IN -> MoneyInTab(cartViewModel.loggedInStaffName, canDelete)
            }
        }
    }
}
