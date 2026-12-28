package com.billtill.app.ui.money

import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.i18n.str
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
import com.billtill.app.data.entity.BorrowedItem
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.ui.sales.PayablesTab
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.trimZeros
import com.billtill.app.util.qtyText
import kotlinx.coroutines.launch

/** What this shop has borrowed or owes: money, or items taken from other shops. */
@Composable
internal fun BorrowTab(onOpenReceipt: (Long) -> Unit, canDelete: Boolean) {
    var showItems by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = !showItems, onClick = { showItems = false }, label = { Text(str(R.string.money)) })
            FilterChip(selected = showItems, onClick = { showItems = true }, label = { Text(str(R.string.items_from_outside)) })
        }
        if (showItems) BorrowedItemsList(onOpenReceipt, canDelete) else PayablesTab(canDelete)
    }
}

/** What is still to be paid on one open item. */
private fun BorrowedItem.remaining(): Double = (amountOwed - paidAmount).coerceAtLeast(0.0)

private fun BorrowedItem.title(): String = "$itemName × ${quantity.qtyText()} $unit"

private fun BorrowedItem.state(): String = when {
    settledBy == BorrowedItem.SETTLED_RETURNED -> str(R.string.item_given_back)
    settledAt != null -> str(R.string.paid_amount, Money.format(paidAmount))
    amountOwed <= 0.0 -> str(R.string.price_not_entered)
    paidAmount > 0.0 -> str(R.string.owe_and_paid, Money.format(amountOwed), Money.format(paidAmount))
    else -> str(R.string.owe_amount, Money.format(amountOwed))
}

