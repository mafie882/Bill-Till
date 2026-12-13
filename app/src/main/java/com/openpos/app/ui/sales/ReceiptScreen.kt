package com.openpos.app.ui.sales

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import com.openpos.app.data.repository.PosRepository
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
import com.openpos.app.util.trimZeros
import kotlinx.coroutines.launch
import java.io.File
import android.util.Base64

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptScreen(saleId: Long, cartViewModel: com.openpos.app.ui.cart.CartViewModel? = null, onDone: () -> Unit) {
    val vm = appViewModel { app -> SalesViewModel(app.repository) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sale by remember { mutableStateOf<Sale?>(null) }
    var items by remember { mutableStateOf<List<SaleItem>>(emptyList()) }
    var duePayments by remember { mutableStateOf<List<DuePayment>>(emptyList()) }
    var showReceivePayment by remember { mutableStateOf(false) }
    var moneyReceipt by remember { mutableStateOf<Pair<MoneyReceipt, String?>?>(null) }
    var alreadyRefunded by remember { mutableStateOf<Map<Long, Double>>(emptyMap()) }
    var showRefundDialog by remember { mutableStateOf(false) }
    var showPrintMethodDialog by remember { mutableStateOf(false) }
    var showPrinterPicker by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(saleId, refreshTrigger) {
        sale = vm.getSale(saleId)
        items = vm.getItems(saleId)
        duePayments = vm.getDuePayments(saleId)
        alreadyRefunded = items.associate { it.id to vm.refundedQtyFor(it.id) }
    }

    if (showRefundDialog) {
        sale?.let { s ->
            RefundDialog(
                items = items,
                alreadyRefunded = alreadyRefunded,
                onDismiss = { showRefundDialog = false },
                onConfirm = { lines, note ->
                    vm.refund(s, lines, note) {
                        showRefundDialog = false
                        refreshTrigger++
                    }
                }
            )
        }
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
                    moneyReceipt = MoneyReceipts.duePayment(s, payment) to "Payment saved"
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
                title = { Text("How do you want to print?") },
                text = {
                    Column {
                        Text(
                            "Thermal printer prints your bill design on a 58mm or 80mm roll " +
                                "over Bluetooth. Full page prints the standard A4 invoice on a " +
                                "regular printer, or \"Save as PDF\".",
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
                    }) { Text("Full page (A4)") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showPrintMethodDialog = false
                        showPrinterPicker = true
                    }) { Text("Thermal printer") }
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
                            bytes == null -> "Couldn't draw the bill"
                            BtPrinter.print(context, address, bytes).isSuccess -> "Sent to printer"
                            else -> "Couldn't reach printer"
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
                title = { Text("Share receipt") },
                text = { Text("PDF sends your bill design. Text is a plain message.") },
                confirmButton = {
                    TextButton(onClick = {
                        showShareDialog = false
                        scope.launch {
                            runCatching { BillOutput.sharePdf(context, s, items, duePayments) }.onFailure {
                                android.widget.Toast.makeText(context, "Couldn't make the PDF", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text("PDF") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showShareDialog = false
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, buildReceiptText(context, s, items, duePayments))
                        }
                        context.startActivity(Intent.createChooser(intent, "Share receipt"))
                    }) { Text("Text") }
                }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Receipt") },
                actions = {
                    IconButton(onClick = { showPrintMethodDialog = true }) {
                        Icon(Icons.Default.Print, contentDescription = "Print receipt")
                    }
                    val canProcessRefunds = cartViewModel?.can(com.openpos.app.data.Permission.PROCESS_REFUNDS) ?: true
                    val canRefund = canProcessRefunds && (sale?.let { it.refundedAmount < it.total } ?: false)
                    if (canRefund) {
                        IconButton(onClick = { showRefundDialog = true }) {
                            Icon(Icons.Default.Undo, contentDescription = "Refund")
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { showShareDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Share")
                    }
                    Button(onClick = onDone, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Done")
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
                @Composable fun customerLine() { if (showCustomerName && !s.customerName.isNullOrBlank()) Text("Customer: ${s.customerName}") }
                @Composable fun staffLine() { if (showStaffName && !s.staffName.isNullOrBlank()) Text("Served by: ${s.staffName}", style = MaterialTheme.typography.bodySmall) }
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
                            "${item.quantity.trimZeros()} ${item.unit} × ${Money.format(item.unitPrice)}",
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
                                "Sourced from: ${item.sourcedFromShop}",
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
                ReceiptTotalRow("Subtotal", s.subTotal)
                ReceiptTotalRow("Discount", -s.discountAmount)
                ReceiptTotalRow("Tax", s.taxAmount)
                ChargeCodec.decode(s.extraChargesJson).forEach { charge ->
                    ReceiptTotalRow(charge.label, charge.amount)
                }
                if (s.roundOffAdjustment != 0.0) {
                    ReceiptTotalRow("Round off", s.roundOffAdjustment)
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                ReceiptTotalRow("Total", s.total, bold = true)
                if (showAmountInWords) {
                    Text(
                        "In words: ${NumberToWords.amountInWords(s.total)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                val methodLabel = if (!s.bankName.isNullOrBlank()) "${s.paymentMethod} (${s.bankName})" else s.paymentMethod
                if (duePayments.isEmpty()) {
                    ReceiptTotalRow("Paid ($methodLabel)", s.amountPaid)
                } else {
                    ReceiptTotalRow("Paid at sale ($methodLabel)", paidAtSale(s, duePayments))
                    Spacer(Modifier.height(6.dp))
                    Text("Due payments received", style = MaterialTheme.typography.labelLarge)
                    duePayments.forEach { p ->
                        DuePaymentRow(p, onClick = { moneyReceipt = MoneyReceipts.duePayment(s, p) to null })
                    }
                    ReceiptTotalRow("Total paid", s.amountPaid, bold = true)
                }
                if (s.changeDue > 0) ReceiptTotalRow("Change", s.changeDue)
                if (s.refundedAmount > 0) ReceiptTotalRow("Refunded", -s.refundedAmount)
                if (!s.isPaid) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "DUE: ${Money.format(s.dueAmount)}",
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
                            Text("Receive due payment")
                        }
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "PAID IN FULL",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    footerMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        }
    }
}

/** What was paid when the sale was made: everything paid minus the due payments received later. */
private fun paidAtSale(sale: Sale, duePayments: List<DuePayment>): Double =
    (sale.amountPaid - duePayments.sumOf { it.amount }).coerceAtLeast(0.0)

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
                    payment.staffName?.let { "by $it" }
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
            contentDescription = "Payment receipt",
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
    sb.appendLine(sale.invoiceNo)
    sb.appendLine(DateFmt.full(sale.createdAt))
    val customerLine = { if (showCustomerName && !sale.customerName.isNullOrBlank()) sb.appendLine("Customer: ${sale.customerName}") }
    val staffLine = { if (showStaffName && !sale.staffName.isNullOrBlank()) sb.appendLine("Served by: ${sale.staffName}") }
    if (customerBeforeStaff) { customerLine(); staffLine() } else { staffLine(); customerLine() }
    sb.appendLine("------------------------------")
    items.forEach {
        sb.appendLine("${it.productName}  x${it.quantity.trimZeros()}${it.unit}  ${Money.format(it.quantity * it.unitPrice - it.lineDiscount)}")
        if (showItemNotes && !it.note.isNullOrBlank()) sb.appendLine("  ${it.note}")
    }
    sb.appendLine("------------------------------")
    sb.appendLine("Subtotal: ${Money.format(sale.subTotal)}")
    sb.appendLine("Discount: ${Money.format(sale.discountAmount)}")
    sb.appendLine("Tax: ${Money.format(sale.taxAmount)}")
    ChargeCodec.decode(sale.extraChargesJson).forEach { charge ->
        sb.appendLine("${charge.label}: ${Money.format(charge.amount)}")
    }
    if (sale.roundOffAdjustment != 0.0) {
        sb.appendLine("Round off: ${Money.format(sale.roundOffAdjustment)}")
    }
    sb.appendLine("Total: ${Money.format(sale.total)}")
    if (showAmountInWords) sb.appendLine("In words: ${NumberToWords.amountInWords(sale.total)}")
    val methodLabel = if (!sale.bankName.isNullOrBlank()) "${sale.paymentMethod} (${sale.bankName})" else sale.paymentMethod
    if (duePayments.isEmpty()) {
        sb.appendLine("Paid ($methodLabel): ${Money.format(sale.amountPaid)}")
    } else {
        sb.appendLine("Paid at sale ($methodLabel): ${Money.format(paidAtSale(sale, duePayments))}")
        sb.appendLine("Due payments received:")
        duePayments.forEach { p ->
            sb.appendLine(
                "  ${DateFmt.full(p.createdAt)} · ${paymentLabel(p.paymentMethod, p.bankName)}" +
                    (p.receiptNo?.let { " · $it" } ?: "") + ": ${Money.format(p.amount)}"
            )
        }
        sb.appendLine("Total paid: ${Money.format(sale.amountPaid)}")
    }
    if (!sale.isPaid) {
        sb.appendLine("DUE: ${Money.format(sale.dueAmount)}")
    } else {
        sb.appendLine("PAID IN FULL")
    }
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
    val methodLabel = if (!sale.bankName.isNullOrBlank()) "${sale.paymentMethod} (${sale.bankName})" else sale.paymentMethod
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
          <td class="num">${item.quantity.trimZeros()} ${escapeHtml(item.unit)}</td>
          <td class="num">${Money.format(item.unitPrice)}</td>
          <td class="num">${Money.format(lineTotal)}</td>
        </tr>
        """.trimIndent()
    }

    val extraRows = extraCharges.joinToString("") { charge ->
        "<tr><td colspan=\"3\" class=\"label\">${escapeHtml(charge.label)}</td><td class=\"num\">${Money.format(charge.amount)}</td></tr>"
    }

    val paidRows = if (duePayments.isEmpty()) {
        "<tr><td class=\"label\">Paid</td><td class=\"num\">${Money.format(sale.amountPaid)}</td></tr>"
    } else {
        "<tr><td class=\"label\">Paid at sale (${escapeHtml(methodLabel)})</td><td class=\"num\">${Money.format(paidAtSale(sale, duePayments))}</td></tr>" +
            duePayments.joinToString("") { p ->
                val label = "Received ${DateFmt.day(p.createdAt)} (${paymentLabel(p.paymentMethod, p.bankName)})" +
                    (p.receiptNo?.let { " $it" } ?: "")
                "<tr><td class=\"label\">${escapeHtml(label)}</td><td class=\"num\">${Money.format(p.amount)}</td></tr>"
            } +
            "<tr><td class=\"label\"><strong>Total paid</strong></td><td class=\"num\"><strong>${Money.format(sale.amountPaid)}</strong></td></tr>"
    }

    val statusBanner = if (sale.isPaid) {
        "<div class=\"status paid\">PAID IN FULL</div>"
    } else {
        "<div class=\"status due\">DUE: ${Money.format(sale.dueAmount)}</div>"
    }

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
          .footer { text-align: center; margin-top: 32px; color: #555; font-size: 13px; }
          .logo { display: block; max-width: 120px; max-height: 120px; margin: 0 auto 8px auto; }
        </style>
        </head>
        <body>
          <div class="header">
            ${if (logoDataUri != null) "<img class=\"logo\" src=\"$logoDataUri\" />" else ""}
            ${if (businessName.isNotBlank()) "<h1>${escapeHtml(businessName)}</h1>" else ""}
            $addressPhoneHtml
          </div>
          <div class="meta">
            <div>
              <div><strong>Invoice:</strong> ${escapeHtml(sale.invoiceNo)}</div>
              <div><strong>Date:</strong> ${DateFmt.full(sale.createdAt)}</div>
              ${if (customerBeforeStaff && showCustomerName && !sale.customerName.isNullOrBlank()) "<div><strong>Customer:</strong> ${escapeHtml(sale.customerName)}</div>" else ""}
              ${if (!customerBeforeStaff && showStaffName && !sale.staffName.isNullOrBlank()) "<div><strong>Served by:</strong> ${escapeHtml(sale.staffName)}</div>" else ""}
            </div>
            <div>
              ${if (customerBeforeStaff && showStaffName && !sale.staffName.isNullOrBlank()) "<div><strong>Served by:</strong> ${escapeHtml(sale.staffName)}</div>" else ""}
              ${if (!customerBeforeStaff && showCustomerName && !sale.customerName.isNullOrBlank()) "<div><strong>Customer:</strong> ${escapeHtml(sale.customerName)}</div>" else ""}
              <div><strong>Payment:</strong> ${escapeHtml(methodLabel)}</div>
            </div>
          </div>
          <table>
            <thead><tr><th>Item</th><th class="num">Qty</th><th class="num">Price</th><th class="num">Amount</th></tr></thead>
            <tbody>$itemRows</tbody>
          </table>
          <table class="totals">
            <tr><td class="label">Subtotal</td><td class="num">${Money.format(sale.subTotal)}</td></tr>
            ${if (sale.discountAmount > 0) "<tr><td class=\"label\">Discount</td><td class=\"num\">-${Money.format(sale.discountAmount)}</td></tr>" else ""}
            <tr><td class="label">Tax</td><td class="num">${Money.format(sale.taxAmount)}</td></tr>
            $extraRows
            ${if (sale.roundOffAdjustment != 0.0) "<tr><td class=\"label\">Round off</td><td class=\"num\">${Money.format(sale.roundOffAdjustment)}</td></tr>" else ""}
            <tr class="grand"><td class="label">TOTAL</td><td class="num">${Money.format(sale.total)}</td></tr>
            $paidRows
            ${if (sale.changeDue > 0) "<tr><td class=\"label\">Change</td><td class=\"num\">${Money.format(sale.changeDue)}</td></tr>" else ""}
            ${if (sale.refundedAmount > 0) "<tr><td class=\"label\">Refunded</td><td class=\"num\">-${Money.format(sale.refundedAmount)}</td></tr>" else ""}
          </table>
          ${if (showAmountInWords) "<div class=\"words\">In words: ${escapeHtml(NumberToWords.amountInWords(sale.total))}</div>" else ""}
          $statusBanner
          <div class="footer">${escapeHtml(footerMessage)}</div>
        </body>
        </html>
    """.trimIndent()
}

/**
 * Lets staff pick which line items (and how much of each) to refund from a
 * past sale. Refunding restocks tracked products and records the refund so
 * reports stay accurate — it never deletes or rewrites the original sale.
 */
@Composable
private fun RefundDialog(
    items: List<SaleItem>,
    alreadyRefunded: Map<Long, Double>,
    onDismiss: () -> Unit,
    onConfirm: (List<PosRepository.RefundLine>, String?) -> Unit
) {
    val refundQty = remember {
        mutableStateMapOf<Long, Double>().apply {
            items.forEach { put(it.id, 0.0) }
        }
    }
    var note by remember { mutableStateOf("") }

    val refundableItems = items.filter { (alreadyRefunded[it.id] ?: 0.0) < it.quantity }
    val totalToRefund = items.sumOf { (refundQty[it.id] ?: 0.0) * it.unitPrice }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Refund items") },
        text = {
            Column {
                if (refundableItems.isEmpty()) {
                    Text("Everything on this sale has already been refunded.")
                } else {
                    refundableItems.forEach { item ->
                        val remaining = item.quantity - (alreadyRefunded[item.id] ?: 0.0)
                        val qty = refundQty[item.id] ?: 0.0
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.productName)
                                Text(
                                    "Up to ${remaining.trimZeros()} refundable",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(onClick = {
                                refundQty[item.id] = (qty - 1).coerceAtLeast(0.0)
                            }) { Text("–", style = MaterialTheme.typography.titleLarge) }
                            Text(qty.trimZeros(), modifier = Modifier.padding(horizontal = 4.dp))
                            IconButton(onClick = {
                                refundQty[item.id] = (qty + 1).coerceAtMost(remaining)
                            }) { Text("+", style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Reason (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Refund total: ${Money.format(totalToRefund)}", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = totalToRefund > 0,
                onClick = {
                    val lines = items.mapNotNull { item ->
                        val qty = refundQty[item.id] ?: 0.0
                        if (qty > 0) PosRepository.RefundLine(saleItem = item, quantity = qty) else null
                    }
                    onConfirm(lines, note.ifBlank { null })
                }
            ) { Text("Refund") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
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
        title = { Text("Choose a printer") },
        text = {
            Column {
                if (!hasPermission) {
                    Text("Bluetooth permission is needed to see paired printers.")
                } else if (printers.isEmpty()) {
                    Text("No paired Bluetooth printers found. Pair your thermal printer in Android's Bluetooth settings first, then try again.")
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
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
