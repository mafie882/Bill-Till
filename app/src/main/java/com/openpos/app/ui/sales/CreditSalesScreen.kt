package com.openpos.app.ui.sales

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.entity.AdvanceOrder
import com.openpos.app.data.entity.Payable
import com.openpos.app.data.entity.Sale
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.MoneyReceipt
import com.openpos.app.util.MoneyReceipts
import com.openpos.app.util.paymentLabel
import kotlinx.coroutines.launch

/** "Due" on the Money screen: who owes this shop, and the payments received against due bills. */
@Composable
internal fun DueTab(onOpenReceipt: (Long) -> Unit, staffId: Long?, staffName: String?) {
    val app = openPosApp()
    val repository = app.repository
    val dueSales by repository.observeCreditSales().collectAsState(initial = emptyList())
    var showReceived by rememberSaveable { mutableStateOf(false) }
    var receivingFor by remember { mutableStateOf<Sale?>(null) }
    var receiptToShow by remember { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }

    val totalDue = dueSales.sumOf { it.dueAmount }

    receivingFor?.let { sale ->
        ReceiveDuePaymentDialog(
            sale = sale,
            staffId = staffId,
            staffName = staffName,
            onDismiss = { receivingFor = null },
            onReceived = { payment ->
                receivingFor = null
                receiptToShow = MoneyReceipts.duePayment(sale, payment) to "Payment saved"
            }
        )
    }

    receiptToShow?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { receiptToShow = null })
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = !showReceived, onClick = { showReceived = false }, label = { Text("Still owed") })
            FilterChip(selected = showReceived, onClick = { showReceived = true }, label = { Text("Payments received") })
        }
        if (showReceived) {
            DuePaymentsReceivedList(
                onOpenReceipt = onOpenReceipt,
                onShowReceipt = { receiptToShow = it to null }
            )
        } else {
            StillOwedList(dueSales, totalDue, onOpenReceipt, onReceive = { receivingFor = it })
        }
    }
}