@Composable
private fun BorrowedItemsList(onOpenReceipt: (Long) -> Unit, canDelete: Boolean) {
    val repository = billTillApp().repository
    val scope = rememberCoroutineScope()
    val items by remember { repository.observeBorrowedItems() }.collectAsState(initial = emptyList())
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }

    // Open ones first; each group stays newest first.
    val sorted = items.sortedBy { it.settledAt != null }
    val open = items.filter { it.settledAt == null }
    val unpriced = open.count { it.amountOwed <= 0.0 }

    if (showAdd) {
        AddBorrowedItemDialog(
            onDismiss = { showAdd = false },
            onSave = { item ->
                // A second tap can land before the dialog is gone; save only once.
                if (showAdd) {
                    showAdd = false
                    scope.launch { repository.addBorrowedItem(item) }
                }
            }
        )
    }
    // Looked up by id each time, so the dialog follows what was just saved.
    items.firstOrNull { it.id == openId }?.let { item ->
        BorrowedItemDialog(item = item, canDelete = canDelete, onOpenReceipt = onOpenReceipt, onDismiss = { openId = null })
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (open.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(str(R.string.owed_for_items, open.size), fontWeight = FontWeight.Medium)
                            Text(
                                Money.format(open.sumOf { it.remaining() }),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (unpriced > 0) {
                            Text(
                                str(R.string.unpriced_count, unpriced),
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
                        str(R.string.no_outside_items)
                    )
                }
            } else {
                LazyColumn {
                    items(sorted, key = { it.id }) { item ->
                        ListItem(
                            headlineContent = { Text(item.title(), fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    Text(str(R.string.from_name, item.shopName))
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
            Icon(Icons.Default.Add, contentDescription = str(R.string.add_outside_item))
        }
    }
}

/** One item: set its price, pay it, give it back, open its bill or delete it. */
@Composable
private fun BorrowedItemDialog(item: BorrowedItem, canDelete: Boolean, onOpenReceipt: (Long) -> Unit, onDismiss: () -> Unit) {
    val repository = billTillApp().repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var priceText by rememberSaveable(item.id, item.amountOwed) {
        mutableStateOf(if (item.amountOwed > 0.0) item.amountOwed.trimZeros() else "")
    }
    var payText by rememberSaveable(item.id, item.paidAmount) { mutableStateOf("") }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val isOpen = item.settledAt == null

    if (confirmDelete && canDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(str(R.string.delete_record_q)) },
            text = { Text(str(R.string.delete_outside_explain, item.title(), item.shopName)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDismiss()
                    scope.launch { repository.deleteBorrowedItem(item) }
                }) { Text(str(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(str(R.string.cancel)) } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.title()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(str(R.string.from_name, item.shopName))
                Text(DateFmt.full(item.createdAt), style = MaterialTheme.typography.bodySmall)
                if (!item.note.isNullOrBlank()) Text(item.note)
                Text(item.state(), fontWeight = FontWeight.Bold)
                item.settledAt?.let {
                    Text(str(R.string.settled_on, DateFmt.full(it)), style = MaterialTheme.typography.bodySmall)
                }

                if (isOpen) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text(str(R.string.total_we_owe_for_it)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = (priceText.toAmountOrNull() ?: 0.0) > 0.0,
                        onClick = {
                            val amount = priceText.toAmountOrNull() ?: return@TextButton
                            scope.launch { repository.setBorrowedAmount(item.id, amount) }
                        }
                    ) { Text(str(R.string.save_amount)) }

                    if (item.remaining() > 0.0) {
                        OutlinedTextField(
                            value = payText,
                            onValueChange = { payText = it },
                            label = { Text(str(R.string.paying_now_left, Money.format(item.remaining()))) },
                            isError = (payText.toAmountOrNull() ?: 0.0) > item.remaining() + 0.009,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            enabled = (payText.toAmountOrNull() ?: 0.0).let { it > 0.0 && it <= item.remaining() + 0.009 },
                            onClick = {
                                val amount = payText.toAmountOrNull() ?: return@TextButton
                                payText = ""
                                scope.launch { repository.payBorrowedItem(item.id, amount) }
                            }
                        ) { Text(str(R.string.record_payment)) }
                    }

                    OutlinedButton(
                        onClick = { scope.launch { repository.markBorrowedReturned(item.id) } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(str(R.string.gave_item_back)) }
                }

                item.invoiceNo?.let { invoiceNo ->
                    TextButton(onClick = {
                        scope.launch {
                            val saleId = repository.saleIdForInvoice(invoiceNo)
                            if (saleId != null) {
                                onDismiss()
                                onOpenReceipt(saleId)
                            } else {
                                Toast.makeText(context, str(R.string.bill_not_here), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text(str(R.string.open_bill, invoiceNo)) }
                }
                if (canDelete) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(str(R.string.delete_record), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.close)) } }
    )
}

@Composable
private fun AddBorrowedItemDialog(onDismiss: () -> Unit, onSave: (BorrowedItem) -> Unit) {
    var shop by rememberSaveable { mutableStateOf("") }
    var itemName by rememberSaveable { mutableStateOf("") }
    var quantityText by rememberSaveable { mutableStateOf("1") }
    var unit by rememberSaveable { mutableStateOf("pcs") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val quantity = quantityText.toAmountOrNull() ?: 0.0
    // Never saved as 0 without a word.
    val amountUnreadable = amountText.isNotBlank() && amountText.toAmountOrNull() == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.outside_item_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(shop, { shop = it }, label = { Text(str(R.string.from_shop_required)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(itemName, { itemName = it }, label = { Text(str(R.string.item_required)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        quantityText, { quantityText = it },
                        label = { Text(str(R.string.quantity_required)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        unit, { unit = it },
                        label = { Text(str(R.string.unit)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    amountText, { amountText = it },
                    label = { Text(str(R.string.total_we_owe_optional)) },
                    isError = amountUnreadable,
                    supportingText = if (amountUnreadable) {
                        { Text(str(R.string.field_needs_number, str(R.string.total_we_owe_optional))) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, label = { Text(str(R.string.details_note)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = shop.isNotBlank() && itemName.isNotBlank() && quantity > 0.0 && !amountUnreadable,
                onClick = {
                    onSave(
                        BorrowedItem(
                            shopName = shop.trim(),
                            itemName = itemName.trim(),
                            quantity = quantity,
                            unit = unit.trim().ifBlank { "pcs" },
                            amountOwed = (amountText.toAmountOrNull() ?: 0.0).coerceAtLeast(0.0),
                            note = note.trim().ifBlank { null },
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
