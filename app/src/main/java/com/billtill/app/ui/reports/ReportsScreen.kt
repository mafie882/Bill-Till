package com.billtill.app.ui.reports

import com.billtill.app.util.latinDigits
import com.billtill.app.i18n.StoredText
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.ActivityNotFoundException
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.billtill.app.data.BackupHistory
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.ReportExport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs

/** Where a finished report waits while the "save as" screen is open (in the app's private cache). */
private const val PENDING_EXPORT = "report-export-pending"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen() {
    val vm = appViewModel { app -> ReportsViewModel(app.repository) }
    val summary = vm.summary
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Runs when this tab is opened and whenever the app returns to the front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showExportDialog by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    // The finished file waits here while the phone's "save as" screen is open. It is a file,
    // not a variable, so it survives the phone being turned sideways (which restarts this
    // screen) or the app being closed by Android in the meantime. A password-protected
    // export is already the .zip, so the plain report is never left here.
    val pendingFile = remember { File(context.cacheDir, PENDING_EXPORT) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        try {
            if (uri != null) {
                val message = try {
                    if (!pendingFile.isFile) throw IOException(str(R.string.export_file_missing))
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException(str(R.string.export_cant_open_location))
                    out.use { target -> pendingFile.inputStream().use { it.copyTo(target) } }
                    val name = BackupHistory.displayName(context, uri)
                    if (name.isNullOrBlank()) str(R.string.report_saved) else str(R.string.report_saved_as, name)
                } catch (e: Exception) {
                    // The "save as" screen has already made an empty file; don't leave it behind.
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    str(R.string.report_save_failed, e.message ?: e.javaClass.simpleName)
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        } finally {
            pendingFile.delete()
        }
    }

    if (showExportDialog) {
        var format by remember { mutableStateOf("xlsx") }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!exporting) showExportDialog = false },
            title = { Text(str(R.string.export_sales_report)) },
            text = {
                Column {
                    Text(str(R.string.covers_period, vm.periodLabel))
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = format == "xlsx", onClick = { format = "xlsx" }, label = { Text(str(R.string.fixed_excel)) })
                        FilterChip(selected = format == "docx", onClick = { format = "docx" }, label = { Text(str(R.string.fixed_word)) })
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(str(R.string.password_optional)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (password.isBlank())
                            str(R.string.no_password_note)
                        else
                            str(R.string.password_zip_note),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (exporting) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !exporting,
                    onClick = {
                        exporting = true
                        scope.launch {
                            try {
                                val rows = vm.buildReportRows()
                                val title = str(R.string.sales_report_title, vm.periodLabel)
                                val sheetName = str(R.string.sales)
                                val isExcel = format == "xlsx"
                                val zipPassword = password
                                val usePassword = zipPassword.isNotBlank()
                                val baseName = "billtill-sales-${System.currentTimeMillis()}"
                                val innerName = if (isExcel) "$baseName.xlsx" else "$baseName.docx"
                                // Building and zipping can take a moment on a big report: keep it
                                // off the screen's own thread so the progress bar keeps moving.
                                withContext(Dispatchers.IO) {
                                    val rawBytes = if (isExcel) {
                                        ReportExport.buildXlsx(sheetName, rows)
                                    } else {
                                        ReportExport.buildDocx(title, rows)
                                    }
                                    if (usePassword) {
                                        ReportExport.writePasswordProtectedZip(pendingFile, innerName, rawBytes, zipPassword)
                                    } else {
                                        pendingFile.writeBytes(rawBytes)
                                    }
                                }
                                showExportDialog = false
                                try {
                                    exportLauncher.launch(if (usePassword) "$baseName.zip" else innerName)
                                } catch (e: ActivityNotFoundException) {
                                    pendingFile.delete()
                                    Toast.makeText(context, str(R.string.export_no_file_picker), Toast.LENGTH_LONG).show()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                pendingFile.delete()
                                Toast.makeText(
                                    context,
                                    str(R.string.report_build_failed, e.message ?: e.javaClass.simpleName),
                                    Toast.LENGTH_LONG
                                ).show()
                            } finally {
                                exporting = false
                            }
                        }
                    }
                ) { Text(str(R.string.export)) }
            },
            dismissButton = {
                TextButton(enabled = !exporting, onClick = { showExportDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.nav_reports)) },
                actions = {
                    TextButton(onClick = { showExportDialog = true }) { Text(str(R.string.export)) }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportRange.entries.forEach { range ->
                    FilterChip(
                        selected = vm.customDays == null && vm.range == range,
                        onClick = { vm.selectRange(range) },
                        label = { Text(range.label) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            var customDaysText by remember { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = customDaysText,
                    onValueChange = { customDaysText = it.latinDigits().filter { c -> c.isDigit() }.take(3) },
                    label = { Text(str(R.string.custom_days)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    customDaysText.toIntOrNull()?.let { vm.selectCustomDays(it) }
                }) { Text(str(R.string.apply)) }
            }

            Spacer(Modifier.height(20.dp))
            Text(str(R.string.sales_vs_expenses), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            BarChart(summary.points, modifier = Modifier.fillMaxWidth().height(180.dp))

            Spacer(Modifier.height(24.dp))
            SummaryCard(summary)

            if (summary.paymentBreakdown.isNotEmpty() || summary.outstandingDue > 0 ||
                summary.totalAdvanceReceived > 0 || summary.dueCollectedCount > 0 ||
                summary.totalAdvanceGivenBack > 0 || summary.totalAdvanceUsed > 0 ||
                summary.refundBreakdown.isNotEmpty() || summary.extraCharges.isNotEmpty() ||
                abs(summary.totalRoundOff) >= 0.005 ||
                summary.moneyInCount > 0
            ) {
                Spacer(Modifier.height(24.dp))
                Text(str(R.string.transaction_details), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        summary.paymentBreakdown.forEach { (label, amount) ->
                            StatRow(StoredText.paymentKey(label), amount)
                        }
                        if (summary.totalAdvanceReceived > 0) {
                            StatRow(str(R.string.advance_payments_received), summary.totalAdvanceReceived)
                        }
                        if (summary.totalAdvanceGivenBack > 0) {
                            StatRow(str(R.string.advance_given_back), -summary.totalAdvanceGivenBack)
                        }
                        // Not money today: it shows why the sales are more than what was taken.
                        if (summary.totalAdvanceUsed > 0) {
                            StatRow(str(R.string.advance_used_on_sales), summary.totalAdvanceUsed)
                        }
                        // Which bills they were is under Money → Due.
                        if (summary.dueCollectedCount > 0) {
                            StatRow(str(R.string.due_payments_count, summary.dueCollectedCount), summary.totalDueCollected)
                        }
                        if (summary.moneyInCount > 0) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            StatRow(
                                str(R.string.money_in_count, summary.moneyInCount),
                                summary.moneyInBreakdown.sumOf { it.second },
                                bold = true
                            )
                            summary.moneyInBreakdown.forEach { (label, amount) ->
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodySmall)
                                    Text(Money.format(amount), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(
                                str(R.string.not_in_sales),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (summary.refundBreakdown.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            Text(str(R.string.money_back_returns), fontWeight = FontWeight.Bold)
                            summary.refundBreakdown.forEach { (label, amount) ->
                                StatRow(label, -amount)
                            }
                        }
                        if (summary.extraCharges.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            StatRow(str(R.string.extra_charges), summary.extraCharges.sumOf { it.second }, bold = true)
                            summary.extraCharges.forEach { (label, amount) ->
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodySmall)
                                    Text(Money.format(amount), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text(
                                str(R.string.included_in_sales),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (abs(summary.totalRoundOff) >= 0.005) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            StatRow(str(R.string.round_off), summary.totalRoundOff, bold = true)
                            Text(
                                str(R.string.round_off_in_sales),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (summary.outstandingDue > 0) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(str(R.string.due_credit), fontWeight = FontWeight.Bold)
                                Text(Money.format(summary.outstandingDue), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            if (summary.topProducts.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text(str(R.string.top_products), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                summary.topProducts.forEach { (name, revenue) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        // The name takes what the amount leaves, never all of the row.
                        Text(name, Modifier.weight(1f).padding(end = 8.dp))
                        Text(Money.format(revenue), fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SummaryCard(summary: ReportSummary) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            // A bill's total already has its discount taken off, so the discount is
            // shown on the way down to the sales figure rather than after it.
            if (summary.totalDiscounts > 0.0049) {
                StatRow(str(R.string.sales_before_discounts), summary.totalSales + summary.totalDiscounts)
                StatRow(str(R.string.discounts), -summary.totalDiscounts)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }
            StatRow(str(R.string.sales), summary.totalSales, bold = summary.totalDiscounts > 0.0049)
            val hasReturns = summary.totalReturns > 0.0049
            if (hasReturns) {
                StatRow(str(R.string.returns_deducted), -summary.totalReturns)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                StatRow(str(R.string.net_sales), summary.totalSales - summary.totalReturns, bold = true)
            }
            StatRow(str(R.string.cost_of_goods_sold), -summary.totalCostOfGoods)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            StatRow(str(R.string.gross), summary.grossProfit, bold = true)
            StatRow(str(R.string.expenses), -summary.totalExpenses)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            StatRow(str(R.string.net_total), summary.netProfit, bold = true, highlight = true)
            if (summary.totalVat != 0.0 || summary.totalCharges != 0.0) {
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text(str(R.string.collected_separately), style = MaterialTheme.typography.bodySmall)
                if (summary.totalVat != 0.0) StatRow(str(R.string.tax), summary.totalVat)
                if (summary.totalCharges != 0.0) StatRow(str(R.string.extra_charges), summary.totalCharges)
            }
            Spacer(Modifier.height(8.dp))
            Text(str(R.string.sales_in_period, summary.saleCount), style = MaterialTheme.typography.bodySmall)
            if (hasReturns) {
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.returns_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, amount: Double, bold: Boolean = false, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(
            Money.format(amount),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = when {
                highlight && amount < 0 -> MaterialTheme.colorScheme.error
                highlight -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun BarChart(points: List<DayPoint>, modifier: Modifier = Modifier) {
    if (points.isEmpty()) {
        Box(modifier) { Text(str(R.string.no_data_period)) }
        return
    }
    val maxValue = (points.maxOfOrNull { maxOf(it.sales, it.expenses) } ?: 0.0).coerceAtLeast(1.0)
    val salesColor = MaterialTheme.colorScheme.primary
    val expenseColor = MaterialTheme.colorScheme.error
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val textMeasurer = rememberTextMeasurer()

    // Measuring text is the slow part, so the labels are laid out once per size, not per frame.
    Spacer(modifier.drawWithCache {
        val byMonth = points.size > MAX_DAYS_LABELLED_BY_DATE
        val measured = HashMap<Int, TextLayoutResult>()
        fun label(index: Int) = measured.getOrPut(index) {
            val day = points[index].dayStart
            textMeasurer.measure(
                text = if (byMonth) DateFmt.chartMonth(day) else DateFmt.chartDay(day),
                style = labelStyle,
                softWrap = false,
                maxLines = 1
            )
        }
        val labels = placeDateLabels(
            candidates = dateLabelCandidates(points.map { it.dayStart }),
            bars = points.size,
            width = size.width,
            gap = 6.dp.toPx(),
            labelWidth = { label(it).size.width.toFloat() }
        )

        val tick = 4.dp.toPx()
        val line = 1.dp.toPx()
        val textHeight = labels.maxOfOrNull { label(it.index).size.height } ?: 0
        // Large system text needs a taller strip for the dates.
        val chartHeight = size.height - maxOf(24.dp.toPx(), tick + textHeight)
        val slotWidth = size.width / points.size
        val barWidth = (slotWidth / 2.5f).coerceAtMost(28.dp.toPx())

        onDrawBehind {
            points.forEachIndexed { index, point ->
                val slotStart = index * slotWidth
                val salesHeight = (point.sales / maxValue * chartHeight).toFloat()
                val expenseHeight = (point.expenses / maxValue * chartHeight).toFloat()

                drawRect(
                    color = salesColor,
                    topLeft = Offset(slotStart + slotWidth / 2 - barWidth, chartHeight - salesHeight),
                    size = Size(barWidth, salesHeight)
                )
                drawRect(
                    color = expenseColor,
                    topLeft = Offset(slotStart + slotWidth / 2, chartHeight - expenseHeight),
                    size = Size(barWidth, expenseHeight)
                )
            }

            drawLine(axisColor, Offset(0f, chartHeight), Offset(size.width, chartHeight), strokeWidth = line)
            labels.forEach {
                val x = (it.index + 0.5f) * slotWidth
                drawLine(axisColor, Offset(x, chartHeight), Offset(x, chartHeight + tick), strokeWidth = line)
                drawText(label(it.index), topLeft = Offset(it.left, chartHeight + tick))
            }
        }
    })

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        LegendDot(salesColor, str(R.string.sales))
        Spacer(Modifier.width(16.dp))
        LegendDot(expenseColor, str(R.string.expenses))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
