package com.billtill.app.ui.sales

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalContext
import com.billtill.app.ui.cart.PaymentMethodPicker
import com.billtill.app.ui.cart.paymentMethods
import com.billtill.app.util.chargeName
import com.billtill.app.ui.common.PaymentChargeField
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.money
import com.billtill.app.data.PaymentCharge
import com.billtill.app.ui.customers.CustomerPickerDialog
import com.billtill.app.ui.customers.CustomerViewModel
import com.billtill.app.ui.common.appViewModel
import androidx.compose.material.icons.filled.Search
import com.billtill.app.i18n.StoredText
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.i18n.str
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
import com.billtill.app.data.AdvanceMath
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.Payable
import com.billtill.app.data.entity.Sale
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.MoneyReceipt
import com.billtill.app.util.MoneyReceipts
import com.billtill.app.util.paymentLabel
import kotlinx.coroutines.launch

/** "Due" on the Money screen: who owes this shop, and the payments received against due bills. */
@Composable
internal fun DueTab(onOpenReceipt: (Long) -> Unit, staffId: Long?, staffName: String?) {
    val app = billTillApp()
    val repository = app.repository
    val dueSales by repository.observeCreditSales().collectAsState(initial = emptyList())
    var showReceived by rememberSaveable { mutableStateOf(false) }
    // The bill is a copy taken when the dialog opens, so paying it off doesn't close the
    // dialog early. Its id is saved, to bring the dialog back after the phone is turned.
    var receivingFor by remember { mutableStateOf<Sale?>(null) }
    var receivingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var receiptToShow by rememberSaveable { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }
    LaunchedEffect(Unit) {
        receivingId?.let { receivingFor = repository.getSale(it) }
    }
    fun closeReceiving() {
        receivingFor = null
        receivingId = null
    }

    val totalDue = dueSales.sumOf { it.dueAmount }

    receivingFor?.let { sale ->
        ReceiveDuePaymentDialog(
            sale = sale,
            staffId = staffId,
            staffName = staffName,
            onDismiss = { closeReceiving() },
            onReceived = { payment ->
                closeReceiving()
                receiptToShow = MoneyReceipts.duePayment(sale, payment) to str(R.string.payment_saved)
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
            FilterChip(selected = !showReceived, onClick = { showReceived = false }, label = { Text(str(R.string.still_owed)) })
            FilterChip(selected = showReceived, onClick = { showReceived = true }, label = { Text(str(R.string.payments_received)) })
        }
        if (showReceived) {
            DuePaymentsReceivedList(
                onOpenReceipt = onOpenReceipt,
                onShowReceipt = { receiptToShow = it to null }
            )
        } else {
            StillOwedList(dueSales, totalDue, onOpenReceipt, onReceive = { receivingFor = it; receivingId = it.id })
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
                    Text(str(R.string.total_outstanding), fontWeight = FontWeight.Medium)
                    Text(Money.format(totalDue), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider()
        }
        if (dueSales.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(str(R.string.nobody_owes))
            }
        } else {
            LazyColumn {
                items(dueSales, key = { it.id }) { sale ->
                    ListItem(
                        headlineContent = { Text(sale.invoiceNo, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Text(DateFmt.full(sale.createdAt))
                                if (!sale.customerName.isNullOrBlank()) Text(str(R.string.customer_is, sale.customerName))
                                Text(str(R.string.total_and_paid, Money.format(sale.total), Money.format(sale.amountPaid)))
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Money.format(sale.dueAmount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                IconButton(onClick = { onReceive(sale) }) {
                                    Icon(Icons.Default.Payments, contentDescription = str(R.string.receive_payment))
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
    val repository = billTillApp().repository
    val payments by remember { repository.observeDuePayments() }.collectAsState(initial = emptyList())
    val sales by remember { repository.observeSales() }.collectAsState(initial = emptyList())
    val salesById = remember(sales) { sales.associateBy { it.id } }

    if (payments.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(str(R.string.no_due_payments))
        }
        return
    }
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(str(R.string.payments_count, payments.size), fontWeight = FontWeight.Medium)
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
                        if (!sale?.customerName.isNullOrBlank()) Text(str(R.string.customer_is_opt, sale?.customerName))
                        Text(
                            listOfNotNull(
                                paymentLabel(payment.paymentMethod, payment.bankName),
                                payment.staffName?.let { str(R.string.received_by_name, it) }
                            ).joinToString(" · ")
                        )
                        payment.charge?.takeIf { it > 0.0 }?.let {
                            Text("+ ${str(R.string.payment_charge_label, chargeName(payment.paymentMethod, payment.bankName))} ${Money.format(it)}")
                        }
                        if (!payment.note.isNullOrBlank()) Text(payment.note)
                    }
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Money.format(payment.amount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (sale != null) {
                            IconButton(onClick = { onShowReceipt(MoneyReceipts.duePayment(sale, payment)) }) {
                                Icon(Icons.Default.Print, contentDescription = str(R.string.print_or_share_receipt))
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
internal fun PayablesTab(canDelete: Boolean) {
    val app = billTillApp()
    val repository = app.repository
    val scope = rememberCoroutineScope()
    val payables by repository.observePayables().collectAsState(initial = emptyList())
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var settlingPayable by remember { mutableStateOf<Payable?>(null) }
    var deletingPayable by remember { mutableStateOf<Payable?>(null) }

    deletingPayable?.let { payable ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_payable_q),
            message = str(R.string.delete_payable_explain, payable.payeeName, Money.format(payable.totalAmount)),
            onDismiss = { deletingPayable = null },
            onConfirm = { scope.launch { repository.deletePayable(payable) } }
        )
    }

    val unsettled = payables.filter { !it.isSettled }
    val totalOwed = unsettled.sumOf { it.totalAmount - it.paidAmount }

    if (showAddDialog) {
        var payeeName by rememberSaveable { mutableStateOf("") }
        var amountText by rememberSaveable { mutableStateOf("") }
        var note by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(str(R.string.borrowed_money_title)) },
            text = {
                Column {
                    Text(
                        str(R.string.borrowed_money_explain),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(payeeName, { payeeName = it }, label = { Text(str(R.string.owed_to)) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        amountText, { amountText = it },
                        label = { Text(str(R.string.amount_required)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text(str(R.string.details_note)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = payeeName.isNotBlank() && (amountText.toAmountOrNull() ?: 0.0) > 0,
                    onClick = {
                        if (!showAddDialog) return@TextButton
                        showAddDialog = false
                        val payable = Payable(
                            payeeName = payeeName.trim(),
                            totalAmount = amountText.toAmountOrNull() ?: 0.0,
                            note = note.trim().ifBlank { null }
                        )
                        scope.launch { repository.savePayable(payable) }
                    }
                ) { Text(str(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    settlingPayable?.let { payable ->
        var amountText by remember(payable.id) { mutableStateOf("") }
        val remaining = payable.totalAmount - payable.paidAmount
        AlertDialog(
            onDismissRequest = { settlingPayable = null },
            title = { Text(str(R.string.pay_payee, payable.payeeName)) },
            text = {
                Column {
                    Text(str(R.string.remaining, Money.format(remaining)))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text(str(R.string.paid_now)) },
                        isError = (amountText.toAmountOrNull() ?: 0.0) > remaining + 0.009,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val amount = amountText.toAmountOrNull() ?: 0.0
                TextButton(
                    // More than is owed is a typo: don't quietly record a smaller sum.
                    enabled = amount > 0 && amount <= remaining + 0.009,
                    onClick = {
                        if (settlingPayable == null) return@TextButton
                        settlingPayable = null
                        scope.launch { repository.payTowardPayable(payable, amount) }
                    }
                ) { Text(str(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { settlingPayable = null }) { Text(str(R.string.cancel)) }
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
                        Text(str(R.string.total_we_owe), fontWeight = FontWeight.Medium)
                        Text(Money.format(totalOwed), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
            if (payables.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.nothing_owed))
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
                                        if (payable.isSettled) str(R.string.settled) else str(R.string.total_and_paid, Money.format(payable.totalAmount), Money.format(payable.paidAmount))
                                    )
                                    if (canDelete) {
                                        TextButton(onClick = { deletingPayable = payable }) { Text(str(R.string.delete)) }
                                    }
                                }
                            },
                            trailingContent = {
                                if (!payable.isSettled) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(Money.format(remaining), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                        IconButton(onClick = { settlingPayable = payable }) {
                                            Icon(Icons.Default.Payments, contentDescription = str(R.string.record_payment))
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
            Icon(Icons.Default.Add, contentDescription = str(R.string.add_payable))
        }
    }
}

/** "Advance" on the Money screen: deposits for orders taken before stock was in. */
@Composable
internal fun AdvanceOrdersTab(canDelete: Boolean) {
    val app = billTillApp()
    val repository = app.repository
    val scope = rememberCoroutineScope()
    val orders by repository.observeAdvanceOrders().collectAsState(initial = emptyList())
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var receiptToShow by rememberSaveable { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }
    var deletingOrder by remember { mutableStateOf<AdvanceOrder?>(null) }
    var givingBack by remember { mutableStateOf<Pair<AdvanceOrder, Double>?>(null) }
    var fulfilling by remember { mutableStateOf<AdvanceOrder?>(null) }
    val billsWithAdvance by remember { repository.observeSalesUsingAdvance() }.collectAsState(initial = emptyList())

    givingBack?.let { (order, held) ->
        AlertDialog(
            onDismissRequest = { givingBack = null },
            title = { Text(str(R.string.give_back_advance_q)) },
            text = { Text(str(R.string.give_back_advance_explain, Money.format(held), order.customerName)) },
            confirmButton = {
                TextButton(onClick = {
                    givingBack = null
                    scope.launch { repository.giveBackAdvance(order) }
                }) { Text(str(R.string.give_back_advance)) }
            },
            dismissButton = { TextButton(onClick = { givingBack = null }) { Text(str(R.string.cancel)) } }
        )
    }

    fulfilling?.let { order ->
        AlertDialog(
            onDismissRequest = { fulfilling = null },
            title = { Text(str(R.string.mark_fulfilled)) },
            text = { Text(str(R.string.mark_fulfilled_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    fulfilling = null
                    scope.launch { repository.updateAdvanceOrderStatus(order, "FULFILLED") }
                }) { Text(str(R.string.mark_fulfilled)) }
            },
            dismissButton = { TextButton(onClick = { fulfilling = null }) { Text(str(R.string.cancel)) } }
        )
    }

    deletingOrder?.let { order ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_advance_q),
            message = str(R.string.delete_advance_explain, order.orderNo, order.customerName, Money.format(order.advanceAmount)),
            onDismiss = { deletingOrder = null },
            onConfirm = { scope.launch { repository.deleteAdvanceOrder(order) } }
        )
    }

    receiptToShow?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { receiptToShow = null })
    }

    var savingOrder by remember { mutableStateOf(false) }
    if (showAddDialog) {
        var customerName by rememberSaveable { mutableStateOf("") }
        var customerId by rememberSaveable { mutableStateOf<Long?>(null) }
        var showCustomerSearch by rememberSaveable { mutableStateOf(false) }
        val customerVm = appViewModel { a -> CustomerViewModel(a.repository) }
        val savedCustomers by customerVm.customers.collectAsState()
        var itemsDescription by rememberSaveable { mutableStateOf("") }
        var totalText by rememberSaveable { mutableStateOf("") }
        var advanceText by rememberSaveable { mutableStateOf("") }
        var note by rememberSaveable { mutableStateOf("") }
        val context = LocalContext.current
        val banks = remember { SettingsPrefs.bankNames(context) }
        val rates = remember { PaymentCharge.decode(SettingsPrefs.paymentRates(context)) }
        var method by rememberSaveable { mutableStateOf(paymentMethods.first()) }
        var bankName by rememberSaveable { mutableStateOf("") }
        var chargeText by rememberSaveable(method, bankName) { mutableStateOf("") }
        val advance = money(advanceText.toAmountOrNull() ?: 0.0)
        val rate = PaymentCharge.rateFor(rates, method, bankName)
        val charge = PaymentCharge.charge(rate, chargeText, advance)
        val chargeUnreadable = rate != null && chargeText.isNotBlank() && chargeText.toAmountOrNull() == null
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(str(R.string.new_advance_order)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        str(R.string.advance_explain),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        customerName,
                        {
                            customerName = it
                            customerId = null // a typed name no longer matches a saved customer
                        },
                        label = { Text(str(R.string.customer_name_required)) },
                        trailingIcon = {
                            IconButton(onClick = { showCustomerSearch = true }) {
                                Icon(Icons.Default.Search, contentDescription = str(R.string.search_saved_customers))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        itemsDescription, { itemsDescription = it },
                        label = { Text(str(R.string.ordering_what)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        totalText, { totalText = it },
                        label = { Text(str(R.string.estimated_total_price)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        advanceText, { advanceText = it },
                        label = { Text(str(R.string.advance_paid_now)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.paid_by), style = MaterialTheme.typography.labelLarge)
                    PaymentMethodPicker(method, bankName, banks, onMethod = { method = it }, onBank = { bankName = it })
                    if (rate != null) {
                        Spacer(Modifier.height(8.dp))
                        PaymentChargeField(
                            chargeName(method, bankName), PaymentCharge.on(rate, advance), advance, charge, chargeText
                        ) { chargeText = it }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text(str(R.string.note)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = customerName.isNotBlank() && itemsDescription.isNotBlank() && advance > 0 && !chargeUnreadable,
                    onClick = {
                        if (savingOrder) return@TextButton
                        savingOrder = true
                        scope.launch {
                            // The repository gives the order its ADV- number, inside the
                            // transaction that saves it (orderNo here is a placeholder).
                            val saved = repository.createAdvanceOrder(
                                AdvanceOrder(
                                    orderNo = "",
                                    customerName = customerName.trim(),
                                    customerId = customerId,
                                    itemsDescription = itemsDescription.trim(),
                                    totalEstimate = totalText.toAmountOrNull() ?: 0.0,
                                    advanceAmount = advance,
                                    note = note.trim().ifBlank { null },
                                    paymentMethod = method,
                                    bankName = if (method == "Bank transfer") bankName.trim().ifBlank { null } else null,
                                    charge = charge.takeIf { it > 0.0 }
                                )
                            )
                            showAddDialog = false
                            savingOrder = false
                            // Straight to its receipt, so it can be printed or shared for the customer.
                            receiptToShow = MoneyReceipts.advanceOrder(saved) to str(R.string.advance_saved)
                        }
                    }
                ) { Text(str(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
        if (showCustomerSearch) {
            CustomerPickerDialog(
                customers = savedCustomers,
                onPick = { c ->
                    customerName = c.name
                    customerId = c.id
                    showCustomerSearch = false
                },
                onDismiss = { showCustomerSearch = false }
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (orders.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(str(R.string.no_advance_orders))
            }
        } else {
            LazyColumn {
                items(orders, key = { it.id }) { order ->
                    val balance = (order.totalEstimate - order.advanceAmount).coerceAtLeast(0.0)
                    val bills = AdvanceMath.billsUsing(order, billsWithAdvance)
                    val held = AdvanceMath.held(order, billsWithAdvance)
                    ListItem(
                        headlineContent = { Text("${order.orderNo} · ${order.customerName}", fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Text(order.itemsDescription)
                                Text(DateFmt.full(order.createdAt))
                                Text(str(R.string.advance_line, Money.format(order.advanceAmount), Money.format(balance), StoredText.orderStatus(order.status)))
                                order.paymentMethod?.let { m ->
                                    val extra = order.charge?.takeIf { it > 0.0 }?.let {
                                        " + ${str(R.string.payment_charge_label, chargeName(m, order.bankName))} ${Money.format(it)}"
                                    }.orEmpty()
                                    Text(paymentLabel(m, order.bankName) + extra)
                                }
                                bills.forEach { bill ->
                                    Text(str(R.string.advance_used_on, Money.format(bill.advanceCredit ?: 0.0), bill.invoiceNo))
                                }
                                order.givenBackAt?.let { at ->
                                    Text(str(R.string.advance_given_back_on, Money.format(order.givenBackAmount ?: 0.0), DateFmt.full(at)))
                                }
                                if (bills.isNotEmpty() && held > 0.0) Text(str(R.string.advance_held, Money.format(held)))
                                if (order.givenBackAt == null && AdvanceMath.canGiveBack(order, held, bills.isNotEmpty())) {
                                    TextButton(onClick = { givingBack = order to held }) { Text(str(R.string.give_back_advance)) }
                                }
                                if (canDelete && AdvanceMath.canDelete(order, bills.isNotEmpty())) {
                                    TextButton(onClick = { deletingOrder = order }) { Text(str(R.string.delete)) }
                                }
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { receiptToShow = MoneyReceipts.advanceOrder(order) to null }) {
                                    Icon(Icons.Default.Print, contentDescription = str(R.string.print_or_share_receipt))
                                }
                                if (order.status == "PENDING") {
                                    TextButton(onClick = { fulfilling = order }) { Text(str(R.string.mark_fulfilled)) }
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
            Icon(Icons.Default.Add, contentDescription = str(R.string.add_advance_order))
        }
    }
}
