package com.billtill.app.ui.products

import com.billtill.app.data.ProductSearch
import com.billtill.app.ui.theme.NicknameSize
import com.billtill.app.util.qtyText
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.data.isSoldByMeasure
import com.billtill.app.data.SettingsPrefs
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.billtill.app.data.entity.Product
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.common.LocalProductImage
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.theme.ThemeState
import com.billtill.app.util.Money
import com.billtill.app.util.rememberBarcodeScanner
import kotlinx.coroutines.launch
import android.widget.Toast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductListScreen(
    cartViewModel: CartViewModel,
    /** False for a cashier without the "manage products" permission: no add, edit or categories. */
    canManageProducts: Boolean = true,
    onOpenCart: () -> Unit,
    onAddProduct: () -> Unit,
    onEditProduct: (Long) -> Unit,
    onOpenCategories: () -> Unit = {},
    onOpenLabels: () -> Unit = {},
    onOpenSalesHistory: () -> Unit = {},
    onOpenQuotations: () -> Unit = {}
) {
    val vm = appViewModel { app -> ProductViewModel(app.repository) }
    val allProducts by vm.products.collectAsState()
    val categories by vm.categories.collectAsState()
    val visible = vm.filtered(allProducts)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // A product sold by weight or length asks how much before it goes in the cart.
    var measuringId by rememberSaveable { mutableStateOf<Long?>(null) }
    allProducts.firstOrNull { it.id == measuringId }?.let { product ->
        QuantityDialog(
            product = product,
            inCart = cartViewModel.lines.value
                .filter { it.product?.id == product.id && !it.measured }.sumOf { it.quantity },
            onDismiss = { measuringId = null },
            onAdd = { quantity ->
                cartViewModel.addProduct(product, quantity)
                measuringId = null
            }
        )
    }

    fun asksHowMuch(product: Product) =
        SettingsPrefs.askQuantity(context) && isSoldByMeasure(product.unit)

    val scanToSell = rememberBarcodeScanner { code ->
        if (code != null) {
            scope.launch {
                val product = vm.getProductByBarcode(code)
                if (product != null) {
                    if (asksHowMuch(product)) measuringId = product.id
                    else {
                        cartViewModel.addProduct(product)
                        Toast.makeText(context, str(R.string.added_product, product.name), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    vm.searchQuery = code
                    Toast.makeText(context, str(R.string.no_product_for_barcode), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bill Till") },
                actions = {
                    // Scanning is used while selling, so it stays one tap away.
                    IconButton(onClick = scanToSell) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = str(R.string.scan_barcode))
                    }
                    SellMenu(
                        canManageProducts = canManageProducts,
                        onAddProduct = onAddProduct,
                        onNewQuotation = {
                            if (cartViewModel.exchange != null) {
                                Toast.makeText(context, str(R.string.finish_exchange_first), Toast.LENGTH_SHORT).show()
                            } else {
                                cartViewModel.isQuotationMode = true
                                onOpenCart()
                            }
                        },
                        onOpenQuotations = onOpenQuotations,
                        onOpenSalesHistory = onOpenSalesHistory,
                        onOpenCategories = onOpenCategories,
                        onOpenLabels = onOpenLabels
                    )
                }
            )
        },
        bottomBar = {
            if (cartViewModel.itemCount > 0) {
                Surface(tonalElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenCart)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (cartViewModel.isQuotationMode)
                                    str(R.string.items_in_quotation, cartViewModel.itemCount.qtyText())
                                else
                                    str(R.string.items_in_cart, cartViewModel.itemCount.qtyText()),
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(Money.format(cartViewModel.grandTotal), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            OutlinedTextField(
                value = vm.searchQuery,
                onValueChange = { vm.searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                placeholder = { Text(str(R.string.search_product)) },
                singleLine = true
            )
            if (categories.isNotEmpty()) {
                LazyRowCategoryChips(
                    categories = categories.map { it.id to it.name },
                    selected = vm.selectedCategoryId,
                    onSelect = { vm.selectedCategoryId = it }
                )
            }
            if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        when {
                            allProducts.isNotEmpty() -> str(R.string.no_products_match)
                            canManageProducts -> str(R.string.no_products_add)
                            else -> str(R.string.no_products_ask)
                        }
                    )
                }
            } else {
                // Starred products first, under their own heading. With none
                // starred the grid looks exactly as it did before.
                // A product whose nickname is exactly what was typed comes before them all.
                val (exact, rest) = visible.partition { ProductSearch.isExactNickname(vm.searchQuery, it.nickname) }
                val (favourites, others) = rest.partition { it.isFavorite == true }
                val addToCart: (Product) -> Unit = {
                    if (asksHowMuch(it)) measuringId = it.id else cartViewModel.addProduct(it)
                }
                val edit: (Product) -> Unit = { product ->
                    if (canManageProducts) onEditProduct(product.id)
                    else Toast.makeText(context, str(R.string.edit_needs_permission), Toast.LENGTH_SHORT).show()
                }
                // The star is not on these tiles (it was tapped by accident while
                // selling): a product is starred from its edit screen.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    productTiles(exact, addToCart, edit)
                    if (favourites.isNotEmpty()) {
                        item(key = "header_favourites", span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(str(R.string.favourites))
                        }
                        productTiles(favourites, addToCart, edit)
                        if (others.isNotEmpty()) {
                            item(key = "header_other_products", span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(str(R.string.other_products))
                            }
                        }
                    }
                    productTiles(others, addToCart, edit)
                }
            }
        }
    }
}

/** Asks how much of a measured product to add. The box starts empty. */
@Composable
private fun QuantityDialog(product: Product, inCart: Double, onDismiss: () -> Unit, onAdd: (Double) -> Unit) {
    var text by rememberSaveable(product.id) { mutableStateOf("") }
    var refused by rememberSaveable(product.id) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(product.name) },
        text = {
            Column {
                Text("${Money.format(product.sellPrice)} / ${product.unit}")
                if (inCart > 0) {
                    Text(str(R.string.already_in_cart, "${inCart.qtyText()} ${product.unit}"))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        refused = false
                    },
                    isError = refused,
                    supportingText = if (refused) {
                        { Text(str(R.string.field_needs_number, str(R.string.quantity))) }
                    } else null,
                    label = { Text(str(R.string.quantity_unit, product.unit)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.focusRequester(focus)
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val quantity = text.toAmountOrNull()
                if (quantity != null && quantity > 0) onAdd(quantity) else refused = true
            }) { Text(str(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}

/** The Sell screen's less frequent actions, behind the three dots in the top bar. */
@Composable
private fun SellMenu(
    canManageProducts: Boolean,
    onAddProduct: () -> Unit,
    onNewQuotation: () -> Unit,
    onOpenQuotations: () -> Unit,
    onOpenSalesHistory: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenLabels: () -> Unit
) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun entry(label: String, icon: ImageVector, action: () -> Unit) {
        DropdownMenuItem(
            text = { Text(label) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            onClick = {
                open = false
                action()
            }
        )
    }

    // The box anchors the menu to the button.
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = str(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entry(str(R.string.new_quotation), Icons.Default.RequestQuote, onNewQuotation)
            entry(str(R.string.saved_quotations), Icons.Default.Description, onOpenQuotations)
            HorizontalDivider()
            entry(str(R.string.sales_history), Icons.Default.History, onOpenSalesHistory)
            if (canManageProducts) {
                entry(str(R.string.add_product), Icons.Default.Add, onAddProduct)
                entry(str(R.string.categories), Icons.Default.Sell, onOpenCategories)
                entry(str(R.string.print_labels), Icons.Default.QrCode2, onOpenLabels)
            }
        }
    }
}

private fun LazyGridScope.productTiles(
    list: List<Product>,
    onAdd: (Product) -> Unit,
    onEdit: (Product) -> Unit
) {
    items(list, key = { it.id }) { product ->
        ProductTile(
            product = product,
            onClick = { onAdd(product) },
            onLongClick = { onEdit(product) }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun LazyRowCategoryChips(
    categories: List<Pair<Long, String>>,
    selected: Long?,
    onSelect: (Long?) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(str(R.string.all)) })
        }
        listItems(categories) { (id, name) ->
            FilterChip(selected = selected == id, onClick = { onSelect(id) }, label = { Text(name) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductTile(
    product: Product,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    // High contrast draws each tile's edge, which a shadow alone doesn't show in sunlight.
    val edge = if (ThemeState.highContrast) {
        Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
    } else {
        Modifier
    }
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(edge)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(Modifier.padding(12.dp)) {
            if (product.imageUri != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    LocalProductImage(product.imageUri, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(8.dp))
            }
            val nickname = product.nickname
            if (nickname.isNullOrBlank()) {
                Text(
                    product.name,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
            } else {
                Text(
                    nickname,
                    style = when (ThemeState.nicknameSize) {
                        NicknameSize.SMALL -> MaterialTheme.typography.titleSmall
                        NicknameSize.MEDIUM -> MaterialTheme.typography.titleMedium
                        NicknameSize.LARGE -> MaterialTheme.typography.headlineSmall
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(product.name, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${Money.format(product.sellPrice)} / ${product.unit}",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            if (product.trackStock) {
                Spacer(Modifier.height(4.dp))
                val low = product.stockQty <= product.lowStockThreshold
                Text(
                    str(R.string.stock_qty, product.stockQty.qtyText(), product.unit),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
