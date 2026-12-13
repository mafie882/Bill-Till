package com.openpos.app.ui.quotations

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.HeldOrderCodec
import com.openpos.app.data.entity.Quotation
import com.openpos.app.ui.cart.CartViewModel
import com.openpos.app.ui.common.HistorySearchBar
import com.openpos.app.ui.common.HistorySearchState
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.SearchUtil
import com.openpos.app.util.trimZeros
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
    val app = com.openpos.app.ui.common.openPosApp()
    val repository = app.repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val quotations by repository.observeQuotations().collectAsState(initial = emptyList())
    val customers by repository.observeCustomers().collectAsState(initial = emptyList())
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quotations") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (quotations.isNotEmpty()) {
                HistorySearchBar(
                    state = search,
                    placeholder = "Quote no, customer, phone or date"
                )
            }
            when {
                quotations.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No saved quotations yet. Tap the quote icon on the Sell screen to start one.")
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No quotations match your search.")
                }
                else -> {
                    if (!search.isEmpty) {
                        Text(
                            "${shown.size} of ${quotations.size} quotations",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    LazyColumn {
                        items(shown, key = { it.id }) { q ->
                            val lines = remember(q.id) { HeldOrderCodec.decode(q.linesJson) }
                            val extra = remember(q.id) { ChargeCodec.decodeLines(q.extraChargesJson) }
                            val subTotal = lines.sumOf { it.quantity * it.unitPrice }
                            val tax = lines.sumOf { (it.quantity * it.unitPrice - it.lineDiscount) * (it.taxPercent / 100.0) }
                            val extraTotal = extra.sumOf { it.resolve(subTotal) }
                            val total = (subTotal - q.orderDiscount + tax + extraTotal).coerceAtLeast(0.0)
                            val phone = q.customerId?.let { customersById[it] }?.phone

                            ListItem(
                                headlineContent = { Text(q.quoteNo, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Column {
                                        Text(DateFmt.full(q.createdAt))
                                        if (!q.customerName.isNullOrBlank()) {
                                            Text(
                                                if (!phone.isNullOrBlank()) "For: ${q.customerName} · $phone"
                                                else "For: ${q.customerName}"
                                            )
                                        }
                                        Text("${lines.size} item(s)")
                                    }
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(Money.format(total), fontWeight = FontWeight.Bold)
                                        IconButton(onClick = {
                                            val text = buildQuotationText(q, lines, extra, subTotal, tax, extraTotal, total)
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, text)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Share quotation"))
                                        }) { Icon(Icons.Default.Share, contentDescription = "Share") }
                                        IconButton(onClick = {
                                            cartViewModel.loadQuotationIntoCart(q, onDone = onConvertToSale)
                                        }) { Icon(Icons.Default.ShoppingCart, contentDescription = "Load into cart") }
                                        IconButton(onClick = {
                                            scope.launch { repository.deleteQuotation(q) }
                                        }) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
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

private fun buildQuotationText(
    q: Quotation,
    lines: List<com.openpos.app.data.HeldLineDto>,
    extra: List<com.openpos.app.data.ChargeLine>,
    subTotal: Double,
    tax: Double,
    extraTotal: Double,
    total: Double
): String {
    val sb = StringBuilder()
    sb.appendLine("Quotation ${q.quoteNo}")
    sb.appendLine(DateFmt.full(q.createdAt))
    if (!q.customerName.isNullOrBlank()) sb.appendLine("For: ${q.customerName}")
    sb.appendLine("------------------------------")
    lines.forEach {
        sb.appendLine("${it.name}  x${it.quantity.trimZeros()}${it.unit}  ${Money.format(it.quantity * it.unitPrice - it.lineDiscount)}")
        if (!it.note.isNullOrBlank()) sb.appendLine("  ${it.note}")
    }
    sb.appendLine("------------------------------")
    sb.appendLine("Subtotal: ${Money.format(subTotal)}")
    if (q.orderDiscount > 0) sb.appendLine("Discount: -${Money.format(q.orderDiscount)}")
    sb.appendLine("Tax: ${Money.format(tax)}")
    extra.forEach { sb.appendLine("${it.label}: ${Money.format(it.resolve(subTotal))}") }
    sb.appendLine("Estimated total: ${Money.format(total)}")
    if (!q.note.isNullOrBlank()) sb.appendLine("Note: ${q.note}")
    sb.appendLine()
    sb.appendLine("This is a price estimate, not an invoice. Prices may change.")
    return sb.toString()
}
