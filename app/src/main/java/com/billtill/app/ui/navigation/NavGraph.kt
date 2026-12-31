package com.billtill.app.ui.navigation

import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.ui.common.AdminIdleWatcher
import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.data.IdleLock
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.billtill.app.data.Permission
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.ui.cart.CartScreen
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.cart.CheckoutScreen
import com.billtill.app.ui.cart.HeldOrdersScreen
import com.billtill.app.ui.cart.PendingExchange
import com.billtill.app.ui.categories.CategoryScreen
import com.billtill.app.ui.offers.OffersScreen
import com.billtill.app.ui.common.RequiresPermission
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.ui.common.rememberRequireStaffPin
import com.billtill.app.ui.customers.CustomerDetailScreen
import com.billtill.app.ui.customers.CustomerListScreen
import com.billtill.app.ui.expenses.ExpenseEditScreen
import com.billtill.app.ui.inventory.InventoryScreen
import com.billtill.app.ui.labels.LabelsScreen
import com.billtill.app.ui.money.MoneyScreen
import com.billtill.app.ui.products.ProductEditScreen
import com.billtill.app.ui.products.ProductListScreen
import com.billtill.app.ui.outlets.OutletsScreen
import com.billtill.app.ui.quotations.QuotationsListScreen
import com.billtill.app.ui.receipt.BillDesignerScreen
import com.billtill.app.ui.reports.ReportsScreen
import com.billtill.app.ui.sales.ReceiptScreen
import com.billtill.app.ui.sales.ReturnScreen
import com.billtill.app.ui.sales.SalesHistoryScreen
import com.billtill.app.ui.settings.SettingsScreen
import com.billtill.app.ui.staff.PinLockScreen
import com.billtill.app.ui.staff.StaffListScreen
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.util.Money
import androidx.compose.ui.platform.LocalContext

private const val SCREEN_FADE_MS = 100

private val bottomDestinations = listOf(
    BottomDestination(Screen.Products, R.string.nav_sell, Icons.Default.Storefront),
    BottomDestination(Screen.Inventory, R.string.nav_inventory, Icons.Default.Inventory2),
    BottomDestination(Screen.Money, R.string.money, Icons.Default.AccountBalanceWallet),
    BottomDestination(Screen.Reports, R.string.nav_reports, Icons.Default.ListAlt),
    BottomDestination(Screen.Settings, R.string.nav_settings, Icons.Default.Settings),
)

