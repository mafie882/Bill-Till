package com.billtill.app.ui.quotations

import com.billtill.app.data.ChargedLine
import android.widget.Toast
import com.billtill.app.data.money
import com.billtill.app.i18n.docStr
import com.billtill.app.R
import com.billtill.app.receipt.BillOutput
import com.billtill.app.receipt.DocData
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.ReceiptRenderer
import com.billtill.app.receipt.TemplateStore
import com.billtill.app.i18n.str
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.HeldOrderCodec
import com.billtill.app.data.entity.Quotation
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.common.rememberSavedOfferPricing
import com.billtill.app.ui.common.HistorySearchBar
import com.billtill.app.ui.common.HistorySearchState
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.SearchUtil
import com.billtill.app.util.qtyText
import com.billtill.app.ui.common.ConfirmDeleteDialog
import kotlinx.coroutines.launch

/**
 * Saved price-check quotations — things people asked about without
 * buying. Each can be shared as text, or loaded back into the cart to
 * become a real sale once they decide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotationsListScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onConvertToSale: () -> Unit
) {
    val app = com.billtill.app.ui.common.billTillApp()
    val repository = app.repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val quotations by repository.observeQuotations().collectAsState(initial = emptyList())
    val customers by repository.observeCustomers().collectAsState(initial = emptyList())
    val pricing = rememberSavedOfferPricing()
    val search = rememberSaveable(saver = HistorySearchState.Saver) { HistorySearchState() }

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val query = search.query
    val from = search.from
    val to = search.to
    val shown = remember(quotations, customersById, query, from, to) {
        quotations.filter { q ->
            val customer = q.customerId?.let { customersById[it] }
            search.dateMatches(q.createdAt) &&
                SearchUtil.matches(
                    query = query,
                    textFields = listOf(q.quoteNo, q.customerName, customer?.name),
                    phone = customer?.phone,
                    millis = q.createdAt
                )
        }
    }

    var pendingLoad by remember { mutableStateOf<Quotation?>(null) }
    var pendingDelete by remember { mutableStateOf<Quotation?>(null) }

    fun load(q: Quotation) {
        cartViewModel.exchange?.let {
            Toast.makeText(context, str(R.string.exchange_cancelled, it.invoiceNo), Toast.LENGTH_LONG).show()
        }
        cartViewModel.loadQuotationIntoCart(q, onDone = onConvertToSale)
    }

    pendingLoad?.let { q ->
        AlertDialog(
            onDismissRequest = { pendingLoad = null },
            title = { Text(str(R.string.replace_cart_title)) },
            text = { Text(str(R.string.replace_cart_quote_text, q.quoteNo)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingLoad = null
                    load(q)
                }) { Text(str(R.string.replace)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingLoad = null }) { Text(str(R.string.cancel)) }
            }
        )
    }

    pendingDelete?.let { q ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_item_q, q.quoteNo),
            message = str(R.string.delete_quote_explain),
            onDismiss = { pendingDelete = null },
            onConfirm = { scope.launch { repository.deleteQuotation(q) } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.quotations)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (quotations.isNotEmpty()) {
                HistorySearchBar(
                    state = search,
                    placeholder = str(R.string.quote_search_hint)
                )
            }
            when {
                quotations.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_quotations))
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_quotations_match))
                }
                else -> {
                    if (!search.isEmpty) {
                        Text(
                            str(R.string.quotes_shown, shown.size, quotations.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    LazyColumn {
                        items(shown, key = { it.id }) { q ->
                            val saved = remember(q.id) { HeldOrderCodec.decode(q.linesJson) }
                            val priced = pricing(saved, q.orderDiscount)
                            val lines = priced.lines
                            // For the share and print buttons: the same figures as the row.
                            val current = q.copy(orderDiscount = priced.orderDiscount, billOffer = priced.billOffer)
                            val extra = remember(q.id) { ChargeCodec.decodeLines(q.extraChargesJson) }
                            val subTotal = lines.sumOf { money(it.quantity * it.unitPrice) }
                            val tax = lines.sumOf { money((money(it.quantity * it.unitPrice) - it.lineDiscount) * (it.taxPercent / 100.0)) }
                            val extraTotal = extra.sumOf { it.resolve(subTotal, lines.map { line -> ChargedLine(line.name, line.quantity, money(line.quantity * line.unitPrice)) }) }
                            val total = (subTotal - lines.sumOf { it.lineDiscount } - priced.orderDiscount - priced.billOffer + tax + extraTotal).coerceAtLeast(0.0)
                            val phone = q.customerId?.let { customersById[it] }?.phone

                            ListItem(
                                headlineContent = { Text(q.quoteNo, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Column {
                                        Text(DateFmt.full(q.createdAt))
                                        if (!q.customerName.isNullOrBlank()) {
                                            Text(
                                                if (!phone.isNullOrBlank()) str(R.string.for_customer_phone, q.customerName, phone)
                                                else str(R.string.for_customer, q.customerName)
                                            )
                                        }
                                        Text(str(R.string.item_count, lines.size))
                                    }
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(Money.format(total), fontWeight = FontWeight.Bold)
                                        IconButton(onClick = {
                                            val design = TemplateStore.load(context, DocKind.QUOTATION)
                                            val text = ReceiptRenderer(DocData.quotation(context, current, lines, extra)).plainText(design)
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, text)
                                            }
                                            context.startActivity(Intent.createChooser(intent, str(R.string.share_quotation)))
                                        }) { Icon(Icons.Default.Share, contentDescription = str(R.string.share)) }
                                        IconButton(onClick = {
                                            BillOutput.printDesign(
                                                context, q.quoteNo,
                                                ReceiptRenderer(DocData.quotation(context, current, lines, extra)),
                                                TemplateStore.load(context, DocKind.QUOTATION)
                                            )
                                        }) { Icon(Icons.Default.Print, contentDescription = str(R.string.fixed_a4)) }
                                        IconButton(onClick = {
                                            if (cartViewModel.lines.value.isNotEmpty()) {
                                                pendingLoad = q
                                            } else {
                                                load(q)
                                            }
                                        }) { Icon(Icons.Default.ShoppingCart, contentDescription = str(R.string.load_into_cart)) }
                                        IconButton(onClick = { pendingDelete = q }) { Icon(Icons.Default.Delete, contentDescription = str(R.string.delete)) }
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
