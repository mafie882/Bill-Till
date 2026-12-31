package com.billtill.app.ui.navigation

sealed class Screen(val route: String) {
    data object Cart : Screen("cart")
    data object Products : Screen("products")
    data object ProductEdit : Screen("product_edit/{productId}") {
        fun create(productId: Long) = "product_edit/$productId"
    }
    data object Categories : Screen("categories")
    data object Labels : Screen("labels")
    data object Checkout : Screen("checkout")
    data object Receipt : Screen("receipt/{saleId}") {
        fun create(saleId: Long) = "receipt/$saleId"
    }
    data object Return : Screen("return/{saleId}") {
        fun create(saleId: Long) = "return/$saleId"
    }
    data object SalesHistory : Screen("sales_history")
    data object HeldOrders : Screen("held_orders")
    data object Customers : Screen("customers")
    data object Staff : Screen("staff")
    data object CustomerDetail : Screen("customer_detail/{customerId}") {
        fun create(customerId: Long) = "customer_detail/$customerId"
    }
    data object Inventory : Screen("inventory")
    data object Money : Screen("money")
    data object ExpenseEdit : Screen("expense_edit/{expenseId}") {
        fun create(expenseId: Long) = "expense_edit/$expenseId"
    }
    data object Reports : Screen("reports")
    data object Settings : Screen("settings")
    data object Quotations : Screen("quotations")
    data object Outlets : Screen("outlets")
    data object BillDesigner : Screen("bill_designer")
    data object Offers : Screen("offers")
}

data class BottomDestination(
    val screen: Screen,
    @androidx.annotation.StringRes val labelRes: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    /** Read each time, so it follows the app language. */
    val label: String get() = com.billtill.app.i18n.str(labelRes)
}
