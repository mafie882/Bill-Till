package com.openpos.app.ui.products

import com.openpos.app.util.qtyText
import com.openpos.app.R
import com.openpos.app.i18n.str
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.openpos.app.data.entity.Product
import com.openpos.app.ui.cart.CartViewModel
import com.openpos.app.ui.common.LocalProductImage
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.util.Money
import com.openpos.app.util.rememberBarcodeScanner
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
    onOpenSalesHistory: () -> Unit = {},
    onOpenQuotations: () -> Unit = {}
) {
    val vm = appViewModel { app -> ProductViewModel(app.repository) }
    val allProducts by vm.products.collectAsState()
    val categories by vm.categories.collectAsState()
    val visible = vm.filtered(allProducts)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val scanToSell = rememberBarcodeScanner { code ->
        if (code != null) {
            scope.launch {
                val product = vm.getProductByBarcode(code)
                if (product != null) {
                    cartViewModel.addProduct(product)
                    Toast.makeText(context, str(R.string.added_product, product.name), Toast.LENGTH_SHORT).show()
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
                title = { Text("OpenPOS") },
                actions = {
                    IconButton(onClick = scanToSell) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = str(R.string.scan_barcode))
                    }
                    IconButton(onClick = onOpenSalesHistory) {
                        Icon(Icons.Default.History, contentDescription = str(R.string.sales_history))
                    }
                    if (canManageProducts) {
                        IconButton(onClick = onOpenCategories) {
                            Icon(Icons.Default.Sell, contentDescription = str(R.string.categories))
                        }
                    }
                    IconButton(onClick = onOpenQuotations) {
                        Icon(Icons.Default.Description, contentDescription = str(R.string.saved_quotations))
                    }
                    IconButton(onClick = {
                        if (cartViewModel.exchange != null) {
                            Toast.makeText(context, str(R.string.finish_exchange_first), Toast.LENGTH_SHORT).show()
                        } else {
                            cartViewModel.isQuotationMode = true
                            onOpenCart()
                        }
                    }) {
                        Icon(Icons.Default.RequestQuote, contentDescription = str(R.string.new_quotation))
                    }
                }
            )
        },
        floatingActionButton = {
            if (canManageProducts) {
                FloatingActionButton(onClick = onAddProduct) {
                    Icon(Icons.Default.Add, contentDescription = str(R.string.add_product))
                }
            }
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
                                    str(R.string.items_in_quotation, cartViewModel.itemCount.toInt())
                                else
                                    str(R.string.items_in_cart, cartViewModel.itemCount.toInt()),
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
                val (favourites, others) = visible.partition { it.isFavorite == true }
                val addToCart: (Product) -> Unit = { cartViewModel.addProduct(it) }
                val edit: (Product) -> Unit = { product ->
                    if (canManageProducts) onEditProduct(product.id)
                    else Toast.makeText(context, str(R.string.edit_needs_permission), Toast.LENGTH_SHORT).show()
                }
                // Starring changes the product list, so only those who may edit products can do it.
                val toggleFavorite: ((Product) -> Unit)? = if (canManageProducts) {
                    { product: Product -> vm.setFavorite(product, product.isFavorite != true) }
                } else {
                    null
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (favourites.isNotEmpty()) {
                        item(key = "header_favourites", span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(str(R.string.favourites))
                        }
                        productTiles(favourites, addToCart, edit, toggleFavorite)
                        if (others.isNotEmpty()) {
                            item(key = "header_other_products", span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(str(R.string.other_products))
                            }
                        }
                    }
                    productTiles(others, addToCart, edit, toggleFavorite)
                }
            }
        }
    }
}

private fun LazyGridScope.productTiles(
    list: List<Product>,
    onAdd: (Product) -> Unit,
    onEdit: (Product) -> Unit,
    /** Null when this person may not star products: the tile then has no star. */
    onToggleFavorite: ((Product) -> Unit)?
) {
    items(list, key = { it.id }) { product ->
        ProductTile(
            product = product,
            onClick = { onAdd(product) },
            onLongClick = { onEdit(product) },
            onToggleFavorite = if (onToggleFavorite == null) null else ({ onToggleFavorite(product) })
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
    onLongClick: () -> Unit,
    onToggleFavorite: (() -> Unit)?
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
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
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    product.name,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                if (onToggleFavorite != null) {
                    val starred = product.isFavorite == true
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (starred) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = str(if (starred) R.string.remove_favourite else R.string.add_favourite),
                            tint = if (starred) Color(0xFFF5A623) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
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
