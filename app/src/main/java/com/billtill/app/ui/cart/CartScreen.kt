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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeType
import com.billtill.app.data.ChargeNames
import com.billtill.app.data.Permission
import com.billtill.app.data.money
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
    // A quantity box holding something that is not a quantity: the sale waits.
    var badQuantity by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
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

    var editingRateIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    editingRateIndex?.let { index ->
        val line = lines.getOrNull(index)
        if (line != null) {
            RateDialog(
                line = line,
                onDismiss = { editingRateIndex = null },
                onRate = {
                    cartViewModel.setRate(index, it)
                    editingRateIndex = null
                }
            )
        }
    }

    if (showAddCharge) {
        AddChargeDialog(
            lines = lines,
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
                            TextButton(onClick = { showHoldDialog = true }, enabled = !badQuantity) { Text(str(R.string.hold)) }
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
                        if (cartViewModel.offerTotal > 0) {
                            TotalsRow(str(R.string.offers), -cartViewModel.offerTotal)
                        }
                        cartViewModel.billOfferName?.let { name ->
                            TotalsRow(name, -cartViewModel.billOffer)
                        }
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
                                enabled = !badQuantity,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(str(R.string.save_quotation))
                            }
                        } else {
                            Button(onClick = onCheckout, enabled = !badQuantity, modifier = Modifier.fillMaxWidth()) {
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
                                    if (line.measured) {
                                        Text("${line.quantity.qtyText()} ${line.unit}")
                                    } else {
                                        QuantityBox(
                                            line = line,
                                            index = index,
                                            lineCount = lines.size,
                                            onQuantity = { cartViewModel.setQuantity(index, it) },
                                            onBad = { badQuantity = it }
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (cartViewModel.can(Permission.GIVE_DISCOUNTS)) {
                                        TextButton(
                                            onClick = {
                                                focusManager.clearFocus()
                                                editingRateIndex = index
                                            },
                                            modifier = Modifier.testTag("cart_rate")
                                        ) {
                                            Text("× ${Money.format(line.unitPrice)}", style = MaterialTheme.typography.bodyLarge)
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = str(R.string.change_rate),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            "× ${Money.format(line.unitPrice)}",
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }
                                line.product?.sellPrice?.let { usual ->
                                    if (usual != line.unitPrice) {
                                        Text(
                                            str(R.string.product_price_is, Money.format(usual)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (line.lineDiscount > 0) {
                                    Text(
                                        str(R.string.offer_on_line, line.offerName.orEmpty(), Money.format(line.lineDiscount)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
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
                                Row {
                                    IconButton(onClick = { editingNoteIndex = index }) {
                                        Icon(
                                            Icons.Default.EditNote,
                                            contentDescription = str(R.string.add_description)
                                        )
                                    }
                                    IconButton(onClick = {
                                        // The rows move up, so a box still being typed in is left first.
                                        focusManager.clearFocus()
                                        cartViewModel.removeLine(index)
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = str(R.string.remove))
                                    }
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
                                val desc = when (charge.type) {
                                    ChargeType.PERCENT -> "${charge.label} (${charge.value.trimZeros()}%)"
                                    ChargeType.FIXED -> charge.label
                                    ChargeType.PER_QUANTITY -> str(
                                        R.string.charge_per_quantity_line,
                                        charge.label,
                                        Money.format(charge.value),
                                        charge.quantity(cartViewModel.quantities).qtyText(),
                                        charge.item ?: str(R.string.all_items)
                                    )
                                }
                                Text(desc, Modifier.weight(1f))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Money.format(cartViewModel.chargeAmount(charge)))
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

/**
 * A cart line's quantity, typed in place. It empties when tapped, so the new
 * figure is typed without erasing the old one, and applies as it is typed. Left
 * empty, or holding something that isn't a quantity, the line keeps the
 * quantity it had.
 */
@Composable
private fun QuantityBox(
    line: CartLineUi,
    index: Int,
    lineCount: Int,
    onQuantity: (Double) -> Unit,
    onBad: (Boolean) -> Unit
) {
    // Null while the box isn't being typed in. Removing a line moves the others
    // up, so what was typed is dropped when the number of lines changes.
    var draft by remember(index, lineCount) { mutableStateOf<String?>(null) }
    var before by remember(index, lineCount) { mutableStateOf(line.quantity) }
    val focusManager = LocalFocusManager.current
    val typed = draft
    val refused = !typed.isNullOrBlank() && (typed.toAmountOrNull() ?: 0.0) <= 0

    DisposableEffect(index, lineCount) { onDispose { onBad(false) } }

    Column {
        OutlinedTextField(
            value = typed ?: line.quantity.qtyText(),
            onValueChange = { text ->
                draft = text
                val qty = text.toAmountOrNull()?.takeIf { it > 0 }
                // "2,5" passes through "2" on the way: a refused figure puts the old one back.
                onQuantity(qty ?: before)
                onBad(qty == null && text.isNotBlank())
            },
            modifier = Modifier
                .width(110.dp)
                .testTag("cart_quantity")
                .onFocusChanged { focus ->
                    if (!focus.isFocused) {
                        draft = null
                        onBad(false)
                    } else if (draft == null) {
                        before = line.quantity
                        draft = ""
                    }
                },
            placeholder = { Text(before.qtyText()) },
            suffix = { Text(line.unit) },
            isError = refused,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            singleLine = true
        )
        if (refused) {
            Text(
                str(R.string.field_needs_number, str(R.string.quantity)),
                modifier = Modifier.width(110.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun AddChargeDialog(
    lines: List<CartLineUi>,
    onDismiss: () -> Unit,
    onAdd: (ChargeLine) -> Unit
) {
    var label by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(ChargeType.FIXED) }
    var value by rememberSaveable { mutableStateOf("") }
    // For a per-quantity charge: the item counted, null for every item.
    var chargedItem by rememberSaveable { mutableStateOf<String?>(null) }
    val quantities = lines.map { it.name to it.quantity }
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
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = type == ChargeType.FIXED, onClick = { type = ChargeType.FIXED }, label = { Text(str(R.string.amount_fixed)) })
                    }
                    item {
                        FilterChip(selected = type == ChargeType.PERCENT, onClick = { type = ChargeType.PERCENT }, label = { Text(str(R.string.percent_of_subtotal)) })
                    }
                    item {
                        FilterChip(selected = type == ChargeType.PER_QUANTITY, onClick = { type = ChargeType.PER_QUANTITY }, label = { Text(str(R.string.per_quantity)) })
                    }
                }
                if (type == ChargeType.PER_QUANTITY) {
                    Text(str(R.string.charge_on_quantity_of), style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf<String?>(null) + lines.map { it.name }.distinct()) { name ->
                            FilterChip(
                                selected = chargedItem == name,
                                onClick = { chargedItem = name },
                                label = { Text(name ?: str(R.string.all_items)) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value, { value = it },
                    label = {
                        Text(
                            when (type) {
                                ChargeType.PERCENT -> str(R.string.percent)
                                ChargeType.FIXED -> str(R.string.amount)
                                ChargeType.PER_QUANTITY -> str(R.string.amount_per_unit)
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                val perUnit = value.toAmountOrNull()
                if (type == ChargeType.PER_QUANTITY && perUnit != null && perUnit > 0) {
                    val charge = ChargeLine(label, type, perUnit, chargedItem)
                    Text(
                        "${charge.quantity(quantities).qtyText()} × ${Money.format(perUnit)} = " +
                            Money.format(charge.resolve(0.0, quantities)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank() && (value.toAmountOrNull() ?: 0.0) > 0,
                onClick = {
                    SettingsPrefs.setChargeNames(context, ChargeNames.remember(builtIn, own, label))
                    onAdd(
                        ChargeLine(
                            label.trim(), type, value.toAmountOrNull() ?: 0.0,
                            chargedItem.takeIf { type == ChargeType.PER_QUANTITY }
                        )
                    )
                }
            ) { Text(str(R.string.add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}

/** Another price per unit for one line of this bill. */
@Composable
private fun RateDialog(line: CartLineUi, onDismiss: () -> Unit, onRate: (Double) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val rate = text.toAmountOrNull()?.takeIf { money(it) > 0 }
    val usual = line.product?.sellPrice
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.rate_for, line.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(str(R.string.rate_this_bill_only), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(str(R.string.rate_per_unit, line.unit)) },
                    placeholder = { Text(line.unitPrice.trimZeros()) },
                    isError = text.isNotBlank() && rate == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rate_field")
                )
                if (usual != null && usual > 0 && usual != line.unitPrice) {
                    TextButton(onClick = { onRate(usual) }) {
                        Text(str(R.string.use_product_price, Money.format(usual)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = rate != null, onClick = { rate?.let(onRate) }) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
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
