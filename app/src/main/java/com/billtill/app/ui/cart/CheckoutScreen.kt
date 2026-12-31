package com.billtill.app.ui.cart

import com.billtill.app.util.qtyText
import com.billtill.app.ui.common.PaymentChargeField
import com.billtill.app.data.PayPart
import com.billtill.app.data.PaymentOptions
import com.billtill.app.util.chargeName
import com.billtill.app.data.PaymentCharge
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.money
import com.billtill.app.ui.customers.CustomerNameField
import com.billtill.app.ui.customers.NewCustomerPhoneField
import com.billtill.app.util.Money
import com.billtill.app.util.trimZeros

/** A further payment on a split bill, as typed. */
private data class SplitRow(val method: String, val bank: String = "", val amount: String = "", val charge: String = "")

private val splitRowsSaver = listSaver<SnapshotStateList<SplitRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.method, it.bank, it.amount, it.charge) } },
    restore = { saved -> saved.chunked(4).map { SplitRow(it[0], it[1], it[2], it[3]) }.toMutableStateList() }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onComplete: (Long) -> Unit
) {
    val context = LocalContext.current
    val methods = remember { SettingsPrefs.paymentMethods(context) }
    // Typing a lower amount due is a discount too, so it needs the same permission.
    // Round to 5 / 10 stays open to everyone: it's a small, recorded round-off.
    val canGiveDiscounts = cartViewModel.can(com.billtill.app.data.Permission.GIVE_DISCOUNTS)
    var discountText by remember { mutableStateOf(if (cartViewModel.appliedDiscount == 0.0) "" else cartViewModel.appliedDiscount.qtyText()) }
    var amountPaidText by rememberSaveable { mutableStateOf("") }
    var selectedMethod by rememberSaveable { mutableStateOf(PaymentOptions.CASH) }
    var bankName by rememberSaveable { mutableStateOf("") }
    var isDueSale by rememberSaveable { mutableStateOf(false) }
    var pickupLater by rememberSaveable { mutableStateOf(false) }
    var isSplit by rememberSaveable { mutableStateOf(false) }
    // The payments after the first one, when the bill is split.
    val rows = rememberSaveable(saver = splitRowsSaver) {
        mutableStateListOf(SplitRow(if (PaymentOptions.BANK in methods) PaymentOptions.BANK else methods.getOrElse(1) { PaymentOptions.CASH }))
    }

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
    // In a split, a last box left empty on a paid-in-full bill takes the rest.
    val splitOn = isSplit && takingPayment
    val typedBeforeLast = money(amountPaid + rows.dropLast(1).sumOf { it.amount.toAmountOrNull() ?: 0.0 })
    val rest = money(toPay - typedBeforeLast).coerceAtLeast(0.0)
    val rowAmounts = rows.mapIndexed { i, row ->
        if (row.amount.isBlank() && !isDueSale && i == rows.lastIndex) rest
        else row.amount.toAmountOrNull() ?: 0.0
    }
    val handedOver = if (splitOn) money(amountPaid + rowAmounts.sum()) else amountPaid

    // Payment charges go on top of what is paid by that method, never on the cash. The amounts
    // typed here are the bill's own money; the charge is added to them when the sale is saved.
    val rates = remember { PaymentCharge.decode(SettingsPrefs.paymentRates(context)) }
    val firstRate = if (takingPayment) PaymentCharge.rateFor(rates, selectedMethod, bankName) else null
    val rowRates = rows.map { if (splitOn) PaymentCharge.rateFor(rates, it.method, it.bank) else null }
    // A charge typed over the automatic one belongs to that method and bank only.
    var firstChargeText by rememberSaveable(selectedMethod, bankName) { mutableStateOf("") }
    val firstBase = when {
        splitOn || isDueSale -> minOf(amountPaid, toPay)
        else -> toPay
    }.coerceAtLeast(0.0)
    val rowBases = rowAmounts.map { minOf(it, toPay).coerceAtLeast(0.0) }
    val firstCharge = PaymentCharge.charge(firstRate, firstChargeText, firstBase)
    val rowCharges = rows.indices.map { PaymentCharge.charge(rowRates[it], rows[it].charge, rowBases[it]) }
    val charges = money(firstCharge + rowCharges.sum())
    // Paid in full one way, with a charge: there is no amount to type and no change.
    val chargedInFull = !splitOn && !isDueSale && firstRate != null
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

            val offersOff = money(cartViewModel.offerTotal + cartViewModel.billOffer)
            if (offersOff > 0) {
                Text(str(R.string.offers_saved, Money.format(offersOff)))
                Spacer(Modifier.height(8.dp))
            }
            OutlinedTextField(
                value = discountText,
                // A discount bigger than the goods is a typo: the keystroke is refused.
                onValueChange = {
                    if (canGiveDiscounts && '-' !in it && (it.toAmountOrNull() ?: 0.0) <= cartViewModel.subTotal - cartViewModel.offerTotal - cartViewModel.billOffer) {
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

            // Above the amount due, which the charges are part of.
            ExtraChargesSection(cartViewModel)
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
            NewCustomerPhoneField(cartViewModel)
            Spacer(Modifier.height(16.dp))

            if (takingPayment || giveBack > 0) {
                Text(if (takingPayment) str(R.string.payment_method) else str(R.string.give_money_back_by), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                PaymentMethodPicker(selectedMethod, bankName, { selectedMethod = it }, { bankName = it })
                if (takingPayment) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(str(R.string.split_payment), style = MaterialTheme.typography.titleMedium)
                            Text(str(R.string.split_payment_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = isSplit, onCheckedChange = { isSplit = it }, modifier = Modifier.testTag("split_switch"))
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (firstRate != null) {
                PaymentChargeField(
                    chargeName(selectedMethod, bankName, onBill = true), PaymentCharge.on(firstRate, firstBase), firstBase, firstCharge, firstChargeText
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
                    rows.forEachIndexed { i, row ->
                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(str(R.string.payment_number, i + 2), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            if (rows.size > 1) {
                                IconButton(onClick = { rows.removeAt(i) }) {
                                    Icon(Icons.Default.Close, contentDescription = str(R.string.remove_payment, i + 2))
                                }
                            }
                        }
                        // Another method or bank has another rate, so a typed charge is dropped.
                        PaymentMethodPicker(
                            row.method, row.bank,
                            { rows[i] = rows[i].copy(method = it, charge = "") },
                            { rows[i] = rows[i].copy(bank = it, charge = "") }
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = row.amount,
                            onValueChange = { if ('-' !in it) rows[i] = rows[i].copy(amount = it) },
                            label = { Text(str(R.string.amount_by, StoredText.paymentMethod(row.method))) },
                            supportingText = {
                                if (!isDueSale && row.amount.isBlank() && i == rows.lastIndex) {
                                    Text(str(R.string.split_rest, Money.format(rest)))
                                }
                            },
                            isError = unreadable(row.amount),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (rowRates[i] != null) {
                            Spacer(Modifier.height(8.dp))
                            PaymentChargeField(
                                chargeName(row.method, row.bank, onBill = true), PaymentCharge.on(rowRates[i], rowBases[i]),
                                rowBases[i], rowCharges[i], row.charge
                            ) { rows[i] = rows[i].copy(charge = it) }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val used = rows.map { it.method } + selectedMethod
                            val next = methods.firstOrNull { it != PaymentOptions.CASH && it !in used }
                                ?: methods.getOrElse(1) { PaymentOptions.CASH }
                            rows.add(SplitRow(next))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(str(R.string.add_payment)) }
                    if (!isDueSale && toPay - handedOver > 0.005) {
                        Text(str(R.string.split_remaining, Money.format(money(toPay - handedOver))), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (isDueSale) {
                    val due = (toPay - handedOver).coerceAtLeast(0.0)
                    Text(
                        str(R.string.due_after_sale, Money.format(due)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!chargedInFull && (splitOn || selectedMethod == "Cash")) {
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
                        rows.indices.any { rowRates[it] != null && unreadable(rows[it].charge) } -> str(R.string.payment_charges)
                        takingPayment && !chargedInFull && unreadable(amountPaidText) -> str(R.string.amount_received)
                        splitOn && rows.any { unreadable(it.amount) } -> str(R.string.amount_received)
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
                    // Two payments by the same method print as one charge line.
                    val paymentCharges = (
                        listOf(chargeName(selectedMethod, bankName, onBill = true) to firstCharge) +
                            rows.indices.map { chargeName(rows[it].method, rows[it].bank, onBill = true) to rowCharges[it] }
                        )
                        .filter { it.second > 0.0 }
                        .groupBy({ docStr(R.string.payment_charge_label, it.first) }, { it.second })
                        .map { (label, amounts) -> ResolvedCharge(label, money(amounts.sum())) }
                    if (splitOn) {
                        val result = SplitPayment.settle(
                            money(toPay + charges),
                            listOf(PayPart(selectedMethod, bankName, money(amountPaid + firstCharge))) +
                                rows.indices.map { PayPart(rows[it].method, rows[it].bank, money(rowAmounts[it] + rowCharges[it])) }
                        )
                        when (result) {
                            is SplitResult.Problem -> cartViewModel.errorMessage = str(
                                when (result.problem) {
                                    SplitProblem.NEEDS_AMOUNTS -> R.string.split_needs_amounts
                                    SplitProblem.CHANGE_NEEDS_CASH -> R.string.split_change_needs_cash
                                }
                            )
                            is SplitResult.Ok -> cartViewModel.checkout(
                                amountPaid = result.paid,
                                paymentMethod = result.main.method,
                                allowDue = isDueSale,
                                bankName = result.main.bankName,
                                pickupLater = pickupLater,
                                split = result.others,
                                paymentCharges = paymentCharges
                            )
                        }
                        return@Button
                    }
                    val paid = when {
                        !takingPayment -> 0.0
                        isDueSale -> money(amountPaid + firstCharge)
                        selectedMethod == "Cash" -> amountPaid
                        // Less than the bill was typed: don't record it as paid in full.
                        !chargedInFull && amountPaidText.isNotBlank() && amountPaid < toPay - 0.005 -> amountPaid
                        else -> money(toPay + firstCharge)
                    }
                    cartViewModel.checkout(
                        amountPaid = paid,
                        paymentMethod = selectedMethod,
                        allowDue = takingPayment && isDueSale,
                        bankName = if (PaymentOptions.takesDetail(selectedMethod)) bankName else null,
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

/**
 * The method chips, and the bank or mobile service where the method has one.
 * Changing the method clears that name, so "bKash" can't end up as a bank.
 */
@Composable
internal fun PaymentMethodPicker(
    method: String,
    bankName: String,
    onMethod: (String) -> Unit,
    onBank: (String) -> Unit
) {
    val context = LocalContext.current
    val methods = remember { SettingsPrefs.paymentMethods(context) }
    val banks = remember { SettingsPrefs.bankNames(context) }
    val mobiles = remember { SettingsPrefs.mobileNames(context) }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // A record saved with a method since switched off still shows it.
        (if (method in methods) methods else methods + method).forEach {
            FilterChip(
                selected = method == it,
                onClick = {
                    if (method != it) {
                        onBank("")
                        onMethod(it)
                    }
                },
                label = { Text(StoredText.paymentMethod(it)) }
            )
        }
    }
    if (PaymentOptions.takesDetail(method)) {
        val mobile = method == PaymentOptions.MOBILE
        Spacer(Modifier.height(12.dp))
        Text(str(if (mobile) R.string.which_mobile else R.string.which_bank), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (if (mobile) mobiles else banks).forEach { name ->
                FilterChip(selected = bankName == name, onClick = { onBank(name) }, label = { Text(name) })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = bankName,
            onValueChange = onBank,
            label = { Text(str(if (mobile) R.string.mobile_name else R.string.bank_name)) },
            singleLine = true,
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
