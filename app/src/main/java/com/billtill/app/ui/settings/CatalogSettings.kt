package com.billtill.app.ui.settings

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.data.outlets.CatalogOptions
import com.billtill.app.data.outlets.CatalogSync
import com.billtill.app.data.outlets.Catalogs
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.StaffMerge
import com.billtill.app.ui.common.billTillApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings > Shops, on the main shop: makes the catalog file for the outlets
 * (products and prices, stock, customers, staff) and hands it to the share
 * sheet. Nothing is sent by the app itself.
 */
@Composable
fun CatalogSendSection() {
    val context = LocalContext.current
    val app = billTillApp()
    val scope = rememberCoroutineScope()

    var products by rememberSaveable { mutableStateOf(true) }
    var stock by rememberSaveable { mutableStateOf(true) }
    var customers by rememberSaveable { mutableStateOf(false) }
    var staff by rememberSaveable { mutableStateOf(false) }
    var charges by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }

    Spacer(Modifier.height(20.dp))
    Text(str(R.string.cat_send_title), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
    Text(str(R.string.cat_send_explain), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(4.dp))

    TickRow(products, true, str(R.string.cat_opt_products), null) { products = it; status = null }
    TickRow(products && stock, products, str(R.string.cat_opt_stock), str(R.string.cat_opt_stock_hint)) { stock = it; status = null }
    TickRow(customers, true, str(R.string.cat_opt_customers), null) { customers = it; status = null }
    TickRow(staff, true, str(R.string.cat_opt_staff), str(R.string.cat_opt_staff_warn)) { staff = it; status = null }
    TickRow(charges, true, str(R.string.cat_opt_charges), str(R.string.cat_opt_charges_hint)) { charges = it; status = null }

    val options = CatalogOptions(
        products = products, stock = products && stock, customers = customers, staff = staff, charges = charges
    )
    Spacer(Modifier.height(8.dp))
    Button(
        enabled = !busy && options.anything,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            busy = true
            status = null
            scope.launch {
                try {
                    val built = CatalogSync.build(context, app.repository, options)
                    val day = OutletDays.dayString(built.exportedAt ?: System.currentTimeMillis())
                    val file = withContext(Dispatchers.IO) { Catalogs.writeToCache(context, built, day) }
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "Bill Till catalog ${built.shopCode} $day")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, str(R.string.cat_send_title)))
                    failed = false
                    status = str(
                        R.string.cat_file_made,
                        built.products.orEmpty().size,
                        built.customers.orEmpty().size,
                        built.staff.orEmpty().size
                    )
                } catch (e: Exception) {
                    failed = true
                    status = str(R.string.cat_file_failed, e.message ?: e.javaClass.simpleName)
                } catch (e: OutOfMemoryError) {
                    failed = true
                    status = str(R.string.cat_file_failed, e.javaClass.simpleName)
                } finally {
                    busy = false
                }
            }
        }
    ) { Text(str(R.string.cat_make_and_send)) }
    if (busy) {
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    status?.let {
        Spacer(Modifier.height(4.dp))
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Settings > Shops, on an outlet: opens a catalog file from the main shop,
 * shows exactly what it would change, and only changes anything after the
 * owner confirms. The change is all-or-nothing.
 */
@Composable
fun CatalogReceiveSection() {
    val context = LocalContext.current
    val app = billTillApp()

    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    // The chosen file's address survives a turn of the phone; the preview is too
    // big to save and is worked out from it again.
    var previewUri by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<CatalogSync.Report?>(null) }
    val closePreview = {
        preview = null
        previewUri = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) AdminIdle.touch()
        if (uri != null) {
            status = null
            CatalogApply.clear()
            preview = null
            previewUri = uri.toString()
        }
    }

    LaunchedEffect(previewUri) {
        val address = previewUri
        if (address == null || preview != null) return@LaunchedEffect
        val uri = Uri.parse(address)
        busy = true
        val label = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: str(R.string.a_file)
        try {
            val read = withContext(Dispatchers.IO) {
                val input = context.contentResolver.openInputStream(uri)
                if (input == null) {
                    CatalogSync.ReadResult(null, str(R.string.couldnt_open, label))
                } else {
                    input.use { CatalogSync.read(context, label, it) }
                }
            }
            val file = read.file
            if (file == null) {
                failed = true
                status = read.error
                previewUri = null
            } else {
                preview = CatalogSync.preview(context, app.repository, file)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            status = str(R.string.cat_file_failed, e.message ?: e.javaClass.simpleName)
            previewUri = null
        } finally {
            busy = false
        }
    }

    preview?.let { report ->
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { closePreview() },
            title = { Text(str(R.string.cat_preview_title, report.file.shopName.orEmpty().ifBlank { report.file.shopCode.orEmpty() })) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reportLines(report).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text(str(R.string.cat_backup_first), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = report.changesAnything,
                    onClick = {
                        closePreview()
                        CatalogApply.start(app, report.file)
                    }
                ) { Text(str(R.string.cat_apply)) }
            },
            dismissButton = { TextButton(onClick = { closePreview() }) { Text(str(R.string.cancel)) } }
        )
    }

    Spacer(Modifier.height(20.dp))
    Text(str(R.string.cat_receive_title), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
    Text(str(R.string.cat_receive_explain), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(8.dp))
    Button(
        enabled = !busy && !CatalogApply.busy,
        modifier = Modifier.fillMaxWidth(),
        onClick = { picker.launch(arrayOf("*/*")) }
    ) { Text(str(R.string.cat_choose_file)) }
    if (busy || CatalogApply.busy) {
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    val done = CatalogApply.done
    val applyError = CatalogApply.error
    val outcome = when {
        done != null -> str(R.string.cat_applied) + "\n" + reportLines(done).joinToString("\n")
        applyError != null -> str(R.string.cat_apply_failed, applyError)
        else -> status
    }
    outcome?.let {
        Spacer(Modifier.height(4.dp))
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = if (applyError != null || (done == null && failed)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun TickRow(checked: Boolean, enabled: Boolean, label: String, hint: String?, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.Top
    ) {
        Checkbox(checked = checked, onCheckedChange = { onChange(it) }, enabled = enabled)
        Column(Modifier.padding(top = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** What a catalog changes, one line per part, in the app's language. */
private fun reportLines(r: CatalogSync.Report): List<String> {
    val out = mutableListOf<String>()
    if (r.hasProducts) {
        out += str(R.string.cat_line_products, r.productsNew, r.productsUpdated, r.productsSame)
        if (r.categoriesNew > 0) out += str(R.string.cat_line_categories, r.categoriesNew)
        if (r.productsByName > 0) out += str(R.string.cat_line_matched_name, r.productsByName)
        if (r.barcodeKept > 0) out += str(R.string.cat_line_barcode_kept, r.barcodeKept)
        if (r.archivedSkipped > 0) out += str(R.string.cat_line_archived, r.archivedSkipped)
        out += if (r.stockShared) str(R.string.cat_line_stock, r.stockChanged) else str(R.string.cat_line_stock_none)
    }
    if (r.hasCustomers) out += str(R.string.cat_line_customers, r.customersNew, r.customersFilled)
    if (r.hasStaff) {
        out += str(R.string.cat_line_staff, r.staffNew, r.staffUpdated, r.staffSame)
        r.staffSkipped.groupBy { it.why }.forEach { (why, list) ->
            val template = when (why) {
                StaffMerge.Skip.BAD_PIN -> R.string.cat_skip_pin_short
                StaffMerge.Skip.PIN_TAKEN -> R.string.cat_skip_pin_taken
                StaffMerge.Skip.LAST_ADMIN -> R.string.cat_skip_last_admin
            }
            out += str(template, list.joinToString(", ") { it.name })
        }
    }
    if (r.hasCharges) out += str(R.string.cat_line_charges, r.ratesNew, r.ratesChanged, r.banksNew)
    if (!r.changesAnything) out += str(R.string.cat_line_nothing)
    return out
}