@Composable
private fun StillOwedList(
    dueSales: List<Sale>,
    totalDue: Double,
    onOpenReceipt: (Long) -> Unit,
    onReceive: (Sale) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        if (dueSales.isNotEmpty()) {
            Surface(tonalElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total outstanding", fontWeight = FontWeight.Medium)
                    Text(Money.format(totalDue), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider()
        }
        if (dueSales.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nobody owes anything right now.")
            }
        } else {
            LazyColumn {
                items(dueSales, key = { it.id }) { sale ->
                    ListItem(
                        headlineContent = { Text(sale.invoiceNo, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Text(DateFmt.full(sale.createdAt))
                                if (!sale.customerName.isNullOrBlank()) Text("Customer: ${sale.customerName}")
                                Text("Total ${Money.format(sale.total)} · Paid ${Money.format(sale.amountPaid)}")
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Money.format(sale.dueAmount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                IconButton(onClick = { onReceive(sale) }) {
                                    Icon(Icons.Default.Payments, contentDescription = "Receive payment")
                                }
                            }
                        },
                        modifier = Modifier.clickable { onOpenReceipt(sale.id) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

/**
 * Every payment received against a due bill, newest first — including ones
 * that cleared the bill, which no longer show under "Still owed". Tap a row
 * to open the bill; the print icon reprints that payment's money receipt.
 */
@Composable
private fun DuePaymentsReceivedList(
    onOpenReceipt: (Long) -> Unit,
    onShowReceipt: (MoneyReceipt) -> Unit
) {
    val repository = openPosApp().repository
    val payments by remember { repository.observeDuePayments() }.collectAsState(initial = emptyList())
    val sales by remember { repository.observeSales() }.collectAsState(initial = emptyList())
    val salesById = remember(sales) { sales.associateBy { it.id } }

    if (payments.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No due payments received yet. Payments you record against a due bill are listed here.")
        }
        return
    }
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("${payments.size} payment(s) received", fontWeight = FontWeight.Medium)
            Text(Money.format(payments.sumOf { it.amount }), fontWeight = FontWeight.Bold)
        }
    }
    HorizontalDivider()
    LazyColumn {
        items(payments, key = { it.id }) { payment ->
            val sale = salesById[payment.saleId]
            ListItem(
                headlineContent = {
                    Text(
                        listOfNotNull(payment.receiptNo, sale?.invoiceNo).joinToString(" · "),
                        fontWeight = FontWeight.Medium
                    )
                },
                supportingContent = {
                    Column {
                        Text(DateFmt.full(payment.createdAt))
                        if (!sale?.customerName.isNullOrBlank()) Text("Customer: ${sale?.customerName}")
                        Text(
                            listOfNotNull(
                                paymentLabel(payment.paymentMethod, payment.bankName),
                                payment.staffName?.let { "by $it" }
                            ).joinToString(" · ")
                        )
                        if (!payment.note.isNullOrBlank()) Text(payment.note)
                    }
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Money.format(payment.amount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (sale != null) {
                            IconButton(onClick = { onShowReceipt(MoneyReceipts.duePayment(sale, payment)) }) {
                                Icon(Icons.Default.Print, contentDescription = "Print or share receipt")
                            }
                        }
                    }
                },
                modifier = Modifier.clickable(enabled = sale != null) { onOpenReceipt(payment.saleId) }
            )
            HorizontalDivider()
        }
    }
}

/** "Borrow → Money" on the Money screen: money this shop has borrowed or owes. */
@Composable
internal fun PayablesTab() {
    val app = openPosApp()
    val repository = app.repository
    val scope = rememberCoroutineScope()
    val payables by repository.observePayables().collectAsState(initial = emptyList())
    var showAddDialog by remember { mutableStateOf(false) }
    var settlingPayable by remember { mutableStateOf<Payable?>(null) }

    val unsettled = payables.filter { !it.isSettled }
    val totalOwed = unsettled.sumOf { it.totalAmount - it.paidAmount }

    if (showAddDialog) {
        var payeeName by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Borrowed / owed money") },
            text = {
                Column {
                    Text(
                        "Record money this shop has borrowed or owes — a person, a supplier, " +
                            "a landlord, another shop — even without a sale involved.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(payeeName, { payeeName = it }, label = { Text("Owed to*") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        amountText, { amountText = it },
                        label = { Text("Amount*") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Details / note") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = payeeName.isNotBlank() && (amountText.toDoubleOrNull() ?: 0.0) > 0,
                    onClick = {
                        scope.launch {
                            repository.savePayable(
                                Payable(
                                    payeeName = payeeName.trim(),
                                    totalAmount = amountText.toDoubleOrNull() ?: 0.0,
                                    note = note.trim().ifBlank { null }
                                )
                            )
                            showAddDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }

    settlingPayable?.let { payable ->
        var amountText by remember(payable.id) { mutableStateOf("") }
        val remaining = payable.totalAmount - payable.paidAmount
        AlertDialog(
            onDismissRequest = { settlingPayable = null },
            title = { Text("Pay ${payable.payeeName}") },
            text = {
                Column {
                    Text("Remaining: ${Money.format(remaining)}")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount paid now") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = amountText.toDoubleOrNull() ?: 0.0
                    if (amount > 0) {
                        scope.launch {
                            repository.payTowardPayable(payable, amount)
                            settlingPayable = null
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { settlingPayable = null }) { Text("Cancel") }
            }
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (unsettled.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total we owe", fontWeight = FontWeight.Medium)
                        Text(Money.format(totalOwed), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
            if (payables.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing owed to anyone right now. Tap + to add one.")
                }
            } else {
                LazyColumn {
                    items(payables, key = { it.id }) { payable ->
                        val remaining = payable.totalAmount - payable.paidAmount
                        ListItem(
                            headlineContent = { Text(payable.payeeName, fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    Text(DateFmt.full(payable.createdAt))
                                    if (!payable.note.isNullOrBlank()) Text(payable.note)
                                    Text(
                                        if (payable.isSettled) "Settled" else "Total ${Money.format(payable.totalAmount)} · Paid ${Money.format(payable.paidAmount)}"
                                    )
                                }
                            },
                            trailingContent = {
                                if (!payable.isSettled) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(Money.format(remaining), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                        IconButton(onClick = { settlingPayable = payable }) {
                                            Icon(Icons.Default.Payments, contentDescription = "Record payment")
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
        FloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add payable")
        }
    }
}

/** "Advance" on the Money screen: deposits for orders taken before stock was in. */
@Composable
internal fun AdvanceOrdersTab() {
    val app = openPosApp()
    val repository = app.repository
    val scope = rememberCoroutineScope()
    val orders by repository.observeAdvanceOrders().collectAsState(initial = emptyList())
    var showAddDialog by remember { mutableStateOf(false) }
    var receiptToShow by remember { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }

    receiptToShow?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { receiptToShow = null })
    }

    if (showAddDialog) {
        var customerName by remember { mutableStateOf("") }
        var itemsDescription by remember { mutableStateOf("") }
        var totalText by remember { mutableStateOf("") }
        var advanceText by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New advance order") },
            text = {
                Column {
                    Text(
                        "For a customer who pays something now for an item that isn't " +
                            "in stock yet. Nothing is deducted from stock until it's turned " +
                            "into a real sale later.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(customerName, { customerName = it }, label = { Text("Customer name*") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        itemsDescription, { itemsDescription = it },
                        label = { Text("What they're ordering*") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        totalText, { totalText = it },
                        label = { Text("Estimated total price") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        advanceText, { advanceText = it },
                        label = { Text("Advance paid now*") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = customerName.isNotBlank() && itemsDescription.isNotBlank() && (advanceText.toDoubleOrNull() ?: 0.0) > 0,
                    onClick = {
                        scope.launch {
                            val count = repository.rawDb().advanceOrderDao().getAll().size
                            val order = AdvanceOrder(
                                orderNo = "ADV-${(count + 1).toString().padStart(4, '0')}",
                                customerName = customerName.trim(),
                                itemsDescription = itemsDescription.trim(),
                                totalEstimate = totalText.toDoubleOrNull() ?: 0.0,
                                advanceAmount = advanceText.toDoubleOrNull() ?: 0.0,
                                note = note.trim().ifBlank { null }
                            )
                            val id = repository.saveAdvanceOrder(order)
                            showAddDialog = false
                            // Straight to its receipt, so it can be printed or shared for the customer.
                            receiptToShow = MoneyReceipts.advanceOrder(order.copy(id = id)) to "Advance order saved"
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (orders.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No advance orders yet. Tap + to add one.")
            }
        } else {
            LazyColumn {
                items(orders, key = { it.id }) { order ->
                    val balance = (order.totalEstimate - order.advanceAmount).coerceAtLeast(0.0)
                    ListItem(
                        headlineContent = { Text("${order.orderNo} · ${order.customerName}", fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Text(order.itemsDescription)
                                Text(DateFmt.full(order.createdAt))
                                Text("Advance ${Money.format(order.advanceAmount)} · Balance ${Money.format(balance)} · ${order.status}")
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { receiptToShow = MoneyReceipts.advanceOrder(order) to null }) {
                                    Icon(Icons.Default.Print, contentDescription = "Print or share receipt")
                                }
                                if (order.status == "PENDING") {
                                    TextButton(onClick = {
                                        scope.launch { repository.updateAdvanceOrderStatus(order, "FULFILLED") }
                                    }) { Text("Fulfilled") }
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
        FloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add advance order")
        }
    }
}
