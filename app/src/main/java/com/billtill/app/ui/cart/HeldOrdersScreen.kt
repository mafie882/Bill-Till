package com.billtill.app.ui.cart

import com.billtill.app.data.ChargedLine
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.billtill.app.data.money
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.util.DateFmt
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.HeldLineDto
import com.billtill.app.data.HeldOrderCodec
import com.billtill.app.data.SavedOffers
import com.billtill.app.ui.common.rememberSavedOfferPricing
import com.billtill.app.data.entity.HeldOrder
import com.billtill.app.ui.common.HistorySearchBar
import com.billtill.app.ui.common.HistorySearchState
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.util.Money
import com.billtill.app.util.SearchUtil

/**
 * Orders parked mid-sale (e.g. to serve another customer) via the "Hold"
 * button on the Cart screen. Tapping one loads it back into the active
 * cart; nothing here touches the network or needs an account.
 *
 * The search box finds an order by its label, the customer's name or phone
 * number, an item in it, its note, or the day it was held (same rules as
 * the sales-history search: every typed word must match). Phone numbers
 * only work for orders held for a saved customer since v7 — an older order,
 * or a free-typed name, has no phone to search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeldOrdersScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onResumed: () -> Unit
) {
    val vm = appViewModel { app -> HeldOrdersViewModel(app.repository) }
    val repository = billTillApp().repository
    val allHeldOrders by vm.heldOrders.collectAsState()
    // The one in the cart now is still saved, but not offered a second time.
    val inCart = cartViewModel.resumedOrder
    val heldOrders = remember(allHeldOrders, inCart) {
        allHeldOrders.filterNot { it.id == inCart?.id && it.createdAt == inCart?.createdAt }
    }
    val pricing = rememberSavedOfferPricing()
    val customers by remember { repository.observeCustomers() }.collectAsState(initial = emptyList())
    val search = rememberSaveable(saver = HistorySearchState.Saver) { HistorySearchState() }
    var pendingResume by remember { mutableStateOf<HeldOrder?>(null) }
    var pendingDelete by remember { mutableStateOf<HeldOrder?>(null) }
    val cartHasItems = cartViewModel.lines.value.isNotEmpty()

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val summaries = remember(heldOrders, pricing) { heldOrders.associate { it.id to HeldSummary.of(it, pricing) } }
    val query = search.query
    val from = search.from
    val to = search.to
    val shown = remember(heldOrders, summaries, customersById, query, from, to) {
        heldOrders.filter { order ->
            val customer = order.customerId?.let { customersById[it] }
            val itemNames = summaries[order.id]?.itemNames.orEmpty()
            search.dateMatches(order.createdAt) &&
                SearchUtil.matches(
                    query = query,
                    textFields = listOf(order.label, order.customerName, customer?.name, order.note) + itemNames,
                    phone = customer?.phone,
                    millis = order.createdAt
                )
        }
    }

    val context = LocalContext.current
    fun resume(order: HeldOrder) {
        cartViewModel.exchange?.let {
            Toast.makeText(context, str(R.string.exchange_cancelled, it.invoiceNo), Toast.LENGTH_LONG).show()
        }
        cartViewModel.resumeHeldOrder(order, onDone = onResumed)
    }

    pendingResume?.let { order ->
        AlertDialog(
            onDismissRequest = { pendingResume = null },
            title = { Text(str(R.string.replace_cart_title)) },
            text = { Text(str(R.string.replace_cart_text, order.label)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingResume = null
                    resume(order)
                }) { Text(str(R.string.replace)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingResume = null }) { Text(str(R.string.cancel)) }
            }
        )
    }

    pendingDelete?.let { order ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_item_q, order.label),
            message = str(R.string.delete_held_explain),
            onDismiss = { pendingDelete = null },
            onConfirm = { vm.delete(order) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.held_orders)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (heldOrders.isNotEmpty()) {
                HistorySearchBar(
                    state = search,
                    placeholder = str(R.string.held_search_hint)
                )
            }
            when {
                heldOrders.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_held_orders))
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_held_match))
                }
                else -> {
                    if (!search.isEmpty) {
                        Text(
                            str(R.string.held_shown, shown.size, heldOrders.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    LazyColumn {
                        items(shown, key = { it.id }) { order ->
                            val summary = summaries[order.id] ?: HeldSummary.of(order, pricing)
                            val phone = order.customerId?.let { customersById[it] }?.phone
                            ListItem(
                                headlineContent = { Text(order.label, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Column {
                                        Text(str(R.string.held_line, summary.lineCount, DateFmt.short(order.createdAt)))
                                        val who = listOfNotNull(
                                            order.customerName?.takeIf { it.isNotBlank() },
                                            phone?.takeIf { it.isNotBlank() }
                                        )
                                        if (who.isNotEmpty()) Text(who.joinToString(" · "))
                                        if (summary.itemNames.isNotEmpty()) {
                                            Text(
                                                summary.itemNames.joinToString(", "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(Money.format(summary.total), fontWeight = FontWeight.Bold)
                                        IconButton(onClick = { pendingDelete = order }) {
                                            Icon(Icons.Default.Delete, contentDescription = str(R.string.discard))
                                        }
                                    }
                                },
                                modifier = Modifier.clickable {
                                    if (cartHasItems) {
                                        pendingResume = order
                                    } else {
                                        resume(order)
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

/** What a held order's list row shows, worked out once per order. */
private class HeldSummary(val lineCount: Int, val itemNames: List<String>, val total: Double) {
    companion object {
        /** The total the cart will show once resumed: items, tax and extra charges, less the discount. */
        fun of(order: HeldOrder, pricing: (List<HeldLineDto>, Double) -> SavedOffers.Priced): HeldSummary {
            val priced = pricing(HeldOrderCodec.decode(order.linesJson), order.orderDiscount)
            val lines = priced.lines
            val subTotal = lines.sumOf { money(it.quantity * it.unitPrice) }
            val tax = lines.sumOf { money((money(it.quantity * it.unitPrice) - it.lineDiscount) * (it.taxPercent / 100.0)) }
            val extra = ChargeCodec.decodeLines(order.extraChargesJson).sumOf { it.resolve(subTotal, lines.map { line -> ChargedLine(line.name, line.quantity, money(line.quantity * line.unitPrice)) }) }
            val total = (subTotal - lines.sumOf { it.lineDiscount } - priced.orderDiscount - priced.billOffer + tax + extra).coerceAtLeast(0.0)
            return HeldSummary(lines.size, lines.map { it.name }, total)
        }
    }
}
