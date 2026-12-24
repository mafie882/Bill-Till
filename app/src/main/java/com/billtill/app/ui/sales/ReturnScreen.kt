package com.billtill.app.ui.sales

import com.billtill.app.util.latinDigits
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.RefundType
import com.billtill.app.data.ReturnMath
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.ReturnedLine
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.chargesLeftOf
import com.billtill.app.data.returnValueOf
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.cart.paymentMethods
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.Money
import com.billtill.app.util.paymentLabel
import java.math.BigDecimal
import java.math.RoundingMode

/** The bill being returned against, read once when the screen opens. */
private class ReturnBill(
    val sale: Sale,
    val items: List<SaleItem>,
    val returnedBefore: Map<Long, Double>,
    /** Bill lines whose product's stock is counted. */
    val tracked: Set<Long>,
    /** Extra charges earlier returns recorded as given back. */
    val chargesRecorded: Double
) {
    fun remaining(item: SaleItem): Double =
        (item.quantity - (returnedBefore[item.id] ?: 0.0)).coerceAtLeast(0.0)
}

private fun typedNumber(text: String): Double? = text.trim().latinDigits().replace(',', '.').toDoubleOrNull()

/** A quantity as typed: every decimal it really has (1.255 kg), without float noise. */
private fun quantityText(quantity: Double): String =
    BigDecimal.valueOf(quantity).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Saves a map of typed values by bill-line id (a SnapshotStateMap can't go in a Bundle as it is). */
@Suppress("UNCHECKED_CAST")
private fun <V : Any> stateMapSaver(): Saver<SnapshotStateMap<Long, V>, Any> = listSaver(
    save = { map -> map.entries.flatMap { listOf<Any>(it.key, it.value) } },
    restore = { flat ->
        val map = mutableStateMapOf<Long, V>()
        for (i in flat.indices step 2) {
            map[flat[i] as Long] = flat[i + 1] as V
        }
        map
    }
)

/**
 * Takes goods back from a bill: what is coming back, how much of it is given
 * back (all, an amount, or less a percentage), and then either finish, or go
 * on to sell the customer something else (an exchange).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReturnScreen(
    saleId: Long,
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    /** Go to the Sell screen to pick the new items of an exchange. */
    onExchange: () -> Unit
) {
    val vm = appViewModel { app -> SalesViewModel(app.repository) }
    val context = LocalContext.current
    val banks = remember { SettingsPrefs.bankNames(context) }

    var bill by remember { mutableStateOf<ReturnBill?>(null) }
    LaunchedEffect(saleId) {
        val sale = vm.getSale(saleId) ?: return@LaunchedEffect
        val items = vm.getItems(saleId)
        val tracked = items.filter { item -> item.productId?.let { vm.tracksStock(it) } == true }
        bill = ReturnBill(
            sale, items, vm.getReturnedQuantities(items), tracked.map { it.id }.toSet(),
            vm.getChargesRecorded(saleId)
        )
    }

    // What was typed survives a turn of the phone. `bill` is read again from saleId
    // above, and `saving` stays plain: a return in flight ends on the old screen.
    val quantities = rememberSaveable(saver = stateMapSaver<String>()) { mutableStateMapOf<Long, String>() }
    val notRestocked = rememberSaveable(saver = stateMapSaver<Boolean>()) { mutableStateMapOf<Long, Boolean>() }
    var type by rememberSaveable { mutableStateOf(RefundType.FULL) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var percentText by rememberSaveable { mutableStateOf("") }
    var includeCharges by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    var chosenMethod by rememberSaveable { mutableStateOf<String?>(null) }
    var chosenBank by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    var confirmClearCart by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.return_refund_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        val b = bill
        if (b == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val sale = b.sale

        // ---- What has been entered, and what it comes to ----
        val entered = b.items.associate { it.id to (typedNumber(quantities[it.id].orEmpty()) ?: 0.0) }
        val quantitiesOk = b.items.all { item ->
            val text = quantities[item.id].orEmpty()
            val qty = typedNumber(text)
            text.isBlank() || (qty != null && qty >= 0 && qty <= b.remaining(item) + ReturnMath.QTY_EPSILON)
        }
        val returning = entered.filterValues { it > ReturnMath.QTY_EPSILON }
        // Only the charges not already given back can be given back now.
        val charges = sale.chargesLeftOf(b.items, b.returnedBefore, b.chargesRecorded)
        val value = if (returning.isEmpty() || !quantitiesOk) 0.0
        else sale.returnValueOf(b.items, b.returnedBefore, returning, includeCharges, b.chargesRecorded)
        val typedValue = when (type) {
            RefundType.FULL -> 0.0
            RefundType.PARTIAL -> typedNumber(amountText)
            RefundType.DEDUCT_PERCENT -> typedNumber(percentText)
        }
        val typedOk = when (type) {
            RefundType.FULL -> true
            RefundType.PARTIAL -> typedValue != null && typedValue >= 0 && typedValue <= value + 0.005
            RefundType.DEDUCT_PERCENT -> typedValue != null && typedValue in 0.0..100.0
        }
        val credit = if (typedOk) ReturnMath.credit(value, type, typedValue ?: 0.0) else 0.0
        val split = ReturnMath.split(credit, sale.dueAmount)
        val ready = returning.isNotEmpty() && quantitiesOk && typedOk && !saving

        val method = chosenMethod
            ?: sale.paymentMethod.takeIf { it in paymentMethods }
            ?: paymentMethods.first()
        val bank = chosenBank ?: sale.bankName.orEmpty()

        fun request() = ReturnRequest(
            saleId = sale.id,
            lines = returning.map { (id, qty) -> ReturnedLine(id, qty, restock = notRestocked[id] != true) },
            type = type,
            typedValue = typedValue ?: 0.0,
            includeCharges = includeCharges,
            note = note.ifBlank { null }
        )

        fun startExchange() {
            cartViewModel.startExchange(request(), sale, credit, split.dueCancelled)
            onExchange()
        }

        if (confirmFinish) {
            val back = b.items.filter { it.id in returning }.joinToString("\n") { item ->
                val kept = if (item.id in b.tracked && notRestocked[item.id] == true) str(R.string.not_back_into_stock) else ""
                "${quantityText(returning.getValue(item.id))} × ${item.productName}$kept"
            }
            val money = buildList {
                if (split.dueCancelled > 0) add(str(R.string.unpaid_due_reduced, Money.format(split.dueCancelled)))
                add(
                    if (split.cashBack > 0) {
                        val by = paymentLabel(method, if (method == "Bank transfer") bank else null)
                        str(R.string.give_customer_back, Money.format(split.cashBack), by)
                    } else str(R.string.no_money_back)
                )
            }.joinToString("\n")
            AlertDialog(
                onDismissRequest = { confirmFinish = false },
                title = { Text(str(R.string.finish_return_q)) },
                text = { Text(str(R.string.finish_return_body, back, money)) },
                confirmButton = {
                    TextButton(
                        enabled = ready,
                        onClick = {
                            confirmFinish = false
                            saving = true
                            vm.processReturn(
                                request = request(),
                                refundMethod = method,
                                bankName = if (method == "Bank transfer") bank else null,
                                staffName = cartViewModel.loggedInStaffName
                            ) { saved ->
                                if (saved) {
                                    cartViewModel.onBillReturned(sale.id)
                                    onBack()
                                } else {
                                    saving = false
                                    error = str(R.string.return_bill_changed)
                                }
                            }
                        }
                    ) { Text(str(R.string.finish_return)) }
                },
                dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text(str(R.string.cancel)) } }
            )
        }

        if (confirmClearCart) {
            AlertDialog(
                onDismissRequest = { confirmClearCart = false },
                title = { Text(str(R.string.clear_cart_q)) },
                text = { Text(str(R.string.clear_cart_exchange)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClearCart = false
                        startExchange()
                    }) { Text(str(R.string.clear_and_continue)) }
                },
                dismissButton = { TextButton(onClick = { confirmClearCart = false }) { Text(str(R.string.cancel)) } }
            )
        }

        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(sale.invoiceNo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                listOfNotNull(
                    str(R.string.total_amount, Money.format(sale.total)),
                    sale.customerName?.takeIf { it.isNotBlank() },
                    if (sale.dueAmount > 0) str(R.string.due_amount_short, Money.format(sale.dueAmount)) else null
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall
            )

            pickupLine(sale)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }

            // ---- 1. What is coming back ----
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(str(R.string.what_coming_back), fontWeight = FontWeight.Bold)
                TextButton(onClick = {
                    b.items.forEach { if (b.remaining(it) > 0) quantities[it.id] = quantityText(b.remaining(it)) }
                }) { Text(str(R.string.everything)) }
            }
            b.items.filter { b.remaining(it) > ReturnMath.QTY_EPSILON }.forEach { item ->
                val remaining = b.remaining(item)
                val text = quantities[item.id].orEmpty()
                val qty = typedNumber(text) ?: 0.0
                val tooMany = qty > remaining + ReturnMath.QTY_EPSILON
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.productName)
                        Text(
                            str(R.string.up_to_line, quantityText(remaining), item.unit, Money.format(item.unitPrice)),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (tooMany) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { quantities[item.id] = quantityText((qty - 1).coerceAtLeast(0.0)) }) {
                        Text("–", style = MaterialTheme.typography.titleLarge)
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { quantities[item.id] = it },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = tooMany,
                        modifier = Modifier.width(76.dp)
                    )
                    IconButton(onClick = { quantities[item.id] = quantityText((qty + 1).coerceAtMost(remaining)) }) {
                        Text("+", style = MaterialTheme.typography.titleLarge)
                    }
                }
                if (qty > 0 && item.id in b.tracked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = notRestocked[item.id] != true,
                            onCheckedChange = { notRestocked[item.id] = !it }
                        )
                        Text(str(R.string.put_back_stock), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // ---- 2. How much is given back ----
            Spacer(Modifier.height(16.dp))
            Text(str(R.string.how_much_refunded), fontWeight = FontWeight.Bold)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = type == RefundType.FULL, onClick = { type = RefundType.FULL }, label = { Text(str(R.string.refund_full)) })
                FilterChip(selected = type == RefundType.PARTIAL, onClick = { type = RefundType.PARTIAL }, label = { Text(str(R.string.refund_partial)) })
                FilterChip(selected = type == RefundType.DEDUCT_PERCENT, onClick = { type = RefundType.DEDUCT_PERCENT }, label = { Text(str(R.string.refund_deduct)) })
            }
            if (type == RefundType.PARTIAL) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(str(R.string.amount_to_refund, Money.format(value))) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = amountText.isNotBlank() && !typedOk,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (type == RefundType.DEDUCT_PERCENT) {
                OutlinedTextField(
                    value = percentText,
                    onValueChange = { percentText = it },
                    label = { Text(str(R.string.percent_to_deduct)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = percentText.isNotBlank() && !typedOk,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (charges > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeCharges, onCheckedChange = { includeCharges = it })
                    Text(str(R.string.refund_charges_too, Money.format(charges)))
                }
            }

            Spacer(Modifier.height(8.dp))
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SummaryRow(str(R.string.paid_for_returned), value)
                    if (typedOk && value - credit > 0.004) SummaryRow(str(R.string.deducted), -(value - credit))
                    SummaryRow(str(R.string.refund), credit, bold = true)
                    if (split.dueCancelled > 0) SummaryRow(str(R.string.goes_to_due), -split.dueCancelled)
                    if (split.dueCancelled > 0) SummaryRow(str(R.string.left_for_customer), split.cashBack, bold = true)
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(str(R.string.reason_optional)) },
                modifier = Modifier.fillMaxWidth()
            )

            // ---- 3. Finish, or sell something else ----
            if (split.cashBack > 0) {
                Spacer(Modifier.height(16.dp))
                Text(str(R.string.give_back_by_if_finish), fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach {
                        FilterChip(selected = method == it, onClick = { chosenMethod = it }, label = { Text(StoredText.paymentMethod(it)) })
                    }
                }
                if (method == "Bank transfer") {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach {
                            FilterChip(selected = bank == it, onClick = { chosenBank = it }, label = { Text(it) })
                        }
                    }
                    OutlinedTextField(
                        value = bank,
                        onValueChange = { chosenBank = it },
                        label = { Text(str(R.string.bank_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = { confirmFinish = true }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text(str(R.string.finish_return))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (cartViewModel.lines.value.isNotEmpty()) confirmClearCart = true else startExchange()
                },
                enabled = ready,
                modifier = Modifier.fillMaxWidth()
            ) { Text(str(R.string.wants_exchange)) }
            Text(
                str(R.string.exchange_explain),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, amount: Double, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(Money.format(amount), fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}
