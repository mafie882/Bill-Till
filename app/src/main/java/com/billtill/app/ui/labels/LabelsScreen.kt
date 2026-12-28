package com.billtill.app.ui.labels

import com.billtill.app.util.latinDigits
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.LabelCode
import com.billtill.app.data.LabelRules
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Product
import com.billtill.app.i18n.str
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.sales.PrinterPickerDialog
import com.billtill.app.util.LabelPrint
import com.billtill.app.util.Money
import com.billtill.app.util.ProductLabel
import com.billtill.app.util.ThermalPrint
import com.billtill.app.util.toAmountOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pick products and how many labels of each, then print them as barcodes or QR codes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelsScreen(onBack: () -> Unit) {
    val vm = appViewModel { app -> LabelsViewModel(app.repository) }
    val allProducts by vm.products.collectAsState()
    val context = LocalContext.current

    val active = allProducts.filter { it.isActive }
    val query = vm.searchQuery.latinDigits()
    val visible = active.filter { p ->
        query.isBlank() ||
            p.name.latinDigits().contains(query, ignoreCase = true) ||
            p.sku?.latinDigits()?.contains(query, ignoreCase = true) == true ||
            p.barcode?.latinDigits()?.contains(query, ignoreCase = true) == true
    }
    // Picked products count even while the search hides them.
    val picked = active.filter { (vm.copies[it.id] ?: 0) > 0 }
    val total = picked.sumOf { vm.copies[it.id] ?: 0 }
    val missing = picked.filter { it.barcode.isNullOrBlank() }
    val unprintable = picked.any { p ->
        !p.barcode.isNullOrBlank() && !LabelRules.canPrint(p.barcode, vm.type)
    }
    val tooMany = total > LabelRules.MAX_LABELS
    val canPrint = total > 0 && !tooMany && !unprintable
    // "Select all" takes what the list shows, leaving out codes this kind can't print.
    val selectable = visible.filter { p ->
        p.barcode.isNullOrBlank() || LabelRules.canPrint(p.barcode, vm.type)
    }.map { it.id }

    var confirmFor by rememberSaveable { mutableStateOf<LabelTarget?>(null) }
    var showPrinterPicker by rememberSaveable { mutableStateOf(false) }

    fun labels(): List<ProductLabel> = picked.mapNotNull { p ->
        val code = p.barcode?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        ProductLabel(
            code = code,
            name = if (vm.showName) p.name else "",
            price = when {
                !vm.showPrice -> ""
                p.unit == "pcs" -> Money.format(p.sellPrice)
                else -> "${Money.format(p.sellPrice)} / ${p.unit}"
            },
            copies = vm.copies[p.id] ?: 0
        )
    }

    fun print(target: LabelTarget) {
        if (missing.isEmpty()) vm.ready = target else confirmFor = target
    }

    // Waits until new barcodes have reached the list before printing them.
    LaunchedEffect(vm.ready, missing.isEmpty()) {
        val target = vm.ready ?: return@LaunchedEffect
        if (!missing.isEmpty()) return@LaunchedEffect
        vm.ready = null
        when (target) {
            LabelTarget.THERMAL -> showPrinterPicker = true
            LabelTarget.PAGES -> LabelPrint.printPages(context, "labels", labels(), vm.type)
        }
    }

    confirmFor?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmFor = null },
            title = { Text(str(R.string.label_assign_title)) },
            text = { Text(str(R.string.label_assign_message, missing.size.toString())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmFor = null
                    vm.assignThenPrint(missing.map { it.id }, target)
                }) { Text(str(R.string.label_assign_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmFor = null }) { Text(str(R.string.cancel)) }
            }
        )
    }

    if (showPrinterPicker) {
        PrinterPickerDialog(
            onDismiss = { showPrinterPicker = false },
            onPrinterChosen = { address ->
                showPrinterPicker = false
                // Taken now: the printing outlives this screen.
                val job = labels()
                val type = vm.type
                val paper = SettingsPrefs.paperWidthMm(context)
                ThermalPrint.send(context, address, R.string.couldnt_draw_labels) {
                    withContext(Dispatchers.Default) { LabelPrint.thermalBytes(job, type, paper) }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.print_labels)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (tooMany) str(R.string.label_too_many, LabelRules.MAX_LABELS.toString())
                            else str(R.string.label_total, total.toString()),
                            color = if (tooMany) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                if (!vm.selectAll(selectable)) {
                                    Toast.makeText(
                                        context,
                                        str(R.string.label_too_many, LabelRules.MAX_LABELS.toString()),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            enabled = selectable.any { (vm.copies[it] ?: 0) == 0 }
                        ) {
                            Text(str(R.string.label_select_all))
                        }
                        TextButton(onClick = { vm.copies.clear() }, enabled = total > 0) {
                            Text(str(R.string.label_clear))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            LabelTarget.THERMAL to R.string.thermal,
                            LabelTarget.PAGES to R.string.fixed_a4
                        ).forEach { (target, label) ->
                            Button(onClick = { print(target) }, enabled = canPrint, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(str(label))
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        // The options scroll with the list, so a phone held sideways still has room for it.
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = vm.type == LabelCode.BARCODE,
                        onClick = { vm.type = LabelCode.BARCODE },
                        label = { Text(str(R.string.label_barcode)) }
                    )
                    FilterChip(
                        selected = vm.type == LabelCode.QR,
                        onClick = { vm.type = LabelCode.QR },
                        label = { Text(str(R.string.label_qr)) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = vm.showName, onCheckedChange = { vm.showName = it })
                    Text(str(R.string.label_show_name))
                    Spacer(Modifier.width(12.dp))
                    Checkbox(checked = vm.showPrice, onCheckedChange = { vm.showPrice = it })
                    Text(str(R.string.label_show_price))
                }
                OutlinedTextField(
                    value = vm.searchQuery,
                    onValueChange = { vm.searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(str(R.string.search_product)) },
                    singleLine = true
                )
            }
            items(visible, key = { it.id }) { product ->
                LabelRow(
                    product = product,
                    type = vm.type,
                    count = vm.copies[product.id] ?: 0,
                    onCount = { vm.setCopies(product.id, it) }
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun LabelRow(product: Product, type: LabelCode, count: Int, onCount: (Int) -> Unit) {
    val code = product.barcode?.takeIf { it.isNotBlank() }
    val bad = code != null && !LabelRules.canPrint(code, type)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(product.name, maxLines = 2)
            Text(
                when {
                    code == null -> str(R.string.label_no_code)
                    bad && type == LabelCode.BARCODE -> str(R.string.label_bad_barcode)
                    bad -> str(R.string.label_bad_qr)
                    else -> code
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = { onCount(count - 1) }, enabled = count > 0) {
            Icon(Icons.Default.Remove, contentDescription = str(R.string.label_fewer))
        }
        OutlinedTextField(
            value = if (count == 0) "" else count.toString(),
            onValueChange = { text -> onCount(text.toAmountOrNull()?.toInt() ?: 0) },
            modifier = Modifier.width(72.dp),
            placeholder = { Text("0") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center),
            singleLine = true
        )
        IconButton(onClick = { onCount(count + 1) }) {
            Icon(Icons.Default.Add, contentDescription = str(R.string.label_more))
        }
    }
}
