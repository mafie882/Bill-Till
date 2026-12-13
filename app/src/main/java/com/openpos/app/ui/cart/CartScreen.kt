package com.openpos.app.ui.cart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.ChargeLine
import com.openpos.app.data.ChargeType
import com.openpos.app.ui.customers.CustomerNameField
import com.openpos.app.util.Money
import com.openpos.app.util.trimZeros

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onCheckout: () -> Unit,
    onOpenHeldOrders: () -> Unit = {}
) {
    val lines by cartViewModel.lines
    var showHoldDialog by remember { mutableStateOf(false) }
    var editingQtyIndex by remember { mutableStateOf<Int?>(null) }
    var editingNoteIndex by remember { mutableStateOf<Int?>(null) }
    var showAddCharge by remember { mutableStateOf(false) }

    if (showHoldDialog) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showHoldDialog = false },
            title = { Text("Hold this order") },
            text = {
                Column {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Label (e.g. \"Table 4\")") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    CustomerNameField(
                        cartViewModel = cartViewModel,
                        label = "Customer (optional)",
                        modifier = Modifier.fillMaxWidth(),
                        onPicked = { if (label.isBlank()) label = it.name }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showHoldDialog = false
                    cartViewModel.holdCurrentOrder(label, onDone = onBack)
                }) { Text("Hold") }
            },
            dismissButton = {
                TextButton(onClick = { showHoldDialog = false }) { Text("Cancel") }
            }
        )
    }

    editingQtyIndex?.let { index ->
        val line = lines.getOrNull(index)
        if (line != null) {
            var text by remember(index) { mutableStateOf(line.quantity.trimZeros()) }
            AlertDialog(
                onDismissRequest = { editingQtyIndex = null },
                title = { Text("Quantity") },
                text = {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Quantity (${line.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val qty = text.toDoubleOrNull()
                        if (qty != null && qty > 0) cartViewModel.setQuantity(index, qty)
                        editingQtyIndex = null
                    }) { Text("Set") }
                },
                dismissButton = {
                    TextButton(onClick = { editingQtyIndex = null }) { Text("Cancel") }
                }
            )
        }
    }

    var showBillNote by remember { mutableStateOf(false) }
    if (showBillNote) {
        var draft by remember { mutableStateOf(cartViewModel.note) }
        AlertDialog(
            onDismissRequest = { showBillNote = false },
            title = { Text("Additional information") },
            text = {
                Column {
                    Text(
                        if (cartViewModel.isQuotationMode) "Printed on the quotation."
                        else "Printed on the bill.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Warranty, delivery address, serial number, …") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    cartViewModel.note = draft.trim()
                    showBillNote = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showBillNote = false }) { Text("Cancel") } }
        )
    }

    editingNoteIndex?.let { index ->
        val line = lines.getOrNull(index)
        if (line != null) {
            var text by remember(index) { mutableStateOf(line.note ?: "") }
            var sourcedFrom by remember(index) { mutableStateOf(line.sourcedFromShop ?: "") }
            var costText by remember(index) { mutableStateOf(line.sourcedCost?.trimZeros() ?: "") }
            AlertDialog(
                onDismissRequest = { editingNoteIndex = null },
                title = { Text("Description for ${line.name}") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Shown on the printed/shared receipt") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = sourcedFrom,
                            onValueChange = { sourcedFrom = it },
                            label = { Text("Sourced from another shop? (optional)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (sourcedFrom.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = costText,
                                onValueChange = { costText = it },
                                label = { Text("Amount we owe them for it (optional)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            "Fill this in if our stock ran out and this item came from a " +
                                "nearby shop instead. It is never printed. After the sale it is listed " +
                                "under Money → Borrow → Items from outside.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        cartViewModel.setLineNote(index, text)
                        cartViewModel.setLineSourcedFrom(index, sourcedFrom, costText.toDoubleOrNull())
                        editingNoteIndex = null
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { editingNoteIndex = null }) { Text("Cancel") }
                }
            )
        }
    }

    if (showAddCharge) {
        AddChargeDialog(
            onDismiss = { showAddCharge = false },
            onAdd = {
                cartViewModel.addExtraCharge(it)
                showAddCharge = false
            }
        )
    }

    val quotationMode = cartViewModel.isQuotationMode

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (quotationMode) "New quotation" else "Cart") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (!quotationMode) {
                        IconButton(onClick = onOpenHeldOrders) {
                            Icon(Icons.Default.PauseCircle, contentDescription = "Held orders")
                        }
                    }
                    if (lines.isNotEmpty()) {
                        // A held order couldn't remember the return, so no holding mid-exchange.
                        if (!quotationMode && cartViewModel.exchange == null) {
                            TextButton(onClick = { showHoldDialog = true }) { Text("Hold") }
                        }
                        TextButton(onClick = { cartViewModel.clearCart() }) { Text("Clear") }
                    }
                }
            )
        },
        bottomBar = {
            if (lines.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Column(Modifier.padding(16.dp)) {
                        TotalsRow("Subtotal", cartViewModel.subTotal)
                        TotalsRow("Tax", cartViewModel.taxTotal)
                        TotalsRow("Discount", -cartViewModel.orderDiscount)
                        if (cartViewModel.extraCharges.isNotEmpty()) {
                            TotalsRow("Extra charges", cartViewModel.extraChargesTotal)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        TotalsRow("Total", cartViewModel.rawTotal, bold = true)
                        cartViewModel.exchange?.let { exchange ->
                            val total = cartViewModel.grandTotal
                            TotalsRow("Returned (${exchange.invoiceNo})", -exchange.available)
                            val giveBack = exchange.giveBack(total)
                            if (giveBack > 0) TotalsRow("To give back", giveBack, bold = true)
                            else TotalsRow("To pay", exchange.toPay(total), bold = true)
                        }
                        Spacer(Modifier.height(12.dp))
                        if (quotationMode) {
                            Button(
                                onClick = { cartViewModel.saveAsQuotation(onDone = onBack) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save quotation")
                            }
                        } else {
                            Button(onClick = onCheckout, modifier = Modifier.fillMaxWidth()) {
                                Text("Proceed to checkout")
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Cart is empty. Go back and tap a product to add it.")
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                if (quotationMode) {
                    item {
                        CustomerNameField(
                            cartViewModel = cartViewModel,
                            label = "Quotation for (optional)",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        HorizontalDivider()
                    }
                }
                items(lines.size) { index ->
                    val line = lines[index]
                    ListItem(
                        headlineContent = { Text(line.name, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = {
                                        cartViewModel.setQuantity(index, line.quantity - 1)
                                    }) { Text("–", style = MaterialTheme.typography.titleLarge) }
                                    Text(
                                        "${line.quantity.trimZeros()} ${line.unit}",
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .clickable { editingQtyIndex = index }
                                    )
                                    IconButton(onClick = {
                                        cartViewModel.setQuantity(index, line.quantity + 1)
                                    }) { Text("+", style = MaterialTheme.typography.titleLarge) }
                                    Spacer(Modifier.width(4.dp))
                                    Text("× ${Money.format(line.unitPrice)}")
                                    IconButton(onClick = { editingNoteIndex = index }) {
                                        Icon(
                                            Icons.Default.EditNote,
                                            contentDescription = "Add description",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (!line.note.isNullOrBlank()) {
                                    Text(
                                        line.note!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                line.sourcedFromShop?.let { shop ->
                                    val owe = line.sourcedCost?.let { " · we owe ${Money.format(it)}" } ?: ""
                                    Text(
                                        "From outside: $shop$owe (not printed)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Money.format(line.total), fontWeight = FontWeight.Bold)
                                IconButton(onClick = { cartViewModel.removeLine(index) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove")
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }

                item {
                    Column(Modifier.padding(16.dp)) {
                        Text("Extra charges", style = MaterialTheme.typography.titleSmall)
                        cartViewModel.extraCharges.forEachIndexed { i, charge ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val desc = if (charge.type == ChargeType.PERCENT) {
                                    "${charge.label} (${charge.value.trimZeros()}%)"
                                } else {
                                    charge.label
                                }
                                Text(desc)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Money.format(charge.resolve(cartViewModel.subTotal)))
                                    IconButton(onClick = { cartViewModel.removeExtraCharge(i) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove charge")
                                    }
                                }
                            }
                        }
                        TextButton(onClick = { showAddCharge = true }) {
                            Text("+ Add charge (labour, delivery, VAT, …)")
                        }
                        if (cartViewModel.note.isBlank()) {
                            TextButton(onClick = { showBillNote = true }) {
                                Text("+ Add additional information")
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { showBillNote = true }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text("Additional information (tap to edit)", style = MaterialTheme.typography.titleSmall)
                                Text(cartViewModel.note, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddChargeDialog(
    onDismiss: () -> Unit,
    onAdd: (ChargeLine) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ChargeType.FIXED) }
    var value by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add extra charge") },
        text = {
            Column {
                OutlinedTextField(
                    label, { label = it },
                    label = { Text("Label (e.g. \"Labour\", \"Delivery\")") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == ChargeType.FIXED, onClick = { type = ChargeType.FIXED }, label = { Text("Fixed amount") })
                    FilterChip(selected = type == ChargeType.PERCENT, onClick = { type = ChargeType.PERCENT }, label = { Text("% of subtotal") })
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value, { value = it },
                    label = { Text(if (type == ChargeType.PERCENT) "Percent" else "Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank() && (value.toDoubleOrNull() ?: 0.0) > 0,
                onClick = {
                    onAdd(ChargeLine(label.trim(), type, value.toDoubleOrNull() ?: 0.0))
                }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TotalsRow(label: String, amount: Double, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(
            Money.format(amount),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
        )
    }
}
