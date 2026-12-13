package com.openpos.app.ui.cart

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.ui.customers.CustomerNameField
import com.openpos.app.util.Money
import com.openpos.app.util.trimZeros

/** The payment methods offered at checkout, and when receiving a due payment later. */
internal val paymentMethods = listOf("Cash", "Card", "Bank transfer", "Mobile payment", "Other")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onComplete: (Long) -> Unit
) {
    val context = LocalContext.current
    val commonBanks = remember { SettingsPrefs.bankNames(context) }
    // Typing a lower amount due is a discount too, so it needs the same permission.
    // Round to 5 / 10 stays open to everyone: it's a small, recorded round-off.
    val canGiveDiscounts = cartViewModel.can(com.openpos.app.data.Permission.GIVE_DISCOUNTS)
    var discountText by remember { mutableStateOf(if (cartViewModel.orderDiscount == 0.0) "" else cartViewModel.orderDiscount.toString()) }
    var amountPaidText by remember { mutableStateOf("") }
    var selectedMethod by remember { mutableStateOf(paymentMethods.first()) }
    var bankName by remember { mutableStateOf("") }
    var isDueSale by remember { mutableStateOf(false) }

    val discount = discountText.toDoubleOrNull() ?: 0.0
    LaunchedEffect(discount) { cartViewModel.orderDiscount = discount }

    val rawTotal = cartViewModel.rawTotal
    var amountDueText by remember(rawTotal) {
        mutableStateOf(cartViewModel.grandTotal.trimZeros())
    }
    val total = cartViewModel.grandTotal
    // In an exchange the returned goods pay for part (or all) of the new items.
    val exchange = cartViewModel.exchange
    val toPay = exchange?.toPay(total) ?: total
    val giveBack = exchange?.giveBack(total) ?: 0.0
    val takingPayment = exchange == null || toPay > 0
    val amountPaid = amountPaidText.toDoubleOrNull() ?: 0.0
    val change = (amountPaid - toPay).coerceAtLeast(0.0)
    LaunchedEffect(Unit) { cartViewModel.refreshExchange() }

    fun applyAmountDue(text: String) {
        amountDueText = text
        val entered = text.toDoubleOrNull()
        cartViewModel.roundOffAdjustment = if (entered != null) entered - rawTotal else 0.0
    }

    LaunchedEffect(cartViewModel.lastCompletedSaleId) {
        cartViewModel.lastCompletedSaleId?.let { id ->
            // Consume it immediately: otherwise the NEXT time this screen is
            // entered (for a brand-new sale), this same leftover id from the
            // previous sale was still sitting here, firing right away and
            // taking the cashier straight to the OLD receipt instead of
            // letting them finish the sale they're currently on.
            cartViewModel.lastCompletedSaleId = null
            onComplete(id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (exchange == null) "Checkout" else "Exchange checkout") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                when {
                    exchange == null -> "Total due"
                    giveBack > 0 -> "To give back"
                    else -> "To pay"
                },
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                Money.format(
                    when {
                        exchange == null -> total
                        giveBack > 0 -> giveBack
                        else -> toPay
                    }
                ),
                style = MaterialTheme.typography.displaySmall
            )
            if (exchange != null) {
                Text("New items: ${Money.format(total)}")
                Text("Returned from ${exchange.invoiceNo}: -${Money.format(exchange.available)}")
                if (exchange.dueCancelled > 0) {
                    Text(
                        "(${Money.format(exchange.dueCancelled)} of the refund also clears the old bill's due)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = discountText,
                onValueChange = { if (canGiveDiscounts) discountText = it },
                label = { Text(if (canGiveDiscounts) "Order discount" else "Order discount (needs admin permission)") },
                enabled = canGiveDiscounts,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            Text("Amount due", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = amountDueText,
                onValueChange = { if (canGiveDiscounts) applyAmountDue(it) },
                enabled = canGiveDiscounts,
                label = {
                    Text(
                        if (canGiveDiscounts) "Computed: ${Money.format(rawTotal)}"
                        else "Computed: ${Money.format(rawTotal)} (typing a new amount needs admin permission)"
                    )
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    cartViewModel.roundTo(5)
                    amountDueText = cartViewModel.grandTotal.trimZeros()
                }) { Text("Round to 5") }
                OutlinedButton(onClick = {
                    cartViewModel.roundTo(10)
                    amountDueText = cartViewModel.grandTotal.trimZeros()
                }) { Text("Round to 10") }
                OutlinedButton(onClick = {
                    cartViewModel.clearRoundOff()
                    amountDueText = rawTotal.trimZeros()
                }) { Text("Exact") }
            }
            if (cartViewModel.roundOffAdjustment != 0.0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Round off: ${if (cartViewModel.roundOffAdjustment > 0) "+" else ""}${Money.format(cartViewModel.roundOffAdjustment)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))

            CustomerNameField(
                cartViewModel = cartViewModel,
                label = "Customer name (optional)",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            if (takingPayment || giveBack > 0) {
                Text(if (takingPayment) "Payment method" else "Give the money back by", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach { method ->
                        FilterChip(
                            selected = selectedMethod == method,
                            onClick = { selectedMethod = method },
                            label = { Text(method) }
                        )
                    }
                }

                if (selectedMethod == "Bank transfer") {
                    Spacer(Modifier.height(12.dp))
                    Text("Which bank?", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        commonBanks.forEach { bank ->
                            FilterChip(
                                selected = bankName == bank,
                                onClick = { bankName = bank },
                                label = { Text(bank) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bankName,
                        onValueChange = { bankName = it },
                        label = { Text("Bank name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            if (takingPayment) {
                Text("Payment status", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isDueSale, onClick = { isDueSale = false }, label = { Text("Paid in full") })
                    FilterChip(selected = isDueSale, onClick = { isDueSale = true }, label = { Text("Due / credit") })
                }
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = amountPaidText,
                    onValueChange = { amountPaidText = it },
                    label = { Text(if (isDueSale) "Amount received now (optional)" else "Amount received") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                if (isDueSale) {
                    val due = (toPay - amountPaid).coerceAtLeast(0.0)
                    Text(
                        "Due after this sale: ${Money.format(due)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text("Change due: ${Money.format(change)}", style = MaterialTheme.typography.titleMedium)
                }
            }

            cartViewModel.errorMessage?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    cartViewModel.errorMessage = null
                    // Non-cash, paid-in-full methods are assumed to be charged
                    // for the exact total; only cash tracks an amount tendered/
                    // change. A due/credit sale always uses whatever was typed
                    // (0 if left blank), since the whole point is to accept less.
                    val paid = when {
                        !takingPayment -> 0.0
                        isDueSale -> amountPaid
                        selectedMethod == "Cash" -> amountPaid
                        else -> toPay
                    }
                    cartViewModel.checkout(
                        amountPaid = paid,
                        paymentMethod = selectedMethod,
                        allowDue = takingPayment && isDueSale,
                        bankName = if (selectedMethod == "Bank transfer") bankName else null
                    )
                },
                enabled = !cartViewModel.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (exchange == null) "Complete sale" else "Complete exchange")
            }
        }
    }
}
