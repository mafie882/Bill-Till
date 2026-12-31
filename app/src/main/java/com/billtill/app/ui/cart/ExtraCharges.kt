package com.billtill.app.ui.cart

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeNames
import com.billtill.app.data.ChargeType
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.docStr
import com.billtill.app.i18n.str
import com.billtill.app.util.Money
import com.billtill.app.util.qtyText
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.util.trimZeros

/** The bill's extra charges, to add and remove: on checkout, and on a quotation's cart. */
@Composable
internal fun ExtraChargesSection(cartViewModel: CartViewModel) {
    val lines by cartViewModel.lines
    var showAddCharge by rememberSaveable { mutableStateOf(false) }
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
    Column(Modifier.fillMaxWidth()) {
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
