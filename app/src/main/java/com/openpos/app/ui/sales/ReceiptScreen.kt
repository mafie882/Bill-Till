package com.openpos.app.ui.sales

import com.openpos.app.i18n.docStr
import com.openpos.app.R
import com.openpos.app.i18n.str
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.ReturnMath
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.dueClearedByReturns
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Refund
import com.openpos.app.data.entity.RefundItem
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import com.openpos.app.data.moneyAtSale
import com.openpos.app.data.settledLabel
import com.openpos.app.receipt.BillOutput
import com.openpos.app.ui.common.LocalProductImage
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.util.A4Printer
import com.openpos.app.util.BtPrinter
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.MoneyReceipt
import com.openpos.app.util.MoneyReceipts
import com.openpos.app.util.NumberToWords
import com.openpos.app.util.paymentLabel
import com.openpos.app.util.qtyText
import kotlinx.coroutines.launch
import java.io.File
import android.util.Base64

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptScreen(
    saleId: Long,
    cartViewModel: com.openpos.app.ui.cart.CartViewModel? = null,
    /** Opens the return / refund / exchange screen for this bill. */
    onReturn: () -> Unit = {},
    onDone: () -> Unit
) {
    val vm = appViewModel { app -> SalesViewModel(app.repository) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sale by remember { mutableStateOf<Sale?>(null) }
    var items by remember { mutableStateOf<List<SaleItem>>(emptyList()) }
    var duePayments by remember { mutableStateOf<List<DuePayment>>(emptyList()) }
    var showReceivePayment by rememberSaveable { mutableStateOf(false) }
    var moneyReceipt by remember { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }
    var returns by remember { mutableStateOf<List<Pair<Refund, List<RefundItem>>>>(emptyList()) }
    var returnedQty by remember { mutableStateOf<Map<Long, Double>>(emptyMap()) }
    var showPrintMethodDialog by rememberSaveable { mutableStateOf(false) }
    var showPrinterPicker by rememberSaveable { mutableStateOf(false) }
    var showShareDialog by rememberSaveable { mutableStateOf(false) }
    var showVoidDialog by rememberSaveable { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(saleId, refreshTrigger) {
        sale = vm.getSale(saleId)
        items = vm.getItems(saleId)
        duePayments = vm.getDuePayments(saleId)
        returns = vm.getReturns(saleId)
        returnedQty = vm.getReturnedQuantities(items)
    }

    if (showReceivePayment) {
        sale?.let { s ->
            ReceiveDuePaymentDialog(
                sale = s,
                staffId = cartViewModel?.loggedInStaffId,
                staffName = cartViewModel?.loggedInStaffName,
                onDismiss = { showReceivePayment = false },
                onReceived = { payment ->
                    showReceivePayment = false
                    moneyReceipt = MoneyReceipts.duePayment(s, payment) to str(R.string.payment_saved)
                    refreshTrigger++
                }
            )
        }
    }

    if (showVoidDialog) {
        sale?.let { s ->
            VoidSaleDialog(
                sale = s,
                items = items,
                vm = vm,
                voidedBy = cartViewModel?.loggedInStaffName,
                onDismiss = { showVoidDialog = false },
                onVoided = {
                    showVoidDialog = false
                    refreshTrigger++
                }
            )
        }
    }

    moneyReceipt?.let { (receipt, heading) ->
        MoneyReceiptDialog(receipt = receipt, heading = heading, onDismiss = { moneyReceipt = null })
    }

    if (showPrintMethodDialog) {
        sale?.let { s ->
            AlertDialog(
                onDismissRequest = { showPrintMethodDialog = false },
                title = { Text(str(R.string.how_print)) },
                text = {
                    Column {
                        Text(
                            str(R.string.print_explain),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showPrintMethodDialog = false
                        val businessName = SettingsPrefs.businessName(context).ifBlank { "OpenPOS" }
                        val html = buildReceiptHtml(context, businessName, s, items, duePayments)
                        A4Printer.printHtml(context, s.invoiceNo, html)
                    }) { Text(str(R.string.full_page_a4)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showPrintMethodDialog = false
                        showPrinterPicker = true
                    }) { Text(str(R.string.thermal_printer)) }
                }
            )
        }
    }

    if (showPrinterPicker) {
        sale?.let { s ->
            PrinterPickerDialog(
                onDismiss = { showPrinterPicker = false },
                onPrinterChosen = { address ->
                    showPrinterPicker = false
                    scope.launch {
                        val bytes = runCatching { BillOutput.thermal(context, s, items, duePayments) }.getOrNull()
                        val msg = when {
                            bytes == null -> str(R.string.couldnt_draw_bill)
                            BtPrinter.print(context, address, bytes).isSuccess -> str(R.string.sent_to_printer)
                            else -> str(R.string.printer_unreachable)
                        }
                        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }

    if (showShareDialog) {
        sale?.let { s ->
            AlertDialog(
                onDismissRequest = { showShareDialog = false },
                title = { Text(str(R.string.share_receipt)) },
                text = { Text(str(R.string.share_explain)) },
                confirmButton = {
                    TextButton(onClick = {
                        showShareDialog = false
                        scope.launch {
                            runCatching { BillOutput.sharePdf(context, s, items, duePayments) }.onFailure {
                                android.widget.Toast.makeText(context, str(R.string.couldnt_make_pdf), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text(str(R.string.fixed_pdf)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showShareDialog = false
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, buildReceiptText(context, s, items, duePayments))
                        }
                        context.startActivity(Intent.createChooser(intent, str(R.string.share_receipt)))
                    }) { Text(str(R.string.text_option)) }
                }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.receipt)) },
                actions = {
                    IconButton(onClick = { showPrintMethodDialog = true }) {
                        Icon(Icons.Default.Print, contentDescription = str(R.string.print_receipt))
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Column(Modifier.padding(16.dp)) {
                    val canProcessRefunds = cartViewModel?.can(com.openpos.app.data.Permission.PROCESS_REFUNDS) ?: true
                    val somethingLeft = items.any {
                        it.quantity - (returnedQty[it.id] ?: 0.0) > ReturnMath.QTY_EPSILON
                    }
                    if (canProcessRefunds && somethingLeft && sale?.isVoided != true) {
                        FilledTonalButton(onClick = onReturn, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Undo, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(str(R.string.return_refund_exchange))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { showShareDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(str(R.string.share))
                        }
                        Button(onClick = onDone, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(str(R.string.done))
                        }
                    }
                }
            }
        }
    ) { padding ->
        val s = sale
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val businessName = remember { SettingsPrefs.businessName(context) }
        val businessAddress = remember { SettingsPrefs.businessAddress(context) }
        val businessPhone = remember { SettingsPrefs.businessPhone(context) }
        val logoPath = remember { SettingsPrefs.businessLogoPath(context) }
        val footerMessage = remember { SettingsPrefs.footerMessage(context) }
        val showStaffName = remember { SettingsPrefs.showStaffNameOnBill(context) }
        val showAmountInWords = remember { SettingsPrefs.showAmountInWordsOnBill(context) }
        val showItemNotes = remember { SettingsPrefs.showItemNotesOnBill(context) }
        val showCustomerName = remember { SettingsPrefs.showCustomerNameOnBill(context) }
        val showBusinessAddress = remember { SettingsPrefs.showBusinessAddressOnBill(context) }
        val showBusinessPhone = remember { SettingsPrefs.showBusinessPhoneOnBill(context) }
        val fieldOrder = remember { SettingsPrefs.billFieldOrder(context) }
        val addressBeforePhone = fieldOrder.indexOf("ADDRESS") <= fieldOrder.indexOf("PHONE")
        val customerBeforeStaff = fieldOrder.indexOf("CUSTOMER") <= fieldOrder.indexOf("STAFF")
        val fontScale = when (SettingsPrefs.billFontSize(context)) {
            "SMALL" -> 0.85f
            "LARGE" -> 1.25f
            else -> 1f
        }

        val baseDensity = androidx.compose.ui.platform.LocalDensity.current
        val scaledDensity = androidx.compose.ui.unit.Density(baseDensity.density, baseDensity.fontScale * fontScale)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides scaledDensity) {
        LazyColumn(Modifier.padding(padding).padding(16.dp)) {
            item {
                if (s.isVoided) {
                    VoidedBanner(s)
                    Spacer(Modifier.height(12.dp))
                }
                if (!logoPath.isNullOrBlank()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LocalProductImage(logoPath, modifier = Modifier.size(72.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (businessName.isNotBlank()) {
                    Text(businessName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    @Composable fun addressLine() { if (showBusinessAddress && businessAddress.isNotBlank()) Text(businessAddress, style = MaterialTheme.typography.bodySmall) }
                    @Composable fun phoneLine() { if (showBusinessPhone && businessPhone.isNotBlank()) Text(businessPhone, style = MaterialTheme.typography.bodySmall) }
                    if (addressBeforePhone) { addressLine(); phoneLine() } else { phoneLine(); addressLine() }
                    Spacer(Modifier.height(8.dp))
                }
                Text(s.invoiceNo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(DateFmt.full(s.createdAt), style = MaterialTheme.typography.bodySmall)
                @Composable fun customerLine() { if (showCustomerName && !s.customerName.isNullOrBlank()) Text(str(R.string.customer_view, s.customerName)) }
                @Composable fun staffLine() { if (showStaffName && !s.staffName.isNullOrBlank()) Text(str(R.string.served_by_view, s.staffName), style = MaterialTheme.typography.bodySmall) }
                if (customerBeforeStaff) { customerLine(); staffLine() } else { staffLine(); customerLine() }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
            }
            items(items) { item ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.productName)
                        Text(
                            "${item.quantity.qtyText()} ${item.unit} × ${Money.format(item.unitPrice)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (showItemNotes && !item.note.isNullOrBlank()) {
                            Text(
                                item.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!item.sourcedFromShop.isNullOrBlank()) {
                            // Internal record only — never printed/shared on the
                            // customer-facing text, A4 or thermal receipts.
                            Text(
                                str(R.string.sourced_from_view, item.sourcedFromShop),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    Text(Money.format(item.quantity * item.unitPrice - item.lineDiscount))
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                ReceiptTotalRow(str(R.string.subtotal), s.subTotal)
                ReceiptTotalRow(str(R.string.discount), -s.discountAmount)
                ReceiptTotalRow(str(R.string.tax), s.taxAmount)
                ChargeCodec.decode(s.extraChargesJson).forEach { charge ->
                    ReceiptTotalRow(charge.label, charge.amount)
                }
                if (s.roundOffAdjustment != 0.0) {
                    ReceiptTotalRow(str(R.string.round_off), s.roundOffAdjustment)
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                ReceiptTotalRow(str(R.string.total), s.total, bold = true)
                if (showAmountInWords) {
                    Text(
                        str(R.string.in_words_view, NumberToWords.amountInWords(s.total)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                val methodLabel = paymentLabel(s.paymentMethod, s.bankName)
                val exchanged = s.exchangeCredit ?: 0.0
                if (exchanged > 0) ReceiptTotalRow(str(R.string.exchange_credit_view, s.exchangeForInvoice.orEmpty()), exchanged)
                val atSale = s.moneyAtSale(duePayments)
                val showAtSale = atSale > 0.009 || exchanged <= 0
                if (duePayments.isEmpty()) {
                    if (showAtSale) ReceiptTotalRow(str(R.string.paid_method, methodLabel), atSale)
                } else {
                    if (showAtSale) ReceiptTotalRow(str(R.string.paid_at_sale, methodLabel), atSale)
                    Spacer(Modifier.height(6.dp))
                    Text(str(R.string.due_payments_received), style = MaterialTheme.typography.labelLarge)
                    duePayments.forEach { p ->
                        DuePaymentRow(p, onClick = { moneyReceipt = MoneyReceipts.duePayment(s, p) to null })
                    }
                    ReceiptTotalRow(str(R.string.total_paid), s.amountPaid, bold = true)
                }
                if (s.changeDue > 0) ReceiptTotalRow(str(R.string.change), s.changeDue)
                if (s.refundedAmount > 0) ReceiptTotalRow(str(R.string.refunded), -s.refundedAmount)
                if (s.dueClearedByReturns() > 0) ReceiptTotalRow(str(R.string.due_cleared_return), -s.dueClearedByReturns())
                if (returns.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.returns_heading), style = MaterialTheme.typography.labelLarge)
                    returns.forEach { (refund, lines) -> ReturnRow(refund, lines) }
                }
                if (s.isVoided) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        str(R.string.void_word),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!s.isPaid) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        str(R.string.due_line_view, Money.format(s.dueAmount)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    val canReceive = cartViewModel?.can(com.openpos.app.data.Permission.MANAGE_CREDIT_DUE) ?: true
                    if (canReceive && s.dueAmount > 0) {
                        Spacer(Modifier.height(6.dp))
                        FilledTonalButton(onClick = { showReceivePayment = true }) {
                            Icon(Icons.Default.Payments, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(str(R.string.receive_due_payment))
                        }
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        s.settledLabel(onBill = false),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!s.note.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(str(R.string.note_view, s.note), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    footerMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                val canVoid = cartViewModel?.can(com.openpos.app.data.Permission.VOID_SALES) ?: true
                if (canVoid && !s.isVoided) {
                    Spacer(Modifier.height(24.dp))
                    OutlinedButton(
                        onClick = { showVoidDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(str(R.string.void_button)) }
                }
            }
        }
        }
    }
}

/** One past return on the bill: when, what came back and where the money went. */
@Composable
private fun ReturnRow(refund: Refund, lines: List<RefundItem>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(DateFmt.full(refund.createdAt), style = MaterialTheme.typography.bodyMedium)
            Text(Money.format(refund.amount), style = MaterialTheme.typography.bodyMedium)
        }
        val money = listOfNotNull(
            refund.dueCancelled?.takeIf { it > 0.009 }?.let { str(R.string.due_reduced_by, Money.format(it)) },
            refund.cashBack?.takeIf { it > 0.009 }?.let {
                str(R.string.given_back_line, Money.format(it), paymentLabel(refund.paymentMethod, refund.bankName))
            },
            refund.exchangeInvoiceNo?.let { str(R.string.exchanged_on, it, Money.format(refund.exchangeCredit ?: 0.0)) }
        )
        val details = listOfNotNull(
            lines.joinToString { "${it.quantity.qtyText()} × ${it.productName}" },
            money.joinToString(" · ").ifBlank { null },
            refund.note?.let { str(R.string.reason_is, it) },
            refund.staffName?.let { str(R.string.received_by_name, it) }
        )
        details.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One due payment on the bill: date, method and receipt number, and the amount. Tap for its money receipt. */
@Composable
private fun DuePaymentRow(payment: DuePayment, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(DateFmt.full(payment.createdAt), style = MaterialTheme.typography.bodyMedium)
            Text(
                listOfNotNull(
                    paymentLabel(payment.paymentMethod, payment.bankName),
                    payment.receiptNo,
                    payment.staffName?.let { str(R.string.received_by_name, it) }
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!payment.note.isNullOrBlank()) {
                Text(payment.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(Money.format(payment.amount))
        Icon(
            Icons.Default.Print,
            contentDescription = str(R.string.payment_receipt),
            modifier = Modifier.padding(start = 8.dp).size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReceiptTotalRow(label: String, amount: Double, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(Money.format(amount), fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun buildReceiptText(
    context: android.content.Context,
    sale: Sale,
    items: List<SaleItem>,
    duePayments: List<DuePayment>
): String {
    val sb = StringBuilder()
    val businessName = SettingsPrefs.businessName(context)
    val businessAddress = SettingsPrefs.businessAddress(context)
    val businessPhone = SettingsPrefs.businessPhone(context)
    val showStaffName = SettingsPrefs.showStaffNameOnBill(context)
    val showAmountInWords = SettingsPrefs.showAmountInWordsOnBill(context)
    val showItemNotes = SettingsPrefs.showItemNotesOnBill(context)
    val showCustomerName = SettingsPrefs.showCustomerNameOnBill(context)
    val showBusinessAddress = SettingsPrefs.showBusinessAddressOnBill(context)
    val showBusinessPhone = SettingsPrefs.showBusinessPhoneOnBill(context)
    val fieldOrder = SettingsPrefs.billFieldOrder(context)
    val addressBeforePhone = fieldOrder.indexOf("ADDRESS") <= fieldOrder.indexOf("PHONE")
    val customerBeforeStaff = fieldOrder.indexOf("CUSTOMER") <= fieldOrder.indexOf("STAFF")
    if (businessName.isNotBlank()) {
        sb.appendLine(businessName)
        val addressLine = { if (showBusinessAddress && businessAddress.isNotBlank()) sb.appendLine(businessAddress) }
        val phoneLine = { if (showBusinessPhone && businessPhone.isNotBlank()) sb.appendLine(businessPhone) }
        if (addressBeforePhone) { addressLine(); phoneLine() } else { phoneLine(); addressLine() }
        sb.appendLine()
    }
    if (sale.isVoided) sb.appendLine("*** ${docStr(R.string.doc_void)} ***")
    sb.appendLine(sale.invoiceNo)
    sb.appendLine(DateFmt.billFull(sale.createdAt))
    val customerLine = { if (showCustomerName && !sale.customerName.isNullOrBlank()) sb.appendLine(docStr(R.string.mr_customer_line, sale.customerName)) }
    val staffLine = { if (showStaffName && !sale.staffName.isNullOrBlank()) sb.appendLine(docStr(R.string.doc_served_by, sale.staffName)) }
    if (customerBeforeStaff) { customerLine(); staffLine() } else { staffLine(); customerLine() }
    sb.appendLine("------------------------------")
    items.forEach {
        sb.appendLine("${it.productName}  x${it.quantity.qtyText()}${it.unit}  ${Money.format(it.quantity * it.unitPrice - it.lineDiscount)}")
        if (showItemNotes && !it.note.isNullOrBlank()) sb.appendLine("  ${it.note}")
    }
    sb.appendLine("------------------------------")
    sb.appendLine("${docStr(R.string.subtotal)}: ${Money.format(sale.subTotal)}")
    sb.appendLine("${docStr(R.string.discount)}: ${Money.format(sale.discountAmount)}")
    sb.appendLine("${docStr(R.string.tax)}: ${Money.format(sale.taxAmount)}")
    ChargeCodec.decode(sale.extraChargesJson).forEach { charge ->
        sb.appendLine("${charge.label}: ${Money.format(charge.amount)}")
    }
    if (sale.roundOffAdjustment != 0.0) {
        sb.appendLine("${docStr(R.string.round_off)}: ${Money.format(sale.roundOffAdjustment)}")
    }
    sb.appendLine("${docStr(R.string.total)}: ${Money.format(sale.total)}")
    if (showAmountInWords) sb.appendLine(docStr(R.string.doc_in_words, NumberToWords.amountInWords(sale.total, onBill = true)))
    val methodLabel = paymentLabel(sale.paymentMethod, sale.bankName, onBill = true)
    val exchanged = sale.exchangeCredit ?: 0.0
    if (exchanged > 0) {
        sb.appendLine("${docStr(R.string.doc_exchange_credit, sale.exchangeForInvoice.orEmpty())}: ${Money.format(exchanged)}")
    }
    val atSale = sale.moneyAtSale(duePayments)
    val showAtSale = atSale > 0.009 || exchanged <= 0
    if (duePayments.isEmpty()) {
        if (showAtSale) sb.appendLine("${docStr(R.string.paid_method, methodLabel)}: ${Money.format(atSale)}")
    } else {
        if (showAtSale) sb.appendLine("${docStr(R.string.paid_at_sale, methodLabel)}: ${Money.format(atSale)}")
        sb.appendLine("${docStr(R.string.due_payments_received)}:")
        duePayments.forEach { p ->
            sb.appendLine(
                "  ${DateFmt.billFull(p.createdAt)} · ${paymentLabel(p.paymentMethod, p.bankName, onBill = true)}" +
                    (p.receiptNo?.let { " · $it" } ?: "") + ": ${Money.format(p.amount)}"
            )
        }
        sb.appendLine("${docStr(R.string.total_paid)}: ${Money.format(sale.amountPaid)}")
    }
    if (sale.refundedAmount > 0) sb.appendLine("${docStr(R.string.refunded)}: -${Money.format(sale.refundedAmount)}")
    if (sale.dueClearedByReturns() > 0) {
        sb.appendLine("${docStr(R.string.due_cleared_return)}: -${Money.format(sale.dueClearedByReturns())}")
    }
    if (sale.isVoided) {
        sb.appendLine(docStr(R.string.doc_void))
    } else if (!sale.isPaid) {
        sb.appendLine(docStr(R.string.due_line_view, Money.format(sale.dueAmount)))
    } else {
        sb.appendLine(sale.settledLabel(onBill = true))
    }
    if (!sale.note.isNullOrBlank()) sb.appendLine(docStr(R.string.mr_note_line, sale.note))
    sb.appendLine(SettingsPrefs.footerMessage(context))
    return sb.toString()
}

private fun escapeHtml(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

/** Builds a simple, printer-agnostic A4/full-page HTML invoice (see [com.openpos.app.util.A4Printer]). */
private fun buildReceiptHtml(
    context: android.content.Context,
    businessName: String,
    sale: Sale,
    items: List<SaleItem>,
    duePayments: List<DuePayment>
): String {
    val businessAddress = SettingsPrefs.businessAddress(context)
    val businessPhone = SettingsPrefs.businessPhone(context)
    val extraCharges = ChargeCodec.decode(sale.extraChargesJson)
    val methodLabel = paymentLabel(sale.paymentMethod, sale.bankName, onBill = true)
    val footerMessage = SettingsPrefs.footerMessage(context)
    val showStaffName = SettingsPrefs.showStaffNameOnBill(context)
    val showAmountInWords = SettingsPrefs.showAmountInWordsOnBill(context)
    val showItemNotes = SettingsPrefs.showItemNotesOnBill(context)
    val showCustomerName = SettingsPrefs.showCustomerNameOnBill(context)
    val showBusinessAddress = SettingsPrefs.showBusinessAddressOnBill(context)
    val showBusinessPhone = SettingsPrefs.showBusinessPhoneOnBill(context)
    val fieldOrder = SettingsPrefs.billFieldOrder(context)
    val addressBeforePhone = fieldOrder.indexOf("ADDRESS") <= fieldOrder.indexOf("PHONE")
    val customerBeforeStaff = fieldOrder.indexOf("CUSTOMER") <= fieldOrder.indexOf("STAFF")
    val fontSizePx = when (SettingsPrefs.billFontSize(context)) {
        "SMALL" -> 12
        "LARGE" -> 17
        else -> 14
    }
    val addressDiv = if (showBusinessAddress && businessAddress.isNotBlank()) "<div class=\"muted\">${escapeHtml(businessAddress)}</div>" else ""
    val phoneDiv = if (showBusinessPhone && businessPhone.isNotBlank()) "<div class=\"muted\">${escapeHtml(businessPhone)}</div>" else ""
    val addressPhoneHtml = if (addressBeforePhone) addressDiv + phoneDiv else phoneDiv + addressDiv
    val logoDataUri = SettingsPrefs.businessLogoPath(context)?.let { path ->
        try {
            val bytes = File(path).takeIf { it.exists() }?.readBytes()
            if (bytes != null) "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP) else null
        } catch (e: Exception) {
            null
        }
    }

    val itemRows = items.joinToString("") { item ->
        val lineTotal = item.quantity * item.unitPrice - item.lineDiscount
        val note = if (showItemNotes && !item.note.isNullOrBlank()) "<div class=\"note\">${escapeHtml(item.note)}</div>" else ""
        """
        <tr>
          <td>${escapeHtml(item.productName)}$note</td>
          <td class="num">${item.quantity.qtyText()} ${escapeHtml(item.unit)}</td>
          <td class="num">${Money.format(item.unitPrice)}</td>
          <td class="num">${Money.format(lineTotal)}</td>
        </tr>
        """.trimIndent()
    }

    val extraRows = extraCharges.joinToString("") { charge ->
        "<tr><td colspan=\"3\" class=\"label\">${escapeHtml(charge.label)}</td><td class=\"num\">${Money.format(charge.amount)}</td></tr>"
    }

    val exchanged = sale.exchangeCredit ?: 0.0
    val exchangeRow = if (exchanged > 0) {
        "<tr><td class=\"label\">${escapeHtml(docStr(R.string.doc_exchange_credit, sale.exchangeForInvoice.orEmpty()))}</td><td class=\"num\">${Money.format(exchanged)}</td></tr>"
    } else ""
    val atSale = sale.moneyAtSale(duePayments)
    val showAtSale = atSale > 0.009 || exchanged <= 0

    val paidRows = exchangeRow + if (duePayments.isEmpty()) {
        if (showAtSale) "<tr><td class=\"label\">${docStr(R.string.doc_paid)}</td><td class=\"num\">${Money.format(atSale)}</td></tr>" else ""
    } else {
        (if (showAtSale) "<tr><td class=\"label\">${escapeHtml(docStr(R.string.paid_at_sale, methodLabel))}</td><td class=\"num\">${Money.format(atSale)}</td></tr>" else "") +
            duePayments.joinToString("") { p ->
                val label = docStr(
                    R.string.doc_received_on,
                    DateFmt.billDay(p.createdAt),
                    paymentLabel(p.paymentMethod, p.bankName, onBill = true)
                ) +
                    (p.receiptNo?.let { " $it" } ?: "")
                "<tr><td class=\"label\">${escapeHtml(label)}</td><td class=\"num\">${Money.format(p.amount)}</td></tr>"
            } +
            "<tr><td class=\"label\"><strong>${docStr(R.string.total_paid)}</strong></td><td class=\"num\"><strong>${Money.format(sale.amountPaid)}</strong></td></tr>"
    }

    val statusBanner = if (sale.isVoided) {
        "<div class=\"status due\">${docStr(R.string.doc_void)}</div>"
    } else if (sale.isPaid) {
        "<div class=\"status paid\">${sale.settledLabel(onBill = true)}</div>"
    } else {
        "<div class=\"status due\">${docStr(R.string.due_line_view, Money.format(sale.dueAmount))}</div>"
    }

    val billNote = if (!sale.note.isNullOrBlank()) {
        "<div class=\"bill-note\"><strong>${docStr(R.string.doc_note_label)}</strong> ${escapeHtml(sale.note)}</div>"
    } else ""

    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8">
        <style>
          body { font-family: sans-serif; color: #111; padding: 24px; font-size: ${fontSizePx}px; }
          .header { text-align: center; margin-bottom: 24px; }
          .header h1 { margin: 0 0 4px 0; font-size: 22px; }
          .header .muted { color: #555; font-size: 13px; }
          .meta { display: flex; justify-content: space-between; margin-bottom: 16px; font-size: 14px; }
          table { width: 100%; border-collapse: collapse; margin-bottom: 16px; }
          th, td { padding: 8px 6px; border-bottom: 1px solid #ddd; font-size: 14px; text-align: left; }
          th { border-bottom: 2px solid #111; }
          td.num, th.num { text-align: right; }
          td.label { text-align: right; color: #444; }
          .note { font-size: 12px; color: #666; }
          .totals { width: 320px; margin-left: auto; }
          .totals td { border: none; padding: 4px 6px; }
          .totals .grand td { font-weight: bold; font-size: 16px; border-top: 2px solid #111; }
          .words { font-size: 12px; color: #555; text-align: right; margin-bottom: 8px; }
          .status { text-align: right; font-weight: bold; margin-top: 8px; }
          .status.paid { color: #2e7d32; }
          .status.due { color: #c62828; }
          .bill-note { margin-top: 16px; font-size: 13px; white-space: pre-wrap; }
          .footer { text-align: center; margin-top: 32px; color: #555; font-size: 13px; }
          .logo { display: block; max-width: 120px; max-height: 120px; margin: 0 auto 8px auto; }
          .void { border: 3px solid #c62828; color: #c62828; text-align: center; padding: 8px; margin-bottom: 16px; font-size: 22px; font-weight: bold; }
        </style>
        </head>
        <body>
          ${if (sale.isVoided) "<div class=\"void\">${docStr(R.string.doc_void)}</div>" else ""}
          <div class="header">
            ${if (logoDataUri != null) "<img class=\"logo\" src=\"$logoDataUri\" />" else ""}
            ${if (businessName.isNotBlank()) "<h1>${escapeHtml(businessName)}</h1>" else ""}
            $addressPhoneHtml
          </div>
          <div class="meta">
            <div>
              <div><strong>${docStr(R.string.doc_invoice_label)}</strong> ${escapeHtml(sale.invoiceNo)}</div>
              <div><strong>${docStr(R.string.doc_date_label)}</strong> ${DateFmt.billFull(sale.createdAt)}</div>
              ${if (customerBeforeStaff && showCustomerName && !sale.customerName.isNullOrBlank()) "<div><strong>${docStr(R.string.doc_customer_label)}</strong> ${escapeHtml(sale.customerName)}</div>" else ""}
              ${if (!customerBeforeStaff && showStaffName && !sale.staffName.isNullOrBlank()) "<div><strong>${docStr(R.string.doc_served_by_label)}</strong> ${escapeHtml(sale.staffName)}</div>" else ""}
            </div>
            <div>
              ${if (customerBeforeStaff && showStaffName && !sale.staffName.isNullOrBlank()) "<div><strong>${docStr(R.string.doc_served_by_label)}</strong> ${escapeHtml(sale.staffName)}</div>" else ""}
              ${if (!customerBeforeStaff && showCustomerName && !sale.customerName.isNullOrBlank()) "<div><strong>${docStr(R.string.doc_customer_label)}</strong> ${escapeHtml(sale.customerName)}</div>" else ""}
              <div><strong>${docStr(R.string.doc_payment_label)}</strong> ${escapeHtml(methodLabel)}</div>
            </div>
          </div>
          <table>
            <thead><tr><th>${docStr(R.string.doc_item)}</th><th class="num">${docStr(R.string.doc_qty)}</th><th class="num">${docStr(R.string.doc_price)}</th><th class="num">${docStr(R.string.doc_amount)}</th></tr></thead>
            <tbody>$itemRows</tbody>
          </table>
          <table class="totals">
            <tr><td class="label">${docStr(R.string.subtotal)}</td><td class="num">${Money.format(sale.subTotal)}</td></tr>
            ${if (sale.discountAmount > 0) "<tr><td class=\"label\">${docStr(R.string.discount)}</td><td class=\"num\">-${Money.format(sale.discountAmount)}</td></tr>" else ""}
            <tr><td class="label">${docStr(R.string.tax)}</td><td class="num">${Money.format(sale.taxAmount)}</td></tr>
            $extraRows
            ${if (sale.roundOffAdjustment != 0.0) "<tr><td class=\"label\">${docStr(R.string.round_off)}</td><td class=\"num\">${Money.format(sale.roundOffAdjustment)}</td></tr>" else ""}
            <tr class="grand"><td class="label">${docStr(R.string.doc_total_caps)}</td><td class="num">${Money.format(sale.total)}</td></tr>
            $paidRows
            ${if (sale.changeDue > 0) "<tr><td class=\"label\">${docStr(R.string.change)}</td><td class=\"num\">${Money.format(sale.changeDue)}</td></tr>" else ""}
            ${if (sale.refundedAmount > 0) "<tr><td class=\"label\">${docStr(R.string.refunded)}</td><td class=\"num\">-${Money.format(sale.refundedAmount)}</td></tr>" else ""}
            ${if (sale.dueClearedByReturns() > 0) "<tr><td class=\"label\">${docStr(R.string.due_cleared_return)}</td><td class=\"num\">-${Money.format(sale.dueClearedByReturns())}</td></tr>" else ""}
          </table>
          ${if (showAmountInWords) "<div class=\"words\">${escapeHtml(docStr(R.string.doc_in_words, NumberToWords.amountInWords(sale.total, onBill = true)))}</div>" else ""}
          $statusBanner
          $billNote
          <div class="footer">${escapeHtml(footerMessage)}</div>
        </body>
        </html>
    """.trimIndent()
}

/**
 * Lists already-paired Bluetooth devices to print to — no scanning or
 * pairing UI of our own, since the user pairs a printer once in Android's
 * own Bluetooth settings (requires BLUETOOTH_CONNECT on Android 12+).
 */
@Composable
internal fun PrinterPickerDialog(
    onDismiss: () -> Unit,
    onPrinterChosen: (String) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < 31 ||
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.BLUETOOTH_CONNECT
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
    }

    val printers = remember(hasPermission) {
        if (hasPermission) BtPrinter.pairedDevices(context) else emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.choose_printer)) },
        text = {
            Column {
                if (!hasPermission) {
                    Text(str(R.string.bt_permission_needed))
                } else if (printers.isEmpty()) {
                    Text(str(R.string.no_paired_printers))
                } else {
                    printers.forEach { printer ->
                        ListItem(
                            headlineContent = { Text(printer.name) },
                            supportingContent = { Text(printer.address) },
                            modifier = Modifier.fillMaxWidth().clickableRow { onPrinterChosen(printer.address) }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
