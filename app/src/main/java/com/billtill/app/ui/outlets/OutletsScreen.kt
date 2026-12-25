package com.billtill.app.ui.outlets

import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.ShopFigures
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.qtyText
import androidx.compose.ui.platform.LocalContext

/** One row of a list dialog: text on the left, a value on the right, optionally in the warning colour. */
private class DialogLine(val left: String, val right: String, val warn: Boolean = false)

/**
 * The main shop's view of every shop: this shop and each outlet side by side,
 * and all of them added together, for a day, a week or a month. The outlets'
 * numbers come from the end-of-day files imported here; nothing is ever sent
 * or fetched by the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutletsScreen(onBack: () -> Unit, canAdjustStock: Boolean) {
    val context = LocalContext.current
    val vm = appViewModel { app -> OutletsViewModel(app.repository, app) }
    // Which list is open, as two plain strings, so it is still open after a turn
    // of the phone. Its lines are worked out from the view model each time.
    var dialogCode by rememberSaveable { mutableStateOf<String?>(null) }
    var dialogShowsStock by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(uris, canAdjustStock)
    }

    vm.outlets.firstOrNull { it.code == dialogCode }?.let { outlet ->
        val asOf = asOfText(outlet)
        val title = if (dialogShowsStock) str(R.string.stock_at, outlet.code, asOf)
        else str(R.string.customers_who_owe, outlet.code, asOf)
        val dialogLines = if (dialogShowsStock) stockLines(outlet) else dueLines(outlet)
        AlertDialog(
            onDismissRequest = { dialogCode = null },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (dialogLines.isEmpty()) Text(str(R.string.nothing_to_show))
                    dialogLines.forEach { line ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                line.left,
                                modifier = Modifier.weight(1f),
                                color = if (line.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                line.right,
                                fontWeight = FontWeight.Medium,
                                color = if (line.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialogCode = null }) { Text(str(R.string.close)) } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.outlets)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !vm.importing,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(str(R.string.import_day_files)) }
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.import_day_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                if (vm.importing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (vm.importLines.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            vm.importLines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutletPeriod.entries.forEach { option ->
                        FilterChip(
                            selected = vm.period == option,
                            onClick = { vm.selectPeriod(option) },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
            if (vm.loading && vm.allShops == null) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            vm.loadError?.let { error ->
                item { Text(error, color = MaterialTheme.colorScheme.error) }
            }
            if (vm.outlets.isEmpty() && !vm.loading && vm.loadError == null) {
                item {
                    Text(
                        str(R.string.no_outlet_files),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            vm.allShops?.let { all ->
                if (vm.outlets.isNotEmpty()) {
                    item { ShopCard(str(R.string.all_shops), str(R.string.this_and_outlets, vm.outlets.size), all) {} }
                }
            }
            vm.thisShop?.let { own ->
                item { ShopCard(ShopIdentity.displayName(context) + str(R.string.main_shop_suffix), null, own) {} }
            }
            items(vm.outlets.size) { index ->
                val outlet = vm.outlets[index]
                ShopCard("${outlet.name} (${outlet.code})", null, outlet.figures) {
                    Text(
                        str(R.string.files_received, outlet.daysReceived, outlet.periodDays),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (outlet.missingDays.isNotEmpty()) {
                        Text(
                            str(R.string.not_received_yet) + outlet.missingDays.joinToString(", ") { day ->
                                OutletDays.startOf(day)?.let { DateFmt.day(it) } ?: day
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            dialogShowsStock = false
                            dialogCode = outlet.code
                        }) { Text(str(R.string.who_owes)) }
                        OutlinedButton(onClick = {
                            dialogShowsStock = true
                            dialogCode = outlet.code
                        }) { Text(str(R.string.stock)) }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private fun asOfText(outlet: OutletView): String =
    outlet.latestExportedAt?.let { str(R.string.as_of) + DateFmt.full(it) } ?: str(R.string.no_file_yet)

private fun dueLines(outlet: OutletView): List<DialogLine> = outlet.dues.map {
    DialogLine(
        listOf(it.customerName?.takeIf { n -> n.isNotBlank() } ?: str(R.string.no_name_person), it.invoiceNo.orEmpty())
            .filter { part -> part.isNotBlank() }.joinToString(" · "),
        Money.format(it.dueAmount ?: 0.0)
    )
}

private fun stockLines(outlet: OutletView): List<DialogLine> = outlet.stock
    .sortedBy { it.name.orEmpty().lowercase() }
    .map {
        val qty = it.qty ?: 0.0
        DialogLine(
            it.name.orEmpty().ifBlank { str(R.string.no_name_item) },
            qty.qtyText() + " " + it.unit.orEmpty(),
            warn = qty <= (it.lowAt ?: 0.0)
        )
    }

@Composable
private fun ShopCard(
    title: String,
    subtitle: String?,
    figures: ShopFigures,
    extra: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(4.dp))
            FigureRow(str(R.string.bills), figures.saleCount.toString())
            FigureRow(str(R.string.sales), Money.format(figures.totalSales))
            if (figures.returns > 0.0049) {
                FigureRow(str(R.string.returns_deducted), Money.format(-figures.returns))
                FigureRow(str(R.string.net_sales), Money.format(figures.netSales))
            }
            FigureRow(str(R.string.cost_of_goods), Money.format(figures.cost))
            FigureRow(str(R.string.gross_profit), Money.format(figures.grossProfit))
            FigureRow(str(R.string.expenses), Money.format(figures.expenses))
            FigureRow(str(R.string.net_profit), Money.format(figures.netProfit), bold = true)
            if (figures.vat != 0.0 || figures.charges != 0.0) {
                Text(str(R.string.collected_separately), style = MaterialTheme.typography.bodySmall)
                if (figures.vat != 0.0) FigureRow(str(R.string.tax), Money.format(figures.vat))
                if (figures.charges != 0.0) FigureRow(str(R.string.extra_charges), Money.format(figures.charges))
            }
            Spacer(Modifier.height(4.dp))
            FigureRow(str(R.string.discounts_given), Money.format(figures.discounts))
            FigureRow(str(R.string.refunds_given), Money.format(figures.refunds))
            val notDeducted = figures.refunds - figures.returns
            if (notDeducted > 0.0049) {
                Text(
                    str(R.string.refunds_not_deducted, Money.format(notDeducted)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FigureRow(str(R.string.due_payments_received), Money.format(figures.dueCollected))
            FigureRow(
                str(R.string.customers_owe_now),
                Money.format(figures.owedNow) + if (figures.owedCount > 0) str(R.string.bills_in_brackets, figures.owedCount) else ""
            )
            val payments = figures.paymentList()
            if (payments.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(str(R.string.money_at_till), style = MaterialTheme.typography.labelLarge)
                payments.forEach { (method, amount) -> FigureRow(StoredText.paymentKey(method), Money.format(amount)) }
            }
            val top = figures.topProducts()
            if (top.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(str(R.string.top_products), style = MaterialTheme.typography.labelLarge)
                top.forEach { (name, amount) -> FigureRow(name, Money.format(amount)) }
            }
            Spacer(Modifier.height(4.dp))
            extra()
        }
    }
}

@Composable
private fun FigureRow(label: String, value: String, bold: Boolean = false) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Spacer(Modifier.width(12.dp))
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}
