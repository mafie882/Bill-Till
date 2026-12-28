package com.billtill.app.ui.money

import com.billtill.app.util.chargeName
import com.billtill.app.ui.common.PaymentChargeField
import com.billtill.app.data.money
import com.billtill.app.data.PaymentCharge
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.MoneyIn
import com.billtill.app.ui.cart.paymentMethods
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.ui.sales.MoneyReceiptDialog
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.MoneyReceipt
import com.billtill.app.util.MoneyReceipts
import com.billtill.app.util.paymentLabel
import com.billtill.app.util.trimZeros
import kotlinx.coroutines.launch

/** Money that came in without a bill or sale, recorded in detail. */
@Composable
internal fun MoneyInTab(staffName: String?, canDelete: Boolean) {
    val repository = billTillApp().repository
    val scope = rememberCoroutineScope()
    val entries by remember { repository.observeMoneyIn() }.collectAsState(initial = emptyList())
    var showAdd by rememberSaveable { mutableStateOf(false) }
    // The entry being edited is found again by id (a MoneyIn can't go in a Bundle).
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editing = entries.firstOrNull { it.id == editingId }
    var receiptToShow by rememberSaveable { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }

    receiptToShow?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { receiptToShow = null })
    }

    if (showAdd || editing != null) {
        val existing = editing
        fun close() {
            showAdd = false
            editingId = null
        }
        MoneyInDialog(
            existing = existing,
            staffName = staffName,
            canDelete = canDelete,
            onDismiss = { close() },
            onSave = onSave@{ entry ->
                // A second tap can land before the dialog is gone; save only once.
                if (!showAdd && editingId == null) return@onSave
                close()
                scope.launch {
                    val id = repository.saveMoneyIn(entry)
                    // A new one goes straight to its receipt, to print or share for the payer.
                    if (existing == null) {
                        receiptToShow = MoneyReceipts.moneyIn(entry.copy(id = id)) to str(R.string.money_saved)
                    }
                }
            },
            onDelete = { entry ->
                close()
                scope.launch { repository.deleteMoneyIn(entry) }
            }
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (entries.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(str(R.string.records_count, entries.size), fontWeight = FontWeight.Medium)
                        Text(Money.format(entries.sumOf { it.amount }), fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider()
            }
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(str(R.string.money_in_empty))
                }
            } else {
                LazyColumn {
                    items(entries, key = { it.id }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.reason.orEmpty(), fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    val from = listOfNotNull(entry.receivedFrom, entry.phone).joinToString(" · ")
                                    if (from.isNotBlank()) Text(str(R.string.from_name, from))
                                    Text(DateFmt.full(entry.createdAt))
                                    Text(
                                        listOfNotNull(
                                            paymentLabel(entry.paymentMethod, entry.bankName),
                                            entry.staffName?.let { str(R.string.received_by_name, it) }
                                        ).joinToString(" · ")
                                    )
                                    entry.charge?.takeIf { it > 0.0 }?.let {
                                        Text("+ ${str(R.string.payment_charge_label, chargeName(entry.paymentMethod, entry.bankName))} ${Money.format(it)}")
                                    }
                                    if (!entry.note.isNullOrBlank()) Text(entry.note)
                                }
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        Money.format(entry.amount),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(onClick = { receiptToShow = MoneyReceipts.moneyIn(entry) to null }) {
                                        Icon(Icons.Default.Print, contentDescription = str(R.string.print_or_share_receipt))
                                    }
                                }
                            },
                            modifier = Modifier.clickable { editingId = entry.id }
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
            Icon(Icons.Default.Add, contentDescription = str(R.string.add_money_received))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneyInDialog(
    existing: MoneyIn?,
    staffName: String?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (MoneyIn) -> Unit,
    onDelete: (MoneyIn) -> Unit
) {
    val context = LocalContext.current
    val banks = remember { SettingsPrefs.bankNames(context) }
    var amountText by rememberSaveable { mutableStateOf(existing?.amount?.trimZeros() ?: "") }
    var from by rememberSaveable { mutableStateOf(existing?.receivedFrom ?: "") }
    var phone by rememberSaveable { mutableStateOf(existing?.phone ?: "") }
    var reason by rememberSaveable { mutableStateOf(existing?.reason ?: "") }
    var method by rememberSaveable { mutableStateOf(existing?.paymentMethod ?: paymentMethods.first()) }
    var bankName by rememberSaveable { mutableStateOf(existing?.bankName ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var receivedAt by rememberSaveable { mutableStateOf(existing?.createdAt ?: System.currentTimeMillis()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val amount = amountText.toAmountOrNull() ?: 0.0
    val rates = remember { PaymentCharge.decode(SettingsPrefs.paymentRates(context)) }
    val rate = PaymentCharge.rateFor(rates, method, bankName)
    var chargeText by rememberSaveable(method, bankName) { mutableStateOf("") }
    // Editing a record keeps the charge it was saved with until the money itself changes.
    val asSaved = existing != null && method == existing.paymentMethod && amount == existing.amount &&
        (method != "Bank transfer" || bankName.trim() == existing.bankName.orEmpty())
    val automatic = if (asSaved) existing?.charge ?: 0.0 else PaymentCharge.on(rate, amount)
    val showCharge = rate != null || (asSaved && automatic > 0.0)
    val charge = when {
        !showCharge -> 0.0
        chargeText.isBlank() -> automatic
        else -> money(chargeText.toAmountOrNull() ?: 0.0)
    }
    val chargeUnreadable = showCharge && chargeText.isNotBlank() && chargeText.toAmountOrNull() == null

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = DateFmt.utcDayFromLocal(receivedAt))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { picked ->
                        // The picked day at the same time of day; never in the future.
                        val timeOfDay = receivedAt - DateFmt.startOfDay(receivedAt)
                        receivedAt = (DateFmt.localDayStartFromUtc(picked) + timeOfDay)
                            .coerceAtMost(System.currentTimeMillis())
                    }
                    showDatePicker = false
                }) { Text(str(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(str(R.string.cancel)) } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (confirmDelete && canDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(str(R.string.delete_record_q)) },
            text = { Text("${Money.format(existing.amount)} · ${existing.reason.orEmpty()}") },
            confirmButton = { TextButton(onClick = { onDelete(existing) }) { Text(str(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(str(R.string.cancel)) } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) str(R.string.money_received_title) else str(R.string.edit_record)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    str(R.string.money_in_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    amountText, { amountText = it },
                    label = { Text(str(R.string.amount_required)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(reason, { reason = it }, label = { Text(str(R.string.what_for_required)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(from, { from = it }, label = { Text(str(R.string.received_from)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    phone, { phone = it },
                    label = { Text(str(R.string.phone)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DateRange, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.date_is, DateFmt.day(receivedAt)))
                }
                Spacer(Modifier.height(8.dp))
                Text(str(R.string.received_via), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(StoredText.paymentMethod(m)) })
                    }
                }
                if (method == "Bank transfer") {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach { bank ->
                            FilterChip(selected = bankName == bank, onClick = { bankName = bank }, label = { Text(bank) })
                        }
                    }
                    OutlinedTextField(
                        bankName, { bankName = it },
                        label = { Text(str(R.string.bank_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (showCharge) {
                    Spacer(Modifier.height(8.dp))
                    PaymentChargeField(chargeName(method, bankName), automatic, amount, charge, chargeText) { chargeText = it }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, label = { Text(str(R.string.more_details_note)) }, modifier = Modifier.fillMaxWidth())
                if (existing != null && canDelete) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(str(R.string.delete_record), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount > 0.0 && reason.isNotBlank() && !chargeUnreadable,
                onClick = {
                    onSave(
                        MoneyIn(
                            id = existing?.id ?: 0,
                            amount = amount,
                            receivedFrom = from.trim().ifBlank { null },
                            phone = phone.trim().ifBlank { null },
                            reason = reason.trim(),
                            paymentMethod = method,
                            bankName = if (method == "Bank transfer") bankName.trim().ifBlank { null } else null,
                            note = note.trim().ifBlank { null },
                            staffName = if (existing != null) existing.staffName else staffName,
                            createdAt = receivedAt,
                            charge = charge.takeIf { it > 0.0 }
                        )
                    )
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
