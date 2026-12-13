package com.openpos.app.ui.money

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.entity.BorrowedItem
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.ui.sales.PayablesTab
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.trimZeros
import kotlinx.coroutines.launch

/** What this shop has borrowed or owes: money, or items taken from other shops. */
@Composable
internal fun BorrowTab(onOpenReceipt: (Long) -> Unit) {
    var showItems by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = !showItems, onClick = { showItems = false }, label = { Text("Money") })
            FilterChip(selected = showItems, onClick = { showItems = true }, label = { Text("Items from outside") })
        }
        if (showItems) BorrowedItemsList(onOpenReceipt) else PayablesTab()
    }
}

/** What is still to be paid on one open item. */
private fun BorrowedItem.remaining(): Double = (amountOwed - paidAmount).coerceAtLeast(0.0)

private fun BorrowedItem.title(): String = "$itemName × ${quantity.trimZeros()} $unit"

private fun BorrowedItem.state(): String = when {
    settledBy == BorrowedItem.SETTLED_RETURNED -> "Item given back"
    settledAt != null -> "Paid ${Money.format(paidAmount)}"
    amountOwed <= 0.0 -> "Price not entered"
    paidAmount > 0.0 -> "Owe ${Money.format(amountOwed)} · Paid ${Money.format(paidAmount)}"
    else -> "Owe ${Money.format(amountOwed)}"
}

@Composable
private fun BorrowedItemsList(onOpenReceipt: (Long) -> Unit) {
    val repository = openPosApp().repository
    val scope = rememberCoroutineScope()
    val items by remember { repository.observeBorrowedItems() }.collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<Long?>(null) }

    // Open ones first; each group stays newest first.
    val sorted = items.sortedBy { it.settledAt != null }
    val open = items.filter { it.settledAt == null }
    val unpriced = open.count { it.amountOwed <= 0.0 }

    if (showAdd) {
        AddBorrowedItemDialog(
            onDismiss = { showAdd = false },
            onSave = { item ->
                showAdd = false
                scope.launch { repository.addBorrowedItem(item) }
            }
        )
    }
    // Looked up by id each time, so the dialog follows what was just saved.
    items.firstOrNull { it.id == openId }?.let { item ->
        BorrowedItemDialog(item = item, onOpenReceipt = onOpenReceipt, onDismiss = { openId = null })
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (open.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Owed for ${open.size} item(s)", fontWeight = FontWeight.Medium)
                            Text(
                                Money.format(open.sumOf { it.remaining() }),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (unpriced > 0) {
                            Text(
                                "$unpriced of them without a price yet. Tap one to enter it.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                HorizontalDivider()
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No items from outside. A cart item marked \"Sourced from another shop\" " +
                            "appears here once sold, or tap + to add one."
                    )
                }
            } else {
                LazyColumn {
                    items(sorted, key = { it.id }) { item ->
                        ListItem(
                            headlineContent = { Text(item.title(), fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    Text("From ${item.shopName}")
                                    Text(listOfNotNull(DateFmt.full(item.createdAt), item.invoiceNo).joinToString(" · "))
                                    if (!item.note.isNullOrBlank()) Text(item.note)
                                    Text(
                                        item.state(),
                                        color = if (item.settledAt == null) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            modifier = Modifier.clickable { openId = item.id }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add item from outside")
        }
    }
}

/** One item: set its price, pay it, give it back, open its bill or delete it. */
@Composable
private fun BorrowedItemDialog(item: BorrowedItem, onOpenReceipt: (Long) -> Unit, onDismiss: () -> Unit) {
    val repository = openPosApp().repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var priceText by remember(item.id, item.amountOwed) {
        mutableStateOf(if (item.amountOwed > 0.0) item.amountOwed.trimZeros() else "")
    }
    var payText by remember(item.id, item.paidAmount) { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val isOpen = item.settledAt == null

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this record?") },
            text = { Text("${item.title()} from ${item.shopName} will be removed from the list. The bill is not changed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDismiss()
                    scope.launch { repository.deleteBorrowedItem(item) }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.title()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("From ${item.shopName}")
                Text(DateFmt.full(item.createdAt), style = MaterialTheme.typography.bodySmall)
                if (!item.note.isNullOrBlank()) Text(item.note)
                Text(item.state(), fontWeight = FontWeight.Bold)
                item.settledAt?.let {
                    Text("Settled ${DateFmt.full(it)}", style = MaterialTheme.typography.bodySmall)
                }

                if (isOpen) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Total amount we owe for it") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = (priceText.toDoubleOrNull() ?: 0.0) > 0.0,
                        onClick = {
                            val amount = priceText.toDoubleOrNull() ?: return@TextButton
                            scope.launch { repository.setBorrowedAmount(item.id, amount) }
                        }
                    ) { Text("Save amount") }

                    if (item.remaining() > 0.0) {
                        OutlinedTextField(
                            value = payText,
                            onValueChange = { payText = it },
                            label = { Text("Paying now (${Money.format(item.remaining())} left)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            enabled = (payText.toDoubleOrNull() ?: 0.0) > 0.0,
                            onClick = {
                                val amount = payText.toDoubleOrNull() ?: return@TextButton
                                payText = ""
                                scope.launch { repository.payBorrowedItem(item.id, amount) }
                            }
                        ) { Text("Record payment") }
                    }

                    OutlinedButton(
                        onClick = { scope.launch { repository.markBorrowedReturned(item.id) } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("We gave the same item back") }
                }

                item.invoiceNo?.let { invoiceNo ->
                    TextButton(onClick = {
                        scope.launch {
                            val saleId = repository.saleIdForInvoice(invoiceNo)
                            if (saleId != null) {
                                onDismiss()
                                onOpenReceipt(saleId)
                            } else {
                                Toast.makeText(context, "That bill isn't on this phone", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text("Open bill $invoiceNo") }
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete record", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun AddBorrowedItemDialog(onDismiss: () -> Unit, onSave: (BorrowedItem) -> Unit) {
    var shop by remember { mutableStateOf("") }
    var itemName by remember { mutableStateOf("") }
    var quantityText by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("pcs") }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val quantity = quantityText.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Item from outside") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(shop, { shop = it }, label = { Text("From which shop / person*") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(itemName, { itemName = it }, label = { Text("Item*") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        quantityText, { quantityText = it },
                        label = { Text("Quantity*") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        unit, { unit = it },
                        label = { Text("Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    amountText, { amountText = it },
                    label = { Text("Total amount we owe (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, label = { Text("Details / note") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = shop.isNotBlank() && itemName.isNotBlank() && quantity > 0.0,
                onClick = {
                    onSave(
                        BorrowedItem(
                            shopName = shop.trim(),
                            itemName = itemName.trim(),
                            quantity = quantity,
                            unit = unit.trim().ifBlank { "pcs" },
                            amountOwed = (amountText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                            note = note.trim().ifBlank { null },
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
