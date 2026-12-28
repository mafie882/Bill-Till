package com.billtill.app.ui.inventory

import com.billtill.app.util.toAmountOrNull
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.StockMovement
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.products.ProductViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.qtyText
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    /** False for a cashier without the "restock" permission: stock is shown, but can't be added. */
    canRestock: Boolean = true,
    /** False for a cashier without the "correct stock counts" permission. */
    canCorrectStock: Boolean = true
) {
    val vm = appViewModel { app -> ProductViewModel(app.repository) }
    val products by vm.products.collectAsState()
    val movements by vm.recentMovements.collectAsState()
    val tracked = products.filter { it.isActive && it.trackStock }
    // The product behind an open dialog is found again by id (a Product can't go in a Bundle).
    var restockId by rememberSaveable { mutableStateOf<Long?>(null) }
    var countId by rememberSaveable { mutableStateOf<Long?>(null) }
    val restockTarget = products.firstOrNull { it.id == restockId }
    val countTarget = products.firstOrNull { it.id == countId }
    var tab by rememberSaveable { mutableStateOf(0) }

    Scaffold(topBar = { TopAppBar(title = { Text(str(R.string.inventory)) }) }) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(str(R.string.all_stock)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(str(R.string.low_stock)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(str(R.string.history)) })
            }

            val list = if (tab == 0) tracked else tracked.filter { it.stockQty <= it.lowStockThreshold }

            if (tab == 2) {
                StockHistory(movements, products)
            } else if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (tab == 1) str(R.string.nothing_low) else str(R.string.no_tracked_products))
                }
            } else {
                LazyColumn {
                    items(list, key = { it.id }) { product ->
                        val low = product.stockQty <= product.lowStockThreshold
                        ListItem(
                            headlineContent = { Text(product.name) },
                            supportingContent = {
                                Text(
                                    str(R.string.on_hand, product.stockQty.qtyText(), product.unit),
                                    color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (canCorrectStock) {
                                        TextButton(onClick = { countId = product.id }) { Text(str(R.string.count)) }
                                    }
                                    if (canRestock) {
                                        OutlinedButton(onClick = { restockId = product.id }) {
                                            Text(str(R.string.restock))
                                        }
                                    }
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    restockTarget?.let { product ->
        RestockDialog(
            product = product,
            onDismiss = { restockId = null },
            onConfirm = { qty, note ->
                vm.restock(product, qty, note)
                restockId = null
            }
        )
    }

    countTarget?.let { target ->
        // Follow the live row, so a sale made while the dialog is open shows up in "In the app now".
        val live = products.firstOrNull { it.id == target.id } ?: target
        StockCountDialog(
            product = live,
            onDismiss = { countId = null },
            onConfirm = { counted, note ->
                vm.adjustStock(live, counted, note)
                countId = null
            }
        )
    }
}

@Composable
private fun RestockDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (Double, String?) -> Unit
) {
    var qtyText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    // Set by a press of Add that had nothing it could add.
    var refused by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.restock_name, product.name)) },
        text = {
            Column {
                Text(str(R.string.current_stock, product.stockQty.qtyText()), fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it; refused = false },
                    label = { Text(str(R.string.qty_to_add)) },
                    isError = refused,
                    supportingText = if (refused) {
                        { Text(str(R.string.enter_quantity)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(str(R.string.note_supplier)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val qty = qtyText.toAmountOrNull() ?: 0.0
                if (qty > 0) onConfirm(qty, note.ifBlank { null }) else refused = true
            }) { Text(str(R.string.add_stock)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}

/** Why a count is being corrected; the label is saved at the start of the stock movement's note. */
private val COUNT_REASONS = listOf("Stock count", "Damaged", "Lost / stolen", "Expired", "Other")

/**
 * Sets a product's stock to the number actually on the shelf. The difference
 * is logged as an "Adjustment" movement with the reason and note, so it shows
 * on the History tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StockCountDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var countText by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf(COUNT_REASONS.first()) }
    var note by rememberSaveable { mutableStateOf("") }

    val counted = countText.trim().toAmountOrNull()
    val valid = counted != null && counted >= 0
    val change = if (valid) counted!! - product.stockQty else 0.0
    val unchanged = valid && abs(change) < 0.0005

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.correct_stock, product.name)) },
        text = {
            Column {
                Text(
                    str(R.string.in_app_now, product.stockQty.qtyText(), product.unit),
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = countText,
                    onValueChange = { countText = it },
                    label = { Text(str(R.string.actual_qty)) },
                    suffix = { Text(product.unit) },
                    singleLine = true,
                    isError = countText.isNotBlank() && !valid,
                    supportingText = {
                        when {
                            countText.isBlank() -> Text(str(R.string.type_counted))
                            !valid -> Text(str(R.string.enter_zero_or_more))
                            unchanged -> Text(str(R.string.matches_app))
                            else -> Text(
                                str(R.string.change_qty, if (change > 0) "+" else "−", abs(change).qtyText(), product.unit),
                                color = if (change < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.reason), style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(COUNT_REASONS) { r ->
                        FilterChip(
                            selected = reason == r,
                            onClick = { reason = r },
                            label = { Text(StoredText.countReason(r)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(str(R.string.note_optional)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !unchanged,
                onClick = {
                    val fullNote = if (note.isBlank()) reason else "$reason: ${note.trim()}"
                    onConfirm(counted!!, fullNote)
                }
            ) { Text(str(R.string.save_count)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}

/** Recent stock movements, newest first: sales, returns, restocks and count corrections. */
@Composable
private fun StockHistory(movements: List<StockMovement>, products: List<Product>) {
    if (movements.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(str(R.string.no_stock_changes))
        }
        return
    }
    val unitById = remember(products) { products.associate { it.id to it.unit } }
    LazyColumn {
        items(movements, key = { it.id }) { m ->
            val unit = unitById[m.productId].orEmpty()
            val sign = if (m.changeQty > 0) "+" else "−"
            ListItem(
                headlineContent = { Text(m.productName) },
                supportingContent = {
                    val reason = StoredText.stockReason(m.reason)
                    val note = m.note?.takeIf { it.isNotBlank() }?.let { StoredText.movementNote(m.reason, it) }
                    Text(
                        listOfNotNull(reason, note, DateFmt.full(m.createdAt))
                            .joinToString(" · ")
                    )
                },
                trailingContent = {
                    Text(
                        "$sign${abs(m.changeQty).qtyText()} $unit".trim(),
                        fontWeight = FontWeight.Medium,
                        color = if (m.changeQty < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            )
            HorizontalDivider()
        }
    }
}
