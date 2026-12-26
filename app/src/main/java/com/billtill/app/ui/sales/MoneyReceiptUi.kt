package com.billtill.app.ui.sales

import com.billtill.app.util.chargeName
import com.billtill.app.ui.common.PaymentChargeField
import com.billtill.app.data.PaymentCharge
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.i18n.docStr
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Sale
import com.billtill.app.ui.cart.paymentMethods
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.util.Money
import com.billtill.app.util.MoneyReceipt
import com.billtill.app.util.MoneyReceiptRender
import com.billtill.app.util.ThermalPrint
import com.billtill.app.util.trimZeros
import kotlinx.coroutines.launch

/**
 * Shows a money receipt (advance deposit or due payment) with buttons to
 * print it on the Bluetooth thermal printer, print it full page (A4 / any
 * printer / Save as PDF), or share it as text.
 *
 * @param heading shown above the receipt, e.g. "Payment saved".
 */
@Composable
fun MoneyReceiptDialog(
    receipt: MoneyReceipt,
    onDismiss: () -> Unit,
    heading: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPrinterPicker by remember { mutableStateOf(false) }

    if (showPrinterPicker) {
        PrinterPickerDialog(
            onDismiss = { showPrinterPicker = false },
            onPrinterChosen = { address ->
                showPrinterPicker = false
                ThermalPrint.send(context, address) { MoneyReceiptRender.thermal(it, receipt) }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading ?: receipt.title.lowercase().replaceFirstChar { it.uppercase() }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val design = remember(receipt) { MoneyReceiptRender.forPreview(context, receipt) }
                DesignedDocument(design.first, design.second)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showPrinterPicker = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.thermal))
                    }
                    OutlinedButton(
                        onClick = {
                            MoneyReceiptRender.printA4(context, receipt)
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.fixed_a4))
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { scope.launch { MoneyReceiptRender.sharePdf(context, receipt) } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(str(R.string.fixed_pdf))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, MoneyReceiptRender.text(context, receipt))
                        }
                        context.startActivity(Intent.createChooser(intent, str(R.string.share_receipt)))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(str(R.string.share_as_text))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.done)) }
        }
    )
}

/**
 * Records money received against a due bill: how much, how it was paid
 * (cash, card, bank transfer with the bank, mobile payment, other) and an
 * optional note. Calls [onReceived] with the saved payment, whose receipt
 * can then be printed.
 */
@Composable
fun ReceiveDuePaymentDialog(
    sale: Sale,
    staffId: Long?,
    staffName: String?,
    onDismiss: () -> Unit,
    onReceived: (DuePayment) -> Unit
) {
    val app = billTillApp()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val banks = remember { SettingsPrefs.bankNames(context) }
    var amountText by rememberSaveable(sale.id) { mutableStateOf("") }
    var method by rememberSaveable(sale.id) { mutableStateOf(paymentMethods.first()) }
    var bankName by rememberSaveable(sale.id) { mutableStateOf("") }
    var note by rememberSaveable(sale.id) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val amount = amountText.toAmountOrNull() ?: 0.0
    val tooMuch = amount > sale.dueAmount + 0.009
    val remainingAfter = (sale.dueAmount - amount).coerceAtLeast(0.0)
    val rates = remember { PaymentCharge.decode(SettingsPrefs.paymentRates(context)) }
    val rate = PaymentCharge.rateFor(rates, method, bankName)
    var chargeText by rememberSaveable(sale.id, method, bankName) { mutableStateOf("") }
    val charge = PaymentCharge.charge(rate, chargeText, amount)
    val chargeUnreadable = rate != null && chargeText.isNotBlank() && chargeText.toAmountOrNull() == null

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(str(R.string.receive_payment_for, sale.invoiceNo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!sale.customerName.isNullOrBlank()) Text(str(R.string.customer_is, sale.customerName))
                Text(str(R.string.currently_due, Money.format(sale.dueAmount)), fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it; error = null },
                    label = { Text(str(R.string.amount_received)) },
                    isError = tooMuch,
                    supportingText = {
                        when {
                            tooMuch -> Text(str(R.string.more_than_due))
                            amount > 0 -> Text(str(R.string.still_due_after, Money.format(remainingAfter)))
                            else -> {}
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { amountText = sale.dueAmount.trimZeros(); error = null }) {
                    Text(str(R.string.full_amount, Money.format(sale.dueAmount)))
                }
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.paid_by), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(StoredText.paymentMethod(m)) })
                    }
                }
                if (method == "Bank transfer") {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach { bank ->
                            FilterChip(selected = bankName == bank, onClick = { bankName = bank }, label = { Text(bank) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = bankName,
                        onValueChange = { bankName = it },
                        label = { Text(str(R.string.bank_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (rate != null) {
                    Spacer(Modifier.height(8.dp))
                    PaymentChargeField(
                        chargeName(method, bankName), PaymentCharge.on(rate, amount), amount, charge, chargeText
                    ) { chargeText = it }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(str(R.string.note_optional)) },
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && amount > 0 && !tooMuch && !chargeUnreadable,
                onClick = {
                    saving = true
                    scope.launch {
                        val saved = try {
                            app.repository.receiveDuePayment(
                                saleId = sale.id,
                                amount = amount,
                                paymentMethod = method,
                                bankName = if (method == "Bank transfer") bankName else null,
                                note = note,
                                staffId = staffId,
                                staffName = staffName,
                                chargeOn = { applied -> PaymentCharge.charge(rate, chargeText, applied) }
                            )
                        } catch (e: Exception) {
                            null
                        }
                        saving = false
                        if (saved != null) {
                            onReceived(saved)
                        } else {
                            error = str(R.string.couldnt_save_payment)
                        }
                    }
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
