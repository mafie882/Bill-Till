package com.billtill.app.ui.settings

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.outlets.OutletDayBuilder
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.shopChangeNeedsWarning
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.util.DateFmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HALF_DAY = 12L * 60 * 60 * 1000

/**
 * Settings > Shops: which shop this phone is (single shop, main shop or
 * outlet), its code and name, and, on an outlet, the button that makes the
 * end-of-day file for the main shop. Admin-only, like the rest of the
 * business settings.
 *
 * [refreshKey] changes after a backup restore, so the fields re-read what was
 * restored; [onChanged] tells Settings the shop was saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopsSettingsSection(refreshKey: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val app = billTillApp()
    val scope = rememberCoroutineScope()

    var savedMode by remember(refreshKey) { mutableStateOf(ShopIdentity.mode(context)) }
    // What was typed survives a turn of the phone; `savedMode` is read from the
    // saved identity and `sending` (a send in flight) stay plain.
    var mode by rememberSaveable(refreshKey) { mutableStateOf(ShopIdentity.mode(context)) }
    var code by rememberSaveable(refreshKey) { mutableStateOf(ShopIdentity.code(context)) }
    var name by rememberSaveable(refreshKey) { mutableStateOf(ShopIdentity.name(context)) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }

    var day by rememberSaveable { mutableStateOf(OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var sendFailed by rememberSaveable { mutableStateOf(false) }

    var confirmChange by rememberSaveable { mutableStateOf(false) }

    val save = {
        ShopIdentity.save(context, mode, code, name)
        savedMode = mode
        message = if (mode == ShopMode.SINGLE) {
            str(R.string.saved_inv_again)
        } else {
            str(R.string.saved_code_prefix, code)
        }
        onChanged()
    }

    if (confirmChange) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmChange = false },
            title = { Text(str(R.string.shop_change_title)) },
            text = { Text(str(R.string.shop_change_warning)) },
            confirmButton = {
                TextButton(onClick = { confirmChange = false; save() }) { Text(str(R.string.shop_change_anyway)) }
            },
            dismissButton = { TextButton(onClick = { confirmChange = false }) { Text(str(R.string.cancel)) } }
        )
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        val picked = pickerState.selectedDateMillis
                        if (picked != null) {
                            val chosen = OutletDays.dayString(DateFmt.localDayStartFromUtc(picked) + HALF_DAY)
                            val today = OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)
                            if (chosen > today) {
                                sendFailed = true
                                sendStatus = str(R.string.day_not_yet)
                            } else {
                                day = chosen
                                sendStatus = null
                            }
                        }
                        showPicker = false
                    }
                ) { Text(str(R.string.use_this_day)) }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text(str(R.string.cancel)) } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    Text(str(R.string.shops), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(
        str(R.string.shops_explain),
        style = MaterialTheme.typography.bodySmall
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShopMode.entries.forEach { option ->
            FilterChip(
                selected = mode == option,
                onClick = { mode = option; message = null },
                label = { Text(option.label) }
            )
        }
    }
    if (mode != ShopMode.SINGLE) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { AdminIdle.touch(); code = ShopIdentity.cleanCode(it); message = null },
            label = { Text(str(R.string.shop_code)) },
            placeholder = { Text(if (mode == ShopMode.MAIN) "MAIN" else "OUT1") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { AdminIdle.touch(); name = it; message = null },
            label = { Text(str(R.string.shop_name_field)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            str(R.string.shop_code_unique),
            style = MaterialTheme.typography.bodySmall
        )
    }
    Spacer(Modifier.height(8.dp))
    val unchanged = mode == savedMode && (mode == ShopMode.SINGLE ||
        (code == ShopIdentity.code(context) && name.trim() == ShopIdentity.name(context)))
    Button(
        enabled = !unchanged && (mode == ShopMode.SINGLE || ShopIdentity.isValidCode(code)),
        onClick = {
            val sharingStarted = SettingsPrefs.stockShareFrom(context) != null ||
                SettingsPrefs.catalogImportedAt(context) > 0L
            val warn = shopChangeNeedsWarning(
                sharingStarted, savedMode.name, ShopIdentity.code(context), mode.name, code
            )
            if (warn) {
                confirmChange = true
            } else {
                save()
            }
        }
    ) { Text(str(R.string.save_shop)) }
    message?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    when (savedMode) {
        ShopMode.OUTLET -> {
            Spacer(Modifier.height(20.dp))
            Text(str(R.string.send_day_title), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                str(R.string.send_day_explain),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val today = OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)
                val yesterday = OutletDays.dayString(DateFmt.daysAgo(1) + HALF_DAY)
                FilterChip(selected = day == today, onClick = { day = today; sendStatus = null }, label = { Text(str(R.string.today_chip)) })
                FilterChip(selected = day == yesterday, onClick = { day = yesterday; sendStatus = null }, label = { Text(str(R.string.yesterday_chip)) })
                FilterChip(
                    selected = day != today && day != yesterday,
                    onClick = { showPicker = true },
                    label = { Text(str(R.string.other_day)) }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                str(R.string.day_is) + (OutletDays.startOf(day)?.let { DateFmt.day(it) } ?: day),
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !sending,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    sending = true
                    sendStatus = null
                    scope.launch {
                        try {
                            val built = OutletDayBuilder.build(context, app.repository, day)
                            val file = withContext(Dispatchers.IO) { OutletDayBuilder.writeToCache(context, built) }
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "Bill Till ${built.shopCode} ${built.day}")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, str(R.string.send_day_title)))
                            sendFailed = false
                            sendStatus = str(R.string.day_file_made, built.sales.orEmpty().size, built.expenses.orEmpty().size, built.duePayments.orEmpty().size, built.stock.orEmpty().size)
                        } catch (e: Exception) {
                            sendFailed = true
                            sendStatus = str(R.string.day_file_failed, e.message ?: e.javaClass.simpleName)
                        } finally {
                            sending = false
                        }
                    }
                }
            ) { Text(str(R.string.make_and_send)) }
            if (sending) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            sendStatus?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sendFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            CatalogReceiveSection()
        }
        ShopMode.MAIN -> {
            Spacer(Modifier.height(8.dp))
            Text(
                str(R.string.main_shop_note),
                style = MaterialTheme.typography.bodySmall
            )
            CatalogSendSection()
        }
        ShopMode.SINGLE -> Unit
    }
}