@Composable
fun BillTillNavGraph() {
    val app = billTillApp()
    val context = LocalContext.current
    val cartViewModel: CartViewModel = viewModel(factory = com.billtill.app.ui.common.SimpleViewModelFactory {
        CartViewModel(app.repository).also { it.requireStaffPin = SettingsPrefs.requireStaffPin(context) }
    })

    // A new controller for each navSession, so nobody inherits the screen the
    // person before them left open.
    val navController = key(cartViewModel.navSession) { rememberNavController() }

    // Live, so switching the lock on/off (or a restore doing it) applies at
    // once — and "Lock now" works in the same session the lock was turned on.
    val requirePin = rememberRequireStaffPin()
    SideEffect { cartViewModel.requireStaffPin = requirePin }
    LaunchedEffect(Unit) {
        app.repository.observeStaff().collect { cartViewModel.syncLoggedInStaff(it) }
    }
    LaunchedEffect(requirePin) {
        // The lock with no active admin is a trap: Settings, the only place to
        // turn it off, would never open again. Settings and the staff screen
        // no longer allow it, but an older version did — so undo it here,
        // the same way a restore does (BackupManager.guardPinLock).
        if (requirePin && app.repository.allStaff().none { it.isActiveAdmin() }) {
            SettingsPrefs.setRequireStaffPin(context, false)
        }
    }

    if (requirePin && cartViewModel.loggedInStaffId == null) {
        PinLockScreen(onUnlocked = { staff ->
            cartViewModel.logInStaff(staff)
            cartViewModel.startNavSession()
        })
        return
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination

    // Also after a restore or the switch on the Offers screen: both are followed by a move.
    LaunchedEffect(currentRoute?.route) { cartViewModel.refreshOffers(SettingsPrefs.offersEnabled(context)) }

    val showBottomBar = bottomDestinations.any { it.screen.route == currentRoute?.route }

    AdminIdleWatcher(
        limit = IdleLock.limit(
            lockOn = requirePin,
            isAdmin = cartViewModel.loggedInStaffRole == "ADMIN",
            onSettings = currentRoute?.route == Screen.Settings.route,
            onAdminScreen = currentRoute?.route == Screen.Staff.route ||
                currentRoute?.route == Screen.BillDesigner.route ||
                currentRoute?.route == Screen.Offers.route,
            pinUnlocked = cartViewModel.settingsPinUnlocked,
            adminMs = AdminIdle.adminMs,
            pinMs = AdminIdle.pinMs
        ),
        busy = { app.backupManager.busy.value != null }
    ) {
        if (cartViewModel.loggedInStaffRole == "ADMIN") {
            cartViewModel.logOutStaff()
        } else {
            cartViewModel.settingsRelocks++
            navController.popBackStack(Screen.Settings.route, inclusive = false)
        }
    }

    Scaffold(
        modifier = Modifier.countsAsUse(),
        bottomBar = {
            if (showBottomBar) {
                Column {
                    cartViewModel.exchange?.let { exchange ->
                        ExchangeBanner(exchange, onCancel = { cartViewModel.cancelExchange() })
                    }
                    // Five names share the width: larger text than this breaks them mid-word.
                    val density = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))
                    ) {
                    NavigationBar {
                        bottomDestinations.forEach { dest ->
                            val selected = currentRoute?.hierarchy?.any { it.route == dest.screen.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Products.route,
            modifier = Modifier.padding(padding),
            // The library's own default is a 700 ms fade, which makes every tab feel slow.
            enterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
            exitTransition = { fadeOut(tween(SCREEN_FADE_MS)) },
            popEnterTransition = { fadeIn(tween(SCREEN_FADE_MS)) },
            popExitTransition = { fadeOut(tween(SCREEN_FADE_MS)) }
        ) {
            composable(Screen.Products.route) {
                ProductListScreen(
                    cartViewModel = cartViewModel,
                    canManageProducts = cartViewModel.can(Permission.MANAGE_PRODUCTS),
                    onOpenCart = { navController.navigate(Screen.Cart.route) },
                    onAddProduct = { navController.navigate(Screen.ProductEdit.create(0)) },
                    onEditProduct = { id -> navController.navigate(Screen.ProductEdit.create(id)) },
                    onOpenCategories = { navController.navigate(Screen.Categories.route) },
                    onOpenLabels = { navController.navigate(Screen.Labels.route) },
                    onOpenSalesHistory = { navController.navigate(Screen.SalesHistory.route) },
                    onOpenQuotations = { navController.navigate(Screen.Quotations.route) }
                )
            }
            composable(Screen.ProductEdit.route) { backStackEntry ->
                val productId = backStackEntry.arguments?.getString("productId")?.toLongOrNull() ?: 0L
                RequiresPermission(cartViewModel, Permission.MANAGE_PRODUCTS) {
                    ProductEditScreen(
                        productId = productId,
                        onDone = { navController.popBackStack() },
                        canAddStock = cartViewModel.can(Permission.RESTOCK) || cartViewModel.can(Permission.ADJUST_STOCK),
                        canCorrectStock = cartViewModel.can(Permission.ADJUST_STOCK),
                        onOpenProduct = { id ->
                            // After a single copy: replace this screen with the copy's, so Back still returns to the product list.
                            navController.navigate(Screen.ProductEdit.create(id)) {
                                popUpTo(Screen.ProductEdit.route) { inclusive = true }
                            }
                        }
                    )
                }
            }
            composable(Screen.Categories.route) {
                RequiresPermission(cartViewModel, Permission.MANAGE_PRODUCTS) {
                    CategoryScreen(onBack = { navController.popBackStack() })
                }
            }
            composable(Screen.Labels.route) {
                // It can give a product a new barcode, which is editing the product.
                RequiresPermission(cartViewModel, Permission.MANAGE_PRODUCTS) {
                    LabelsScreen(onBack = { navController.popBackStack() })
                }
            }
            composable(Screen.Cart.route) {
                CartScreen(
                    cartViewModel = cartViewModel,
                    onBack = { navController.popBackStack() },
                    onCheckout = { navController.navigate(Screen.Checkout.route) },
                    onOpenHeldOrders = { navController.navigate(Screen.HeldOrders.route) }
                )
            }
            composable(Screen.HeldOrders.route) {
                HeldOrdersScreen(
                    cartViewModel = cartViewModel,
                    onBack = { navController.popBackStack() },
                    onResumed = { navController.popBackStack(Screen.Cart.route, inclusive = false) }
                )
            }
            composable(Screen.Checkout.route) {
                CheckoutScreen(
                    cartViewModel = cartViewModel,
                    onBack = { navController.popBackStack() },
                    onComplete = { saleId ->
                        navController.navigate(Screen.Receipt.create(saleId)) {
                            popUpTo(Screen.Products.route)
                        }
                    }
                )
            }
            composable(Screen.Receipt.route) { backStackEntry ->
                val saleId = backStackEntry.arguments?.getString("saleId")?.toLongOrNull() ?: 0L
                ReceiptScreen(
                    saleId = saleId,
                    cartViewModel = cartViewModel,
                    onReturn = { navController.navigate(Screen.Return.create(saleId)) },
                    onDone = { navController.popBackStack(Screen.Products.route, inclusive = false) }
                )
            }
            composable(Screen.Return.route) { backStackEntry ->
                val saleId = backStackEntry.arguments?.getString("saleId")?.toLongOrNull() ?: 0L
                RequiresPermission(cartViewModel, Permission.PROCESS_REFUNDS) {
                    ReturnScreen(
                        saleId = saleId,
                        cartViewModel = cartViewModel,
                        onBack = { navController.popBackStack() },
                        onExchange = { navController.popBackStack(Screen.Products.route, inclusive = false) }
                    )
                }
            }
            composable(Screen.SalesHistory.route) {
                SalesHistoryScreen(onOpenReceipt = { id -> navController.navigate(Screen.Receipt.create(id)) })
            }
            composable(Screen.Inventory.route) {
                InventoryScreen(
                    canRestock = cartViewModel.can(Permission.RESTOCK),
                    canCorrectStock = cartViewModel.can(Permission.ADJUST_STOCK)
                )
            }
            composable(Screen.Money.route) {
                // Checks permissions itself, tab by tab.
                MoneyScreen(
                    cartViewModel = cartViewModel,
                    onOpenReceipt = { id -> navController.navigate(Screen.Receipt.create(id)) },
                    onAddExpense = { navController.navigate(Screen.ExpenseEdit.create(0)) },
                    onEditExpense = { id -> navController.navigate(Screen.ExpenseEdit.create(id)) }
                )
            }
            composable(Screen.ExpenseEdit.route) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("expenseId")?.toLongOrNull() ?: 0L
                RequiresPermission(cartViewModel, Permission.MANAGE_EXPENSES) {
                    ExpenseEditScreen(expenseId = id, onDone = { navController.popBackStack() })
                }
            }
            composable(Screen.Reports.route) {
                RequiresPermission(cartViewModel, Permission.VIEW_REPORTS) {
                    ReportsScreen()
                }
            }
            composable(Screen.Settings.route) {
                key(cartViewModel.settingsRelocks) {
                    SettingsScreen(
                        cartViewModel = cartViewModel,
                        onOpenCustomers = { navController.navigate(Screen.Customers.route) },
                        onOpenStaff = { navController.navigate(Screen.Staff.route) },
                        onOpenOutlets = { navController.navigate(Screen.Outlets.route) },
                        onOpenBillDesigner = { navController.navigate(Screen.BillDesigner.route) },
                        onOpenOffers = { navController.navigate(Screen.Offers.route) },
                        onLockNow = {
                            cartViewModel.logOutStaff()
                            navController.navigate(Screen.Products.route) { popUpTo(Screen.Products.route) }
                        }
                    )
                }
            }
            // Reached only through the admin section of Settings.
            composable(Screen.BillDesigner.route) {
                BillDesignerScreen(onBack = { navController.popBackStack() })
            }
            // Reached only through the admin section of Settings.
            composable(Screen.Offers.route) {
                OffersScreen(onBack = { navController.popBackStack() })
            }
            composable(Screen.Outlets.route) {
                // Every shop's takings and profit: the same permission as Reports.
                RequiresPermission(cartViewModel, Permission.VIEW_REPORTS) {
                    OutletsScreen(
                        onBack = { navController.popBackStack() },
                        canAdjustStock = cartViewModel.can(Permission.ADJUST_STOCK)
                    )
                }
            }
            composable(Screen.Quotations.route) {
                QuotationsListScreen(
                    cartViewModel = cartViewModel,
                    onBack = { navController.popBackStack() },
                    onConvertToSale = { navController.navigate(Screen.Cart.route) }
                )
            }
            composable(Screen.Staff.route) {
                StaffListScreen(
                    requireStaffPin = requirePin,
                    loggedInStaffId = cartViewModel.loggedInStaffId,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Customers.route) {
                CustomerListScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCustomer = { id -> navController.navigate(Screen.CustomerDetail.create(id)) },
                    canDelete = cartViewModel.can(Permission.DELETE_CUSTOMERS)
                )
            }
            composable(Screen.CustomerDetail.route) { backStackEntry ->
                val customerId = backStackEntry.arguments?.getString("customerId")?.toLongOrNull() ?: 0L
                CustomerDetailScreen(
                    customerId = customerId,
                    onBack = { navController.popBackStack() },
                    onOpenReceipt = { id -> navController.navigate(Screen.Receipt.create(id)) },
                    // Changing a saved customer is for admins once the PIN lock is on.
                    canEdit = !cartViewModel.requireStaffPin || cartViewModel.loggedInStaffRole == "ADMIN"
                )
            }
        }
    }
}

/** Stays above the bottom bar while an exchange is waiting for the new items. */
@Composable
private fun ExchangeBanner(exchange: PendingExchange, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                str(R.string.exchange_banner, exchange.invoiceNo, Money.format(exchange.available)),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            )
            TextButton(onClick = onCancel) { Text(str(R.string.cancel)) }
        }
    }
}
