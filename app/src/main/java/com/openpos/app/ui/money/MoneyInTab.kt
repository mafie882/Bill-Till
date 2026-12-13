package com.openpos.app.ui.money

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.entity.MoneyIn
import com.openpos.app.ui.cart.paymentMethods
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.ui.sales.MoneyReceiptDialog
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.MoneyReceipt
import com.openpos.app.util.MoneyReceipts
import com.openpos.app.util.paymentLabel
import com.openpos.app.util.trimZeros
import kotlinx.coroutines.launch

/** Money that came in without a bill or sale, recorded in detail. */
@Composable
internal fun MoneyInTab(staffName: String?) {
    val repository = openPosApp().repository
    val scope = rememberCoroutineScope()
    val entries by remember { repository.observeMoneyIn() }.collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MoneyIn?>(null) }
    var receiptToShow by remember { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }

    receiptToShow?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { receiptToShow = null })
    }

    if (showAdd || editing != null) {
        val existing = editing
        fun close() {
            showAdd = false
            editing = null
        }
        MoneyInDialog(
            existing = existing,
            staffName = staffName,
            onDismiss = { close() },
            onSave = { entry ->
                close()
                scope.launch {
                    val id = repository.saveMoneyIn(entry)
                    // A new one goes straight to its receipt, to print or share for the payer.
                    if (existing == null) {
                        receiptToShow = MoneyReceipts.moneyIn(entry.copy(id = id)) to "Money saved"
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
                        Text("${entries.size} record(s)", fontWeight = FontWeight.Medium)
                        Text(Money.format(entries.sumOf { it.amount }), fontWeight = FontWeight.Bold)
                    }
                }
                HorizontalDivider()
            }
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("Nothing recorded yet. Tap + when money comes in without a bill or sale.")
                }
            } else {
                LazyColumn {
                    items(entries, key = { it.id }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.reason.orEmpty(), fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    val from = listOfNotNull(entry.receivedFrom, entry.phone).joinToString(" · ")
                                    if (from.isNotBlank()) Text("From $from")
                                    Text(DateFmt.full(entry.createdAt))
                                    Text(
                                        listOfNotNull(
                                            paymentLabel(entry.paymentMethod, entry.bankName),
                                            entry.staffName?.let { "by $it" }
                                        ).joinToString(" · ")
                                    )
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
                                        Icon(Icons.Default.Print, contentDescription = "Print or share receipt")
                                    }
                                }
                            },
                            modifier = Modifier.clickable { editing = entry }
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
            Icon(Icons.Default.Add, contentDescription = "Add money received")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneyInDialog(
    existing: MoneyIn?,
    staffName: String?,
    onDismiss: () -> Unit,
    onSave: (MoneyIn) -> Unit,
    onDelete: (MoneyIn) -> Unit
) {
    val context = LocalContext.current
    val banks = remember { SettingsPrefs.bankNames(context) }
    var amountText by remember { mutableStateOf(existing?.amount?.trimZeros() ?: "") }
    var from by remember { mutableStateOf(existing?.receivedFrom ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var reason by remember { mutableStateOf(existing?.reason ?: "") }
    var method by remember { mutableStateOf(existing?.paymentMethod ?: paymentMethods.first()) }
    var bankName by remember { mutableStateOf(existing?.bankName ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var receivedAt by remember { mutableStateOf(existing?.createdAt ?: System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val amount = amountText.toDoubleOrNull() ?: 0.0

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
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this record?") },
            text = { Text("${Money.format(existing.amount)} · ${existing.reason.orEmpty()}") },
            confirmButton = { TextButton(onClick = { onDelete(existing) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Money received" else "Edit record") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "For money that isn't from a bill or sale. A payment against a due bill " +
                        "goes under Due instead.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    amountText, { amountText = it },
                    label = { Text("Amount*") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(reason, { reason = it }, label = { Text("What is it for?*") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(from, { from = it }, label = { Text("Received from") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    phone, { phone = it },
                    label = { Text("Phone") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DateRange, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Date: ${DateFmt.day(receivedAt)}")
                }
                Spacer(Modifier.height(8.dp))
                Text("Received by", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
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
                        label = { Text("Bank name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, label = { Text("More details / note") }, modifier = Modifier.fillMaxWidth())
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete record", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount > 0.0 && reason.isNotBlank(),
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
                            createdAt = receivedAt
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
