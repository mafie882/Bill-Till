package com.billtill.app.ui.settings

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import androidx.compose.runtime.DisposableEffect
import com.billtill.app.util.latinDigits
import com.billtill.app.i18n.Lang
import com.billtill.app.i18n.BillLanguage
import com.billtill.app.i18n.AppLanguage
import androidx.compose.runtime.saveable.rememberSaveable
import android.app.Activity
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import com.billtill.app.data.BackupHistory
import com.billtill.app.data.BackupManager
import com.billtill.app.data.BackupManager.BackupPart
import com.billtill.app.data.PinGuard
import com.billtill.app.data.RecoveryCode
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.PaymentOptions
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.common.billTillApp
import com.billtill.app.ui.staff.NewRecoveryCodeDialog
import com.billtill.app.ui.staff.StaffViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The backup parts ticked in the export dialog, saved by name. */
private val BackupPartsSaver: Saver<Set<BackupPart>, Any> = listSaver(
    save = { parts -> parts.map { it.name } },
    restore = { names -> names.mapNotNull { n -> BackupPart.entries.firstOrNull { it.name == n } }.toSet() }
)

/** The parts an export in progress was asked for (null when none); saved by name. */
private val PendingPartsSaver: Saver<Set<BackupPart>?, Any> = Saver(
    save = { parts -> parts?.map { it.name } },
    restore = { saved ->
        (saved as List<*>).mapNotNull { n -> BackupPart.entries.firstOrNull { it.name == n } }.toSet()
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    cartViewModel: CartViewModel,
    onOpenCustomers: () -> Unit = {},
    onOpenStaff: () -> Unit = {},
    onOpenOutlets: () -> Unit = {},
    onOpenBillDesigner: () -> Unit = {},
    onOpenOffers: () -> Unit = {},
    onLockNow: () -> Unit = {}
) {
    val app = billTillApp()
    val staffVm = appViewModel { a -> StaffViewModel(a.repository) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Bumped after a backup is restored, so every field below re-reads the
    // restored settings. Without it the screen would keep showing (and, on
    // the next edit of e.g. the bank list, write back) the old values.
    var settingsVersion by remember { mutableIntStateOf(0) }
    // A catalog taken on this screen can bring new banks and charge rates.
    LaunchedEffect(CatalogApply.done) { if (CatalogApply.done != null) settingsVersion++ }
    var askQuantity by remember(settingsVersion) { mutableStateOf(SettingsPrefs.askQuantity(context)) }
    var currencySymbol by remember(settingsVersion) { mutableStateOf(Money.symbol) }
    var businessName by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessName(context)) }
    var businessAddress by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessAddress(context)) }
    var businessPhone by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessPhone(context)) }
    // Saveable: restoring a backup that changes the language rebuilds the screen.
    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var statusIsError by rememberSaveable { mutableStateOf(false) }
    var billLanguage by remember(settingsVersion) { mutableStateOf(SettingsPrefs.billLanguage(context)) }
    // Live: follows the setting even when a restore changes it.
    val requireStaffPin = cartViewModel.requireStaffPin
    val staffList by staffVm.staff.collectAsState()
    var showEnableLockDialog by rememberSaveable { mutableStateOf(false) }
    var shopMode by remember(settingsVersion) { mutableStateOf(ShopIdentity.mode(context)) }
    var hasRecoveryCode by remember(settingsVersion) { mutableStateOf(RecoveryCode.isSetUp(context)) }
    /** A code that was just made and must be shown, once, before anything else. */
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }
    var confirmReplaceRecovery by rememberSaveable { mutableStateOf(false) }
    var bankNames by remember(settingsVersion) { mutableStateOf(SettingsPrefs.bankNames(context)) }
    var paperWidthMm by remember(settingsVersion) { mutableStateOf(SettingsPrefs.paperWidthMm(context)) }
    var newBankText by rememberSaveable { mutableStateOf("") }
    // Bumped when the payment options change, so the charge list below follows.
    var optionsVersion by remember { mutableStateOf(0) }

    // Admin-only sensitive settings (business details, currency, staff
    // accounts, backup/restore). When staff PIN is off, there's only one
    // person using this app, so everything is open. When it's on, a
    // CASHIER needs an ADMIN's PIN to get in here — entered once per visit
    // to this screen, not stored anywhere.
    var adminUnlockedThisVisit by remember { mutableStateOf(false) }
    var showAdminPinDialog by rememberSaveable { mutableStateOf(false) }
    var adminPinError by rememberSaveable { mutableStateOf<String?>(null) }
    val isAdmin = !requireStaffPin || cartViewModel.loggedInStaffRole == "ADMIN" || adminUnlockedThisVisit
    // Told to the nav graph, which locks it again after a minute without use.
    DisposableEffect(adminUnlockedThisVisit) {
        cartViewModel.settingsPinUnlocked = adminUnlockedThisVisit
        onDispose { cartViewModel.settingsPinUnlocked = false }
    }

    if (showAdminPinDialog) {
        var pin by remember { mutableStateOf("") }
        var waitMs by remember { mutableLongStateOf(PinGuard.remainingMs(context)) }
        LaunchedEffect(waitMs > 0) {
            while (waitMs > 0) { delay(500); waitMs = PinGuard.remainingMs(context) }
        }
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { showAdminPinDialog = false },
            title = { Text(str(R.string.admin_pin_required)) },
            text = {
                Column {
                    Text(str(R.string.admin_only_explain))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { AdminIdle.touch(); pin = it.latinDigits().filter { c -> c.isDigit() }.take(8); adminPinError = null },
                        label = { Text(str(R.string.admin_pin)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val shown = if (waitMs > 0) str(R.string.pin_wait, ((waitMs + 999) / 1000).toString()) else adminPinError
                    shown?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = waitMs <= 0, onClick = {
                    scope.launch {
                        if (PinGuard.remainingMs(context) > 0) return@launch
                        val staff = staffVm.byPin(pin)
                        if (staff != null && staff.isActiveAdmin()) {
                            PinGuard.clear(context)
                            adminUnlockedThisVisit = true
                            showAdminPinDialog = false
                        } else {
                            adminPinError = str(R.string.wrong_admin_pin)
                            waitMs = PinGuard.recordFailure(context)
                            pin = ""
                        }
                    }
                }) { Text(str(R.string.unlock)) }
            },
            dismissButton = {
                TextButton(onClick = { showAdminPinDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    if (showEnableLockDialog) {
        // Turning the lock on needs an admin PIN: it proves an active admin
        // exists and that someone here knows its PIN — otherwise the lock could
        // shut everyone out of Settings, the only place to turn it off again.
        val hasAdmin = staffList.any { it.isActiveAdmin() }
        var pin by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { showEnableLockDialog = false },
            title = { Text(if (hasAdmin) str(R.string.turn_on_pin_lock) else str(R.string.add_admin_first)) },
            text = {
                Column {
                    if (!hasAdmin) {
                        Text(
                            str(R.string.pin_lock_needs_admin)
                        )
                    } else {
                        Text(
                            str(R.string.enter_admin_pin_explain)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { AdminIdle.touch(); pin = it.latinDigits().filter { c -> c.isDigit() }.take(8); error = null },
                            label = { Text(str(R.string.admin_pin)) },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        error?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                if (!hasAdmin) {
                    TextButton(onClick = { showEnableLockDialog = false; onOpenStaff() }) { Text(str(R.string.manage_staff)) }
                } else {
                    TextButton(
                        enabled = pin.length >= 4,
                        onClick = {
                            scope.launch {
                                val staff = staffVm.byPin(pin)
                                if (staff != null && staff.isActiveAdmin()) {
                                    // Log in first, so the lock screen doesn't flash up.
                                    cartViewModel.logInStaff(staff)
                                    SettingsPrefs.setRequireStaffPin(context, true)
                                    showEnableLockDialog = false
                                    // The way back in if every admin PIN is forgotten.
                                    if (!RecoveryCode.isSetUp(context)) {
                                        newRecoveryCode = RecoveryCode.newCode()
                                    }
                                } else {
                                    error = str(R.string.wrong_active_admin_pin)
                                }
                            }
                        }
                    ) { Text(str(R.string.turn_on)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnableLockDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    newRecoveryCode?.let { code ->
        // Stored only now, once it is written down: a screen turned while the
        // code is showing must not leave a code nobody has seen.
        NewRecoveryCodeDialog(code = code, onDone = {
            RecoveryCode.store(context, code)
            hasRecoveryCode = true
            newRecoveryCode = null
        })
    }

    if (confirmReplaceRecovery) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmReplaceRecovery = false },
            title = { Text(str(R.string.new_recovery_q)) },
            text = { Text(str(R.string.new_recovery_explain)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReplaceRecovery = false
                    newRecoveryCode = RecoveryCode.newCode()
                }) { Text(str(R.string.make_new_code)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplaceRecovery = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    val allBackupParts = remember { BackupPart.entries.toSet() }
    // Saved: the file picker for an export can restart the screen, and the callback
    // needs to know what to export (otherwise the empty file it made is left behind).
    var pendingExportParts by rememberSaveable(stateSaver = PendingPartsSaver) { mutableStateOf<Set<BackupPart>?>(null) }
    var showBackupPartsDialog by rememberSaveable { mutableStateOf(false) }
    var selectedBackupParts by rememberSaveable(stateSaver = BackupPartsSaver) { mutableStateOf(allBackupParts) }
    var protectBackup by rememberSaveable { mutableStateOf(false) }
    var backupPassword by rememberSaveable { mutableStateOf("") }
    var backupPasswordAgain by rememberSaveable { mutableStateOf("") }
    // Saved with the parts: a screen restarted by the file picker must not
    // quietly write the backup without its password. Empty means none.
    var pendingExportPassword by rememberSaveable { mutableStateOf("") }
    /** A password-protected file picked for restore, waiting for its password. */
    var lockedRestore by remember { mutableStateOf<Uri?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var restorePasswordWrong by remember { mutableStateOf(false) }
    /** Non-null while a backup is being saved, read or restored: what to show next to the spinner. */
    var backupBusy by remember { mutableStateOf<String?>(null) }
    // A save or restore keeps running when the phone is turned; the manager knows.
    val managerBusy by app.backupManager.busy.collectAsState()
    val busyText = managerBusy?.let { str(it) } ?: backupBusy
    var pendingRestore by remember { mutableStateOf<Pair<Uri, BackupManager.Preview>?>(null) }
    // This phone's log of exports and imports (see BackupHistory) — not a setting, so a restore keeps it.
    var backupHistory by remember { mutableStateOf(BackupHistory.all(context)) }
    var showBackupHistory by rememberSaveable { mutableStateOf(false) }
    fun logBackup(entry: BackupHistory.Entry) {
        BackupHistory.add(context, entry)
        backupHistory = BackupHistory.all(context)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) AdminIdle.touch()
        val parts = pendingExportParts
        pendingExportParts = null
        val password = pendingExportPassword
        pendingExportPassword = ""
        if (uri != null && parts != null) {
            backupBusy = str(R.string.saving_backup)
            statusMessage = null
            scope.launch {
                try {
                    // The manager writes the history entry itself (see exportTo).
                    val lines = app.backupManager.exportTo(context, uri, parts, password)
                    statusIsError = false
                    statusMessage = str(R.string.backup_saved_holds) + lines.joinToString("\n") { "• $it" }
                    backupHistory = BackupHistory.all(context)
                } catch (e: CancellationException) {
                    // The screen was left (e.g. the phone was turned). The backup itself
                    // finished or failed on its own and is in the history either way.
                    throw e
                } catch (e: Exception) {
                    statusIsError = true
                    statusMessage = str(R.string.backup_save_failed, e.message ?: e.javaClass.simpleName)
                    backupHistory = BackupHistory.all(context)
                } finally {
                    backupBusy = null
                }
            }
        }
    }

    fun readForRestore(uri: Uri, password: String) {
        backupBusy = str(R.string.reading_backup)
        statusMessage = null
        scope.launch {
            try {
                pendingRestore = uri to app.backupManager.preview(context, uri, password)
                restorePassword = password
                lockedRestore = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupManager.PasswordException) {
                restorePassword = ""
                restorePasswordWrong = e.wrong
                lockedRestore = uri
            } catch (e: Exception) {
                lockedRestore = null
                statusIsError = true
                statusMessage = e.message ?: str(R.string.couldnt_read_file)
                logBackup(
                    BackupHistory.Entry(
                        kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                        fileName = BackupHistory.displayName(context, uri), success = false,
                        error = str(R.string.not_restored_prefix) + (e.message ?: str(R.string.couldnt_read_file_lower))
                    )
                )
            } finally {
                backupBusy = null
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) AdminIdle.touch()
        if (uri != null) readForRestore(uri, "")
    }

    Scaffold(topBar = { TopAppBar(title = { Text(str(R.string.nav_settings)) }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(str(R.string.appearance), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            AppearanceSettings()

            Spacer(Modifier.height(16.dp))
            Text(str(R.string.language), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(str(R.string.language_hint), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val current = SettingsPrefs.appLanguage(context)
                AppLanguage.entries.forEach { option ->
                    FilterChip(
                        selected = current == option,
                        onClick = {
                            if (option != current) {
                                SettingsPrefs.setAppLanguage(context, option)
                                Lang.refresh()
                                // Rebuilds every screen in the new language.
                                (context as? Activity)?.recreate()
                            }
                        },
                        label = {
                            Text(
                                when (option) {
                                    AppLanguage.PHONE -> str(R.string.language_phone)
                                    // Each language by its own name, so it can be found from either.
                                    AppLanguage.ENGLISH -> str(R.string.fixed_english)
                                    AppLanguage.BANGLA -> str(R.string.fixed_bangla)
                                }
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text(str(R.string.selling), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.ask_quantity))
                    Text(str(R.string.ask_quantity_hint), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = askQuantity,
                    onCheckedChange = {
                        askQuantity = it
                        SettingsPrefs.setAskQuantity(context, it)
                    }
                )
            }
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text(str(R.string.printer), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                str(R.string.printer_explain),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = paperWidthMm == 58,
                    onClick = { paperWidthMm = 58; SettingsPrefs.setPaperWidthMm(context, 58) },
                    label = { Text(str(R.string.paper_58)) }
                )
                FilterChip(
                    selected = paperWidthMm == 80,
                    onClick = { paperWidthMm = 80; SettingsPrefs.setPaperWidthMm(context, 80) },
                    label = { Text(str(R.string.paper_80)) }
                )
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text(str(R.string.customers), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenCustomers, modifier = Modifier.fillMaxWidth()) {
                Text(str(R.string.manage_customers))
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            if (shopMode == ShopMode.MAIN) {
                Text(str(R.string.outlets), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.outlets_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenOutlets, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.outlets_open))
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))
            }

            if (!isAdmin) {
                // Everything below this point is admin-only.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.admin_locked), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.admin_locked_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { showAdminPinDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.unlock_with_admin_pin))
                }
                Spacer(Modifier.height(16.dp))
            } else {
                Text(str(R.string.currency_symbol), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = currencySymbol,
                    onValueChange = { AdminIdle.touch();
                        currencySymbol = it
                        Money.symbol = it.ifBlank { "৳" }
                        SettingsPrefs.setCurrencySymbol(context, it)
                    },
                    modifier = Modifier.fillMaxWidth(0.4f)
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.business_details), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.business_details_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { AdminIdle.touch(); businessName = it; SettingsPrefs.setBusinessName(context, it) },
                    label = { Text(str(R.string.business_name)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessAddress,
                    onValueChange = { AdminIdle.touch(); businessAddress = it; SettingsPrefs.setBusinessAddress(context, it) },
                    label = { Text(str(R.string.address)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessPhone,
                    onValueChange = { AdminIdle.touch(); businessPhone = it; SettingsPrefs.setBusinessPhone(context, it) },
                    label = { Text(str(R.string.phone)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                ShopsSettingsSection(refreshKey = settingsVersion, onChanged = { shopMode = ShopIdentity.mode(context) })

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                PaymentOptionsSection(refreshKey = settingsVersion, onChanged = { optionsVersion++ })

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.bank_names), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.bank_names_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                FlowRowBanks(
                    banks = bankNames,
                    onRemove = { bank ->
                        bankNames = bankNames - bank
                        SettingsPrefs.setBankNames(context, bankNames)
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newBankText,
                        onValueChange = { AdminIdle.touch(); newBankText = it },
                        label = { Text(str(R.string.add_bank)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        if (newBankText.isNotBlank()) {
                            bankNames = bankNames + newBankText.trim()
                            SettingsPrefs.setBankNames(context, bankNames)
                            newBankText = ""
                        }
                    }) { Text(str(R.string.add)) }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                val chargeable = remember(bankNames, optionsVersion, settingsVersion) {
                    bankNames + SettingsPrefs.mobileNames(context) +
                        SettingsPrefs.paymentMethods(context).filter { it != PaymentOptions.CASH }
                }
                PaymentChargesSection(names = chargeable, refreshKey = settingsVersion)

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.bill_language), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.bill_language_hint), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BillLanguage.entries.forEach { option ->
                        FilterChip(
                            selected = billLanguage == option,
                            onClick = {
                                billLanguage = option
                                SettingsPrefs.setBillLanguage(context, option)
                                Lang.refresh()
                            },
                            label = {
                                Text(
                                    when (option) {
                                        BillLanguage.SAME_AS_APP -> str(R.string.bill_language_same)
                                        BillLanguage.ENGLISH -> str(R.string.fixed_english)
                                        BillLanguage.BANGLA -> str(R.string.fixed_bangla)
                                    }
                                )
                            }
                        )
                    }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.offers), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(str(R.string.offers_explain), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenOffers, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.manage_offers))
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.bill_design), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.bill_design_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenBillDesigner, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.open_bill_designer))
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.staff_accounts), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.staff_accounts_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = requireStaffPin,
                        onCheckedChange = { on ->
                            if (on) showEnableLockDialog = true
                            else SettingsPrefs.setRequireStaffPin(context, false)
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.require_pin))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenStaff, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.manage_staff))
                }
                if (requireStaffPin) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onLockNow, modifier = Modifier.fillMaxWidth()) {
                        Text(str(R.string.lock_now))
                    }
                }
                if (requireStaffPin || hasRecoveryCode) {
                    Spacer(Modifier.height(16.dp))
                    Text(str(R.string.recovery_code), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    if (hasRecoveryCode) {
                        Text(
                            str(R.string.recovery_explain),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { confirmReplaceRecovery = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(str(R.string.make_new_recovery))
                        }
                    } else {
                        Text(
                            str(R.string.no_recovery_yet),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { newRecoveryCode = RecoveryCode.newCode() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(str(R.string.make_recovery)) }
                    }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text(str(R.string.backup_restore), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    str(R.string.backup_explain),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                val lastExportAt = backupHistory.firstOrNull { it.isExport && it.ok }?.at
                Text(
                    if (lastExportAt != null) {
                        str(R.string.last_backup, DateFmt.full(lastExportAt), daysAgoLabel(lastExportAt))
                    } else {
                        str(R.string.no_backup_yet)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (lastExportAt == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = { showBackupPartsDialog = true },
                    enabled = busyText == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(str(R.string.export_backup)) }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    // Any type: zips are reported under several MIME types, and
                    // older backups are .json. The file is checked once picked.
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = busyText == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(str(R.string.import_backup)) }

                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { showBackupHistory = true }) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (backupHistory.isEmpty()) str(R.string.backup_history) else str(R.string.backup_history_count, backupHistory.size)
                    )
                }

                busyText?.let {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }

                statusMessage?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        it,
                        color = if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text(
                str(R.string.about_line),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showBackupPartsDialog) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { showBackupPartsDialog = false },
            title = { Text(str(R.string.backup_what_q)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val everything = selectedBackupParts == allBackupParts
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selectedBackupParts = if (everything) emptySet() else allBackupParts }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TriStateCheckbox(
                            state = when {
                                everything -> ToggleableState.On
                                selectedBackupParts.isEmpty() -> ToggleableState.Off
                                else -> ToggleableState.Indeterminate
                            },
                            onClick = { selectedBackupParts = if (everything) emptySet() else allBackupParts }
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.everything_recommended), fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    allBackupParts.forEach { part ->
                        val toggle = {
                            selectedBackupParts = if (part in selectedBackupParts) {
                                selectedBackupParts - part
                            } else {
                                selectedBackupParts + part
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { toggle() }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = part in selectedBackupParts, onCheckedChange = { toggle() })
                            Spacer(Modifier.width(4.dp))
                            Column {
                                Text(part.label)
                                Text(
                                    part.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (!everything && selectedBackupParts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            str(R.string.partial_restore_note),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { protectBackup = !protectBackup }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = protectBackup, onCheckedChange = { protectBackup = it })
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.protect_with_password))
                    }
                    if (protectBackup) {
                        OutlinedTextField(
                            value = backupPassword,
                            onValueChange = { AdminIdle.touch(); backupPassword = it },
                            label = { Text(str(R.string.backup_password)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = backupPasswordAgain,
                            onValueChange = { AdminIdle.touch(); backupPasswordAgain = it },
                            label = { Text(str(R.string.backup_password_again)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            str(R.string.backup_password_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedBackupParts.isNotEmpty() &&
                        (!protectBackup || (backupPassword.length >= 6 && backupPassword == backupPasswordAgain)),
                    onClick = {
                        pendingExportPassword = if (protectBackup) backupPassword else ""
                        backupPassword = ""
                        backupPasswordAgain = ""
                        pendingExportParts = selectedBackupParts
                        showBackupPartsDialog = false
                        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
                        exportLauncher.launch("BillTill-backup-$stamp.zip")
                    }
                ) { Text(str(R.string.export)) }
            },
            dismissButton = {
                TextButton(onClick = { showBackupPartsDialog = false }) { Text(str(R.string.cancel)) }
            }
        )
    }

    if (showBackupHistory) {
        BackupHistoryDialog(
            entries = backupHistory,
            onClear = {
                BackupHistory.clear(context)
                backupHistory = emptyList()
            },
            onDismiss = { showBackupHistory = false }
        )
    }

    lockedRestore?.let { uri ->
        if (uri != null) AdminIdle.touch()
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { lockedRestore = null },
            title = { Text(str(R.string.backup_password)) },
            text = {
                Column {
                    Text(str(R.string.backup_needs_password))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { AdminIdle.touch(); typed = it; restorePasswordWrong = false },
                        label = { Text(str(R.string.backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (restorePasswordWrong) {
                        Spacer(Modifier.height(6.dp))
                        Text(str(R.string.wrong_backup_password), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = typed.isNotEmpty() && backupBusy == null,
                    onClick = { readForRestore(uri, typed) }
                ) { Text(str(R.string.next)) }
            },
            dismissButton = {
                TextButton(onClick = { lockedRestore = null }) { Text(str(R.string.cancel)) }
            }
        )
    }

    pendingRestore?.let { (uri, preview) ->
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { pendingRestore = null },
            title = { Text(str(R.string.restore_q)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    preview.exportedAt?.let {
                        Text(str(R.string.saved_at, DateFmt.full(it)), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(str(R.string.file_holds), style = MaterialTheme.typography.labelLarge)
                    preview.lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when {
                            preview.isOldFormat ->
                                str(R.string.restore_old_format)
                            preview.parts == allBackupParts ->
                                str(R.string.restore_replaces_all)
                            else ->
                                str(R.string.restore_replaces_parts)
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        str(R.string.restore_no_undo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    backupBusy = str(R.string.restoring)
                    statusMessage = null
                    scope.launch {
                        val languageBefore = SettingsPrefs.appLanguage(context)
                        try {
                            // The manager writes the history entry itself (see restoreFrom).
                            val lines = app.backupManager.restoreFrom(context, uri, restorePassword)
                            Lang.refresh()
                            settingsVersion++
                            statusIsError = false
                            statusMessage = str(R.string.backup_restored) + lines.joinToString("\n") { "• $it" }
                            backupHistory = BackupHistory.all(context)
                        } catch (e: CancellationException) {
                            // The screen was left (e.g. the phone was turned): the restore
                            // went on to the end and is in the history either way.
                            throw e
                        } catch (e: Exception) {
                            statusIsError = true
                            statusMessage = str(R.string.restore_failed_screen) +
                                (e.message ?: e.javaClass.simpleName)
                            backupHistory = BackupHistory.all(context)
                        } finally {
                            backupBusy = null
                        }
                        if (SettingsPrefs.appLanguage(context) != languageBefore) {
                            (context as? Activity)?.recreate()
                        }
                    }
                }) { Text(str(R.string.restore)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text(str(R.string.cancel)) }
            }
        )
    }
}

/** "today", "yesterday", "5 days ago". */
private fun daysAgoLabel(millis: Long): String {
    val days = ((DateFmt.startOfDay() - DateFmt.startOfDay(millis)) / (24L * 60 * 60 * 1000)).toInt()
    return when {
        days <= 0 -> str(R.string.today)
        days == 1 -> str(R.string.yesterday)
        else -> str(R.string.days_ago, days)
    }
}

/**
 * Every backup export and import made on this phone, newest first: when,
 * which file, what it held or restored, and any error. Lives outside the
 * settings (see BackupHistory), so restoring a backup doesn't replace it.
 */
@Composable
private fun BackupHistoryDialog(
    entries: List<BackupHistory.Entry>,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    if (confirmClear) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmClear = false },
            title = { Text(str(R.string.clear_history_q)) },
            text = { Text(str(R.string.clear_history_explain)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) { Text(str(R.string.clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(str(R.string.cancel)) }
            }
        )
    }
    AlertDialog(
        modifier = Modifier.countsAsUse(),
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.backup_history)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (entries.isEmpty()) {
                    Text(str(R.string.no_backups_yet))
                }
                entries.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            when {
                                !entry.ok -> Icons.Default.ErrorOutline
                                entry.isExport -> Icons.Default.FileUpload
                                else -> Icons.Default.FileDownload
                            },
                            contentDescription = null,
                            tint = if (entry.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 2.dp).size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when {
                                    entry.isExport && entry.ok -> str(R.string.exported)
                                    entry.isExport -> str(R.string.export_failed)
                                    entry.ok -> str(R.string.imported_restored)
                                    else -> str(R.string.import_failed)
                                },
                                fontWeight = FontWeight.SemiBold,
                                color = if (entry.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                            )
                            entry.at?.let { Text(DateFmt.full(it), style = MaterialTheme.typography.bodySmall) }
                            if (!entry.fileName.isNullOrBlank()) {
                                Text(
                                    entry.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            entry.backupMadeAt?.let {
                                Text(
                                    str(R.string.backup_made, DateFmt.full(it)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            entry.lines.orEmpty().forEach {
                                Text("• $it", style = MaterialTheme.typography.bodySmall)
                            }
                            if (!entry.error.isNullOrBlank()) {
                                Text(entry.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                if (entries.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        str(R.string.history_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.close)) }
        },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) { Text(str(R.string.clear_history)) }
            }
        }
    )
}

@Composable
internal fun FlowRowBanks(banks: List<String>, onRemove: (String) -> Unit) {
    if (banks.isEmpty()) {
        Text(str(R.string.nothing_added_yet), style = MaterialTheme.typography.bodySmall)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        banks.forEach { bank ->
            InputChip(
                selected = false,
                onClick = {},
                label = { Text(bank) },
                trailingIcon = {
                    IconButton(onClick = { onRemove(bank) }, modifier = Modifier.size(18.dp)) {
                        Icon(Icons.Default.Close, contentDescription = str(R.string.remove_bank, bank), modifier = Modifier.size(14.dp))
                    }
                }
            )
        }
    }
}
