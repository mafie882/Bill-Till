package com.billtill.app.ui.cart

import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeType
import com.billtill.app.data.ChargeNames
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.docStr
import com.billtill.app.ui.customers.CustomerNameField
import com.billtill.app.util.Money
import com.billtill.app.util.trimZeros
import com.billtill.app.util.qtyText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onCheckout: () -> Unit,
    onOpenHeldOrders: () -> Unit = {}
) {
    val lines by cartViewModel.lines
    var showHoldDialog by rememberSaveable { mutableStateOf(false) }
    var editingQtyIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var editingNoteIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showAddCharge by rememberSaveable { mutableStateOf(false) }

    if (showHoldDialog) {
        var label by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showHoldDialog = false },
            title = { Text(str(R.string.hold_order_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(str(R.string.hold_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    CustomerNameField(
                        cartViewModel = cartViewModel,
                        label = str(R.string.customer_optional),
                        modifier = Modifier.fillMaxWidth(),
                        onPicked = { if (label.isBlank()) label = it.name }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showHoldDialog = false
                    cartViewModel.holdCurrentOrder(label, onDone = onBack)
                }) { Text(str(R.string.hold)) }
            },
            dismissButton = {
                TextButton(onClick = { showHoldDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    editingQtyIndex?.let { index ->
        val line = lines.getOrNull(index)
        if (line != null) {
            // Starts empty, so a new quantity is typed without erasing the old one.
            var text by rememberSaveable(index) { mutableStateOf("") }
            // Set on a figure that can't be used says so, instead of closing with the old quantity.
            var refused by rememberSaveable(index) { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { editingQtyIndex = null },
                title = { Text(str(R.string.quantity)) },
                text = {
                    Column {
                    // Outside the box: a faint figure inside it looked like text that couldn't be edited.
                    Text("${line.name}: ${line.quantity.qtyText()} ${line.unit}")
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
                        label = { Text(str(R.string.quantity_unit, line.unit)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val qty = text.toAmountOrNull()
                        when {
                            // Nothing typed keeps the quantity as it is.
                            text.isBlank() -> editingQtyIndex = null
                            qty != null && qty > 0 -> {
                                cartViewModel.setQuantity(index, qty)
                                editingQtyIndex = null
                            }
                            else -> refused = true
                        }
                    }) { Text(str(R.string.set)) }
                },
                dismissButton = {
                    TextButton(onClick = { editingQtyIndex = null }) { Text(str(R.string.cancel)) }
                }
            )
        }
    }

    var showBillNote by rememberSaveable { mutableStateOf(false) }
    if (showBillNote) {
        var draft by rememberSaveable { mutableStateOf(cartViewModel.note) }
        AlertDialog(
            onDismissRequest = { showBillNote = false },
            title = { Text(str(R.string.additional_info)) },
            text = {
                Column {
                    Text(
                        if (cartViewModel.isQuotationMode) str(R.string.printed_on_quotation)
                        else str(R.string.printed_on_bill),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(str(R.string.additional_info_hint)) },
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
                }) { Text(str(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { showBillNote = false }) { Text(str(R.string.cancel)) } }
        )
    }

    editingNoteIndex?.let { index ->
        val line = lines.getOrNull(index)
        if (line != null) {
            var text by rememberSaveable(index) { mutableStateOf(line.note ?: "") }
            var sourcedFrom by rememberSaveable(index) { mutableStateOf(line.sourcedFromShop ?: "") }
            var costText by rememberSaveable(index) { mutableStateOf(line.sourcedCost?.trimZeros() ?: "") }
            AlertDialog(
                onDismissRequest = { editingNoteIndex = null },
                title = { Text(str(R.string.description_for, line.name)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text(str(R.string.shown_on_receipt)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = sourcedFrom,
                            onValueChange = { sourcedFrom = it },
                            label = { Text(str(R.string.sourced_from_q)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (sourcedFrom.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = costText,
                                onValueChange = { costText = it },
                                label = { Text(str(R.string.amount_we_owe_optional)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            str(R.string.sourced_explain_new),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        cartViewModel.setLineNote(index, text)
                        cartViewModel.setLineSourcedFrom(index, sourcedFrom, costText.toAmountOrNull())
                        editingNoteIndex = null
                    }) { Text(str(R.string.save)) }
                },
                dismissButton = {
                    TextButton(onClick = { editingNoteIndex = null }) { Text(str(R.string.cancel)) }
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
                title = { Text(if (quotationMode) str(R.string.new_quotation) else str(R.string.cart)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                },
                actions = {
                    // The way out of quotation mode that keeps what's in the cart,
                    // and works with an empty cart too.
                    if (quotationMode) {
                        TextButton(onClick = { cartViewModel.isQuotationMode = false }) {
                            Text(str(R.string.switch_to_sale))
                        }
                    }
                    if (!quotationMode) {
                        IconButton(onClick = onOpenHeldOrders) {
                            Icon(Icons.Default.PauseCircle, contentDescription = str(R.string.held_orders))
                        }
                    }
                    if (lines.isNotEmpty()) {
                        // A held order couldn't remember the return, so no holding mid-exchange.
                        if (!quotationMode && cartViewModel.exchange == null) {
                            TextButton(onClick = { showHoldDialog = true }) { Text(str(R.string.hold)) }
                        }
                        TextButton(onClick = { cartViewModel.clearCart() }) { Text(str(R.string.clear)) }
                    }
                }
            )
        },
        bottomBar = {
            if (lines.isNotEmpty()) {
                Surface(tonalElevation = 4.dp) {
                    Column(Modifier.padding(16.dp)) {
                        TotalsRow(str(R.string.subtotal), cartViewModel.subTotal)
                        TotalsRow(str(R.string.tax), cartViewModel.taxTotal)
                        TotalsRow(str(R.string.discount), -cartViewModel.appliedDiscount)
                        if (cartViewModel.extraCharges.isNotEmpty()) {
                            TotalsRow(str(R.string.extra_charges), cartViewModel.extraChargesTotal)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        TotalsRow(str(R.string.total), cartViewModel.rawTotal, bold = true)
                        cartViewModel.exchange?.let { exchange ->
                            val total = cartViewModel.grandTotal
                            TotalsRow(str(R.string.returned_from, exchange.invoiceNo), -exchange.available)
                            val giveBack = exchange.giveBack(total)
                            if (giveBack > 0) TotalsRow(str(R.string.to_give_back), giveBack, bold = true)
                            else TotalsRow(str(R.string.to_pay), exchange.toPay(total), bold = true)
                        }
                        Spacer(Modifier.height(12.dp))
                        if (quotationMode) {
                            Button(
                                onClick = { cartViewModel.saveAsQuotation(onDone = onBack) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(str(R.string.save_quotation))
                            }
                        } else {
                            Button(onClick = onCheckout, modifier = Modifier.fillMaxWidth()) {
                                Text(str(R.string.proceed_checkout))
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(str(R.string.cart_empty_hint))
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                if (quotationMode) {
                    item {
                        CustomerNameField(
                            cartViewModel = cartViewModel,
                            label = str(R.string.quotation_for_optional),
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
                                    // A calculator line's note states its quantity, so it
                                    // is removed and worked out again, not edited here.
                                    if (!line.measured) {
                                        IconButton(onClick = {
                                            cartViewModel.setQuantity(index, line.quantity - 1)
                                        }) { Text("–", style = MaterialTheme.typography.titleLarge) }
                                    }
                                    Text(
                                        "${line.quantity.qtyText()} ${line.unit}",
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .clickable(enabled = !line.measured) { editingQtyIndex = index }
                                    )
                                    if (!line.measured) {
                                        IconButton(onClick = {
                                            cartViewModel.setQuantity(index, line.quantity + 1)
                                        }) { Text("+", style = MaterialTheme.typography.titleLarge) }
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("× ${Money.format(line.unitPrice)}")
                                    IconButton(onClick = { editingNoteIndex = index }) {
                                        Icon(
                                            Icons.Default.EditNote,
                                            contentDescription = str(R.string.add_description),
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
                                    val owe = line.sourcedCost?.let { str(R.string.we_owe_suffix, Money.format(it)) } ?: ""
                                    Text(
                                        str(R.string.from_outside_line, shop, owe),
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
                                    Icon(Icons.Default.Delete, contentDescription = str(R.string.remove))
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }

                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(str(R.string.extra_charges), style = MaterialTheme.typography.titleSmall)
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
                                        Icon(Icons.Default.Delete, contentDescription = str(R.string.remove_charge))
                                    }
                                }
                            }
                        }
                        TextButton(onClick = { showAddCharge = true }) {
                            Text(str(R.string.add_charge_button))
                        }
                        if (cartViewModel.note.isBlank()) {
                            TextButton(onClick = { showBillNote = true }) {
                                Text(str(R.string.add_additional_info))
                            }
                        } else {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { showBillNote = true }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(str(R.string.additional_info_edit), style = MaterialTheme.typography.titleSmall)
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
    var label by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(ChargeType.FIXED) }
    var value by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    // Charge names print on the bill, so the built-in ones follow the bill language.
    val builtIn = listOf(
        docStr(R.string.charge_mobile_banking), docStr(R.string.charge_delivery), docStr(R.string.charge_labour),
        docStr(R.string.charge_load), docStr(R.string.charge_unload), docStr(R.string.charge_cutting),
        docStr(R.string.charge_bending)
    )
    var own by remember { mutableStateOf(SettingsPrefs.chargeNames(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.add_extra_charge)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(str(R.string.charge_names_hint), style = MaterialTheme.typography.bodySmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ChargeNames.offered(builtIn, own)) { name ->
                        FilterChip(
                            selected = label.trim().equals(name, ignoreCase = true),
                            onClick = { label = name },
                            label = { Text(name) },
                            // Only the owner's own names can be taken off the list.
                            trailingIcon = if (name !in own) null else {
                                {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = str(R.string.remove),
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable {
                                                own = own - name
                                                SettingsPrefs.setChargeNames(context, own)
                                            }
                                    )
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    label, { label = it },
                    label = { Text(str(R.string.charge_label_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == ChargeType.FIXED, onClick = { type = ChargeType.FIXED }, label = { Text(str(R.string.amount_fixed)) })
                    FilterChip(selected = type == ChargeType.PERCENT, onClick = { type = ChargeType.PERCENT }, label = { Text(str(R.string.percent_of_subtotal)) })
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value, { value = it },
                    label = { Text(if (type == ChargeType.PERCENT) str(R.string.percent) else str(R.string.amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank() && (value.toAmountOrNull() ?: 0.0) > 0,
                onClick = {
                    SettingsPrefs.setChargeNames(context, ChargeNames.remember(builtIn, own, label))
                    onAdd(ChargeLine(label.trim(), type, value.toAmountOrNull() ?: 0.0))
                }
            ) { Text(str(R.string.add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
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
