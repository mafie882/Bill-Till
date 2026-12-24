package com.billtill.app.ui.sales

import com.billtill.app.R
import com.billtill.app.data.PickupState
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.billtill.app.ui.common.HistorySearchBar
import com.billtill.app.ui.common.HistorySearchState
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.SearchUtil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesHistoryScreen(onOpenReceipt: (Long) -> Unit) {
    val vm = appViewModel { app -> SalesViewModel(app.repository) }
    val sales by vm.sales.collectAsState()
    val customers by vm.customers.collectAsState()
    val search = rememberSaveable(saver = HistorySearchState.Saver) { HistorySearchState() }

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val query = search.query
    val from = search.from
    val to = search.to
    var onlyWaiting by rememberSaveable { mutableStateOf(false) }
    val waiting = remember(sales) { sales.count { it.pickupState == PickupState.WAITING } }
    val shown = remember(sales, customersById, query, from, to, onlyWaiting) {
        sales.filter { sale ->
            val customer = sale.customerId?.let { customersById[it] }
            (!onlyWaiting || sale.pickupState == PickupState.WAITING) &&
                search.dateMatches(sale.createdAt) &&
                SearchUtil.matches(
                    query = query,
                    textFields = listOf(
                        sale.invoiceNo, sale.customerName, customer?.name,
                        // "void" finds voided bills, in either language.
                        if (sale.isVoided) "void " + str(R.string.void_word) else null
                    ),
                    phone = customer?.phone,
                    millis = sale.createdAt
                )
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(str(R.string.sales_history)) }) }) { padding ->
        Column(Modifier.padding(padding)) {
            if (sales.isNotEmpty()) {
                HistorySearchBar(
                    state = search,
                    placeholder = str(R.string.sales_search_hint)
                )
            }
            if (waiting > 0 || onlyWaiting) {
                FilterChip(
                    selected = onlyWaiting,
                    onClick = { onlyWaiting = !onlyWaiting },
                    label = { Text(str(R.string.waiting_pickup_count, waiting)) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            when {
                sales.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_sales_yet))
                }
                shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_bills_match))
                }
                else -> {
                    if (!search.isEmpty || onlyWaiting) {
                        Text(
                            str(R.string.bills_shown, shown.size, sales.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    LazyColumn {
                        items(shown, key = { it.id }) { sale ->
                            val customer = sale.customerId?.let { customersById[it] }
                            ListItem(
                                headlineContent = { Text(sale.invoiceNo, fontWeight = FontWeight.Medium) },
                                supportingContent = {
                                    Column {
                                        Text(DateFmt.full(sale.createdAt))
                                        val who = listOfNotNull(
                                            sale.customerName?.takeIf { it.isNotBlank() },
                                            customer?.phone?.takeIf { it.isNotBlank() }
                                        )
                                        if (who.isNotEmpty()) Text(who.joinToString(" · "))
                                        val extras = listOfNotNull(
                                            sale.staffName?.let { str(R.string.sold_by, it) },
                                            if (!sale.isPaid && !sale.isVoided) str(R.string.due_amount_label, Money.format(sale.dueAmount)) else null
                                        )
                                        if (extras.isNotEmpty()) Text(extras.joinToString(" · "))
                                        pickupLine(sale)?.let {
                                            Text(
                                                it,
                                                color = if (sale.pickupState == PickupState.WAITING) MaterialTheme.colorScheme.error
                                                else MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (sale.isVoided) {
                                            Text(
                                                listOfNotNull(
                                                    str(R.string.void_word),
                                                    sale.voidReason?.takeIf { it.isNotBlank() }
                                                ).joinToString(" · "),
                                                color = MaterialTheme.colorScheme.error,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                },
                                trailingContent = {
                                    Text(
                                        Money.format(sale.total),
                                        fontWeight = FontWeight.Bold,
                                        textDecoration = if (sale.isVoided) TextDecoration.LineThrough else null
                                    )
                                },
                                modifier = Modifier.clickable { onOpenReceipt(sale.id) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
