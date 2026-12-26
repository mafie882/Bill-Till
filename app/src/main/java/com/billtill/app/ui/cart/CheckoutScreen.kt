package com.billtill.app.ui.cart

import com.billtill.app.data.PayPart
import com.billtill.app.data.PaymentCharge
import com.billtill.app.data.PaymentRate
import com.billtill.app.data.ResolvedCharge
import com.billtill.app.i18n.docStr
import com.billtill.app.data.SplitPayment
import com.billtill.app.data.SplitProblem
import com.billtill.app.data.SplitResult
import com.billtill.app.i18n.StoredText
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.money
import com.billtill.app.ui.customers.CustomerNameField
import com.billtill.app.util.Money
import com.billtill.app.util.trimZeros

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
    val canGiveDiscounts = cartViewModel.can(com.billtill.app.data.Permission.GIVE_DISCOUNTS)
    var discountText by remember { mutableStateOf(if (cartViewModel.appliedDiscount == 0.0) "" else cartViewModel.appliedDiscount.toString()) }
    var amountPaidText by rememberSaveable { mutableStateOf("") }
    var selectedMethod by rememberSaveable { mutableStateOf(paymentMethods.first()) }
    var bankName by rememberSaveable { mutableStateOf("") }
    var isDueSale by rememberSaveable { mutableStateOf(false) }
    var pickupLater by rememberSaveable { mutableStateOf(false) }
    var isSplit by rememberSaveable { mutableStateOf(false) }
    var secondMethod by rememberSaveable { mutableStateOf("Bank transfer") }
    var secondBank by rememberSaveable { mutableStateOf("") }
    var secondText by rememberSaveable { mutableStateOf("") }

    val discount = discountText.toAmountOrNull() ?: 0.0
    LaunchedEffect(discount) { cartViewModel.orderDiscount = discount }

    val rawTotal = cartViewModel.rawTotal
    var amountDueText by remember(rawTotal) {
        mutableStateOf(cartViewModel.grandTotal.trimZeros())
    }
    val total = cartViewModel.grandTotal
    // In an exchange the returned goods pay for part (or all) of the new items.
    val exchange = cartViewModel.exchange
    // An advance already paid comes off the bill. Not offered during an exchange.
    val canUseAdvance = exchange == null && cartViewModel.can(com.billtill.app.data.Permission.MANAGE_CREDIT_DUE)
    val advance = cartViewModel.advance.takeIf { exchange == null }
    val advanceApplied = if (advance != null) cartViewModel.advanceOn(total) else 0.0
    val toPay = exchange?.toPay(total) ?: money(total - advanceApplied)
    val giveBack = exchange?.giveBack(total) ?: 0.0
    val takingPayment = (exchange == null && advance == null) || toPay > 0
    var choosingAdvance by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { cartViewModel.refreshAdvances() }
    val amountPaid = amountPaidText.toAmountOrNull() ?: 0.0
    // In a split, a second box left empty on a paid-in-full bill takes the rest.
    val splitOn = isSplit && takingPayment
    val secondAmount = if (secondText.isBlank() && !isDueSale) money(toPay - amountPaid).coerceAtLeast(0.0)
        else secondText.toAmountOrNull() ?: 0.0
    val handedOver = if (splitOn) money(amountPaid + secondAmount) else amountPaid

    // Payment charges go on top of what is paid by that method, never on the cash. The amounts
    // typed here are the bill's own money; the charge is added to them when the sale is saved.
    val rates = remember { PaymentCharge.decode(SettingsPrefs.paymentRates(context)) }
    val firstRate = if (takingPayment) PaymentCharge.rateFor(rates, selectedMethod, bankName) else null
    val secondRate = if (splitOn) PaymentCharge.rateFor(rates, secondMethod, secondBank) else null
    // A charge typed over the automatic one belongs to that method and bank only.
    var firstChargeText by rememberSaveable(selectedMethod, bankName) { mutableStateOf("") }
    var secondChargeText by rememberSaveable(secondMethod, secondBank) { mutableStateOf("") }
    val firstBase = when {
        splitOn || isDueSale -> minOf(amountPaid, toPay)
        else -> toPay
    }.coerceAtLeast(0.0)
    val secondBase = minOf(secondAmount, toPay).coerceAtLeast(0.0)
    fun chargeOn(rate: PaymentRate?, typed: String, base: Double): Double = when {
        rate == null || base <= 0.0 -> 0.0
        typed.isBlank() -> PaymentCharge.on(rate, base)
        else -> money(typed.toAmountOrNull() ?: 0.0)
    }
    val firstCharge = chargeOn(firstRate, firstChargeText, firstBase)
    val secondCharge = chargeOn(secondRate, secondChargeText, secondBase)
    val charges = money(firstCharge + secondCharge)
    // Paid in full one way, with a charge: there is no amount to type and no change.
    val chargedInFull = !splitOn && !isDueSale && firstRate != null
    fun chargeName(method: String, bank: String) =
        if (method == "Bank transfer" && bank.isNotBlank()) bank.trim()
        else StoredText.paymentMethod(method, onBill = true)
    val change = (handedOver - toPay).coerceAtLeast(0.0)
    LaunchedEffect(Unit) { cartViewModel.refreshExchange() }

    // A typed amount that can't be read would otherwise count as nothing.
    fun unreadable(text: String) = text.isNotBlank() && text.toAmountOrNull() == null

    fun applyAmountDue(text: String) {
        amountDueText = text
        val entered = text.toAmountOrNull()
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
                title = { Text(if (exchange == null) str(R.string.checkout) else str(R.string.exchange_checkout)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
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
                    exchange == null && advance == null -> str(R.string.total_due)
                    giveBack > 0 -> str(R.string.to_give_back)
                    else -> str(R.string.to_pay)
                },
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                Money.format(
                    when {
                        giveBack > 0 -> giveBack
                        else -> money(toPay + charges)
                    }
                ),
                style = MaterialTheme.typography.displaySmall
            )
            if (charges > 0.0) Text(str(R.string.includes_charges, Money.format(charges)))
            if (exchange != null) {
                Text(str(R.string.new_items_total, Money.format(total)))
                Text(str(R.string.returned_from_line, exchange.invoiceNo, Money.format(exchange.available)))
                if (exchange.dueCancelled > 0) {
                    Text(
                        str(R.string.clears_old_due, Money.format(exchange.dueCancelled)),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (advance != null) {
                Text(str(R.string.bill_total_value, Money.format(total)))
                Text(str(R.string.less_advance, "${advance.orderNo} (${advance.customerName})", Money.format(advanceApplied)))
                if (advance.held - advanceApplied > 0.005) {
                    Text(
                        str(R.string.advance_left_over, Money.format(money(advance.held - advanceApplied))),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(onClick = { cartViewModel.removeAdvance() }) { Text(str(R.string.remove_advance)) }
            } else if (canUseAdvance && cartViewModel.openAdvances.isNotEmpty()) {
                TextButton(onClick = { choosingAdvance = true }) { Text(str(R.string.use_advance)) }
            }
            if (choosingAdvance) {
                AdvancePickerDialog(
                    cartViewModel = cartViewModel,
                    onDismiss = { choosingAdvance = false }
                )
            }
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = discountText,
                // A discount bigger than the goods is a typo: the keystroke is refused.
                onValueChange = {
                    if (canGiveDiscounts && '-' !in it && (it.toAmountOrNull() ?: 0.0) <= cartViewModel.subTotal) {
                        discountText = it
                    }
                },
                label = { Text(if (canGiveDiscounts) str(R.string.order_discount) else str(R.string.order_discount_locked)) },
                isError = unreadable(discountText),
                enabled = canGiveDiscounts,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            Text(str(R.string.amount_due), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = amountDueText,
                onValueChange = { if (canGiveDiscounts && '-' !in it) applyAmountDue(it) },
                enabled = canGiveDiscounts,
                isError = unreadable(amountDueText),
                label = {
                    Text(
                        if (canGiveDiscounts) str(R.string.computed, Money.format(rawTotal))
                        else str(R.string.computed_locked, Money.format(rawTotal))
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
                }) { Text(str(R.string.round_to_5)) }
                OutlinedButton(onClick = {
                    cartViewModel.roundTo(10)
                    amountDueText = cartViewModel.grandTotal.trimZeros()
                }) { Text(str(R.string.round_to_10)) }
                OutlinedButton(onClick = {
                    cartViewModel.clearRoundOff()
                    amountDueText = rawTotal.trimZeros()
                }) { Text(str(R.string.exact)) }
            }
            if (cartViewModel.roundOffAdjustment != 0.0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.round_off_value, if (cartViewModel.roundOffAdjustment > 0) "+" else "", Money.format(cartViewModel.roundOffAdjustment)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))

            CustomerNameField(
                cartViewModel = cartViewModel,
                label = if (takingPayment && isDueSale && toPay - handedOver > 0.009) {
                    str(R.string.customer_name_for_due)
                } else {
                    str(R.string.customer_name_optional)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            if (takingPayment || giveBack > 0) {
                Text(if (takingPayment) str(R.string.payment_method) else str(R.string.give_money_back_by), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                PaymentMethodPicker(selectedMethod, bankName, commonBanks, { selectedMethod = it }, { bankName = it })
                if (takingPayment) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(str(R.string.split_payment), style = MaterialTheme.typography.titleMedium)
                            Text(str(R.string.split_payment_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = isSplit, onCheckedChange = { isSplit = it }, modifier = Modifier.testTag("split_switch"))
                    }
                    if (isSplit) {
                        Spacer(Modifier.height(12.dp))
                        Text(str(R.string.second_payment_method), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        PaymentMethodPicker(secondMethod, secondBank, commonBanks, { secondMethod = it }, { secondBank = it })
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (firstRate != null) {
                PaymentChargeField(
                    chargeName(selectedMethod, bankName), firstRate, firstBase, firstCharge, firstChargeText
                ) { firstChargeText = it }
            }

            if (takingPayment) {
                Text(str(R.string.payment_status), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isDueSale, onClick = { isDueSale = false }, label = { Text(str(R.string.paid_in_full)) })
                    FilterChip(selected = isDueSale, onClick = { isDueSale = true }, label = { Text(str(R.string.due_credit)) })
                }
                Spacer(Modifier.height(16.dp))

                if (!chargedInFull) {
                    OutlinedTextField(
                        value = amountPaidText,
                        onValueChange = { if ('-' !in it) amountPaidText = it },
                        label = {
                            Text(
                                when {
                                    isSplit -> str(R.string.amount_by, StoredText.paymentMethod(selectedMethod))
                                    isDueSale -> str(R.string.received_now_optional)
                                    else -> str(R.string.amount_received)
                                }
                            )
                        },
                        isError = unreadable(amountPaidText),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isSplit) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = secondText,
                        onValueChange = { if ('-' !in it) secondText = it },
                        label = { Text(str(R.string.amount_by, StoredText.paymentMethod(secondMethod))) },
                        supportingText = {
                            if (!isDueSale && secondText.isBlank()) Text(str(R.string.split_rest, Money.format(secondAmount)))
                        },
                        isError = unreadable(secondText),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (secondRate != null) {
                    Spacer(Modifier.height(8.dp))
                    PaymentChargeField(
                        chargeName(secondMethod, secondBank), secondRate, secondBase, secondCharge, secondChargeText
                    ) { secondChargeText = it }
                }
                Spacer(Modifier.height(8.dp))
                if (isDueSale) {
                    val due = (toPay - handedOver).coerceAtLeast(0.0)
                    Text(
                        str(R.string.due_after_sale, Money.format(due)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!chargedInFull) {
                    Text(str(R.string.change_due, Money.format(change)), style = MaterialTheme.typography.titleMedium)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.pickup_later), style = MaterialTheme.typography.titleMedium)
                    Text(str(R.string.pickup_later_hint), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = pickupLater, onCheckedChange = { pickupLater = it })
            }

            cartViewModel.errorMessage?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    cartViewModel.errorMessage = null
                    val badField = when {
                        unreadable(discountText) -> str(R.string.order_discount)
                        unreadable(amountDueText) -> str(R.string.amount_due)
                        firstRate != null && unreadable(firstChargeText) -> str(R.string.payment_charges)
                        secondRate != null && unreadable(secondChargeText) -> str(R.string.payment_charges)
                        takingPayment && !chargedInFull && unreadable(amountPaidText) -> str(R.string.amount_received)
                        splitOn && unreadable(secondText) -> str(R.string.amount_received)
                        else -> null
                    }
                    if (badField != null) {
                        cartViewModel.errorMessage = str(R.string.field_needs_number, badField)
                        return@Button
                    }
                    // Non-cash, paid-in-full methods are assumed to be charged
                    // for the exact total; only cash tracks an amount tendered/
                    // change. A due/credit sale always uses whatever was typed
                    // (0 if left blank), since the whole point is to accept less.
                    val paymentCharges = listOf(
                        ResolvedCharge(docStr(R.string.payment_charge_label, chargeName(selectedMethod, bankName)), firstCharge),
                        ResolvedCharge(docStr(R.string.payment_charge_label, chargeName(secondMethod, secondBank)), secondCharge)
                    ).filter { it.amount > 0.0 }
                    if (splitOn) {
                        val result = SplitPayment.settle(
                            money(toPay + charges),
                            PayPart(selectedMethod, bankName, money(amountPaid + firstCharge)),
                            PayPart(secondMethod, secondBank, money(secondAmount + secondCharge))
                        )
                        when (result) {
                            is SplitResult.Problem -> cartViewModel.errorMessage = str(
                                when (result.problem) {
                                    SplitProblem.NEEDS_TWO -> R.string.split_needs_two
                                    SplitProblem.SAME_METHOD -> R.string.split_same_method
                                    SplitProblem.CHANGE_NEEDS_CASH -> R.string.split_change_needs_cash
                                }
                            )
                            is SplitResult.Ok -> cartViewModel.checkout(
                                amountPaid = result.paid,
                                paymentMethod = result.main.method,
                                allowDue = isDueSale,
                                bankName = result.main.bankName,
                                pickupLater = pickupLater,
                                split = result.other,
                                paymentCharges = paymentCharges
                            )
                        }
                        return@Button
                    }
                    val paid = when {
                        !takingPayment -> 0.0
                        isDueSale -> money(amountPaid + firstCharge)
                        selectedMethod == "Cash" -> amountPaid
                        else -> money(toPay + firstCharge)
                    }
                    cartViewModel.checkout(
                        amountPaid = paid,
                        paymentMethod = selectedMethod,
                        allowDue = takingPayment && isDueSale,
                        bankName = if (selectedMethod == "Bank transfer") bankName else null,
                        pickupLater = pickupLater,
                        paymentCharges = paymentCharges
                    )
                },
                enabled = !cartViewModel.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (exchange == null) str(R.string.complete_sale) else str(R.string.complete_exchange))
            }
        }
    }
}

/** The charge for one method: filled from the owner's rate, and can be typed over. */
@Composable
private fun PaymentChargeField(
    name: String,
    rate: PaymentRate,
    base: Double,
    charge: Double,
    typed: String,
    onTyped: (String) -> Unit
) {
    val automatic = PaymentCharge.on(rate, base)
    OutlinedTextField(
        value = typed,
        onValueChange = { if ('-' !in it) onTyped(it) },
        label = { Text(str(R.string.payment_charge_label, name)) },
        placeholder = { Text(automatic.trimZeros()) },
        supportingText = { Text(str(R.string.charge_from_rate, Money.format(automatic))) },
        isError = typed.isNotBlank() && typed.toAmountOrNull() == null,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    if (base > 0.0) {
        Text(str(R.string.customer_pays_by, name, Money.format(money(base + charge))), style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(12.dp))
}

/** The method chips, and the bank when it is a bank transfer. */
@Composable
private fun PaymentMethodPicker(
    method: String,
    bankName: String,
    banks: List<String>,
    onMethod: (String) -> Unit,
    onBank: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        paymentMethods.forEach {
            FilterChip(selected = method == it, onClick = { onMethod(it) }, label = { Text(StoredText.paymentMethod(it)) })
        }
    }
    if (method == "Bank transfer") {
        Spacer(Modifier.height(12.dp))
        Text(str(R.string.which_bank), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            banks.forEach { bank ->
                FilterChip(selected = bankName == bank, onClick = { onBank(bank) }, label = { Text(bank) })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = bankName,
            onValueChange = onBank,
            label = { Text(str(R.string.bank_name)) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The open advances, this customer's first. */
@Composable
private fun AdvancePickerDialog(cartViewModel: CartViewModel, onDismiss: () -> Unit) {
    val name = cartViewModel.customerName.trim()
    val id = cartViewModel.customerId
    val orders = cartViewModel.openAdvances.sortedByDescending { (order, _) ->
        (id != null && order.customerId == id) || (name.isNotEmpty() && order.customerName.equals(name, ignoreCase = true))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.use_advance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                orders.forEach { (order, held) ->
                    ListItem(
                        headlineContent = { Text("${order.orderNo} · ${order.customerName}") },
                        supportingContent = {
                            Column {
                                Text(order.itemsDescription)
                                Text(str(R.string.advance_held, Money.format(held)))
                            }
                        },
                        modifier = Modifier.clickable {
                            cartViewModel.pickAdvance(order, held)
                            onDismiss()
                        }
                    )
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.close)) } }
    )
}
