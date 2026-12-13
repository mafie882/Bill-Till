package com.openpos.app.ui.settings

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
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
import com.openpos.app.data.BackupHistory
import com.openpos.app.data.BackupManager
import com.openpos.app.data.BackupManager.BackupPart
import com.openpos.app.data.RecoveryCode
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.ShopIdentity
import com.openpos.app.data.ShopMode
import com.openpos.app.data.isActiveAdmin
import com.openpos.app.ui.cart.CartViewModel
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.ui.staff.NewRecoveryCodeDialog
import com.openpos.app.ui.staff.StaffViewModel
import com.openpos.app.ui.theme.AccentPreset
import com.openpos.app.ui.theme.ThemeMode
import com.openpos.app.ui.theme.ThemeState
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    cartViewModel: CartViewModel,
    onOpenCustomers: () -> Unit = {},
    onOpenStaff: () -> Unit = {},
    onOpenCreditSales: () -> Unit = {},
    onOpenOutlets: () -> Unit = {},
    onOpenBillDesigner: () -> Unit = {},
    onLockNow: () -> Unit = {}
) {
    val app = openPosApp()
    val staffVm = appViewModel { a -> StaffViewModel(a.repository) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Bumped after a backup is restored, so every field below re-reads the
    // restored settings. Without it the screen would keep showing (and, on
    // the next edit of e.g. the bank list, write back) the old values.
    var settingsVersion by remember { mutableIntStateOf(0) }
    var currencySymbol by remember(settingsVersion) { mutableStateOf(Money.symbol) }
    var businessName by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessName(context)) }
    var businessAddress by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessAddress(context)) }
    var businessPhone by remember(settingsVersion) { mutableStateOf(SettingsPrefs.businessPhone(context)) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    // Live: follows the setting even when a restore changes it.
    val requireStaffPin = cartViewModel.requireStaffPin
    val staffList by staffVm.staff.collectAsState()
    var showEnableLockDialog by remember { mutableStateOf(false) }
    var shopMode by remember(settingsVersion) { mutableStateOf(ShopIdentity.mode(context)) }
    var hasRecoveryCode by remember(settingsVersion) { mutableStateOf(RecoveryCode.isSetUp(context)) }
    /** A code that was just made and must be shown, once, before anything else. */
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }
    var confirmReplaceRecovery by remember { mutableStateOf(false) }
    var bankNames by remember(settingsVersion) { mutableStateOf(SettingsPrefs.bankNames(context)) }
    var paperWidthMm by remember(settingsVersion) { mutableStateOf(SettingsPrefs.paperWidthMm(context)) }
    var newBankText by remember { mutableStateOf("") }

    // Admin-only sensitive settings (business details, currency, staff
    // accounts, backup/restore). When staff PIN is off, there's only one
    // person using this app, so everything is open. When it's on, a
    // CASHIER needs an ADMIN's PIN to get in here — entered once per visit
    // to this screen, not stored anywhere.
    var adminUnlockedThisVisit by remember { mutableStateOf(false) }
    var showAdminPinDialog by remember { mutableStateOf(false) }
    var adminPinError by remember { mutableStateOf<String?>(null) }
    val isAdmin = !requireStaffPin || cartViewModel.loggedInStaffRole == "ADMIN" || adminUnlockedThisVisit

    if (showAdminPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdminPinDialog = false },
            title = { Text("Admin PIN required") },
            text = {
                Column {
                    Text("These settings are restricted to admins. Ask an admin to enter their PIN.")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); adminPinError = null },
                        label = { Text("Admin PIN") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    adminPinError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val staff = staffVm.byPin(pin)
                        if (staff != null && staff.isActiveAdmin()) {
                            adminUnlockedThisVisit = true
                            showAdminPinDialog = false
                        } else {
                            adminPinError = "Incorrect PIN, or that PIN isn't an admin account."
                        }
                    }
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { showAdminPinDialog = false }) { Text("Cancel") }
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
            onDismissRequest = { showEnableLockDialog = false },
            title = { Text(if (hasAdmin) "Turn on the PIN lock" else "Add an admin first") },
            text = {
                Column {
                    if (!hasAdmin) {
                        Text(
                            "The PIN lock needs at least one active admin account, or nobody could " +
                                "open Settings to turn it off again. Tap \"Manage staff\", add an " +
                                "account for yourself and choose Admin."
                        )
                    } else {
                        Text(
                            "Enter an admin PIN. You'll stay logged in as that admin; after that, " +
                                "everyone needs their own PIN to use the app."
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); error = null },
                            label = { Text("Admin PIN") },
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
                    TextButton(onClick = { showEnableLockDialog = false; onOpenStaff() }) { Text("Manage staff") }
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
                                        newRecoveryCode = RecoveryCode.createNew(context)
                                        hasRecoveryCode = true
                                    }
                                } else {
                                    error = "Incorrect PIN, or that PIN isn't an active admin account."
                                }
                            }
                        }
                    ) { Text("Turn on") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnableLockDialog = false }) { Text("Cancel") }
            }
        )
    }

    newRecoveryCode?.let { code ->
        NewRecoveryCodeDialog(code = code, onDone = { newRecoveryCode = null })
    }

    if (confirmReplaceRecovery) {
        AlertDialog(
            onDismissRequest = { confirmReplaceRecovery = false },
            title = { Text("Make a new recovery code?") },
            text = { Text("The old code stops working as soon as the new one is made. Throw away the paper it's on.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReplaceRecovery = false
                    newRecoveryCode = RecoveryCode.createNew(context)
                    hasRecoveryCode = true
                }) { Text("Make new code") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplaceRecovery = false }) { Text("Cancel") }
            }
        )
    }

    val allBackupParts = remember { BackupPart.entries.toSet() }
    var pendingExportParts by remember { mutableStateOf<Set<BackupPart>?>(null) }
    var showBackupPartsDialog by remember { mutableStateOf(false) }
    var selectedBackupParts by remember { mutableStateOf(allBackupParts) }
    /** Non-null while a backup is being saved, read or restored: what to show next to the spinner. */
    var backupBusy by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Pair<Uri, BackupManager.Preview>?>(null) }
    // This phone's log of exports and imports (see BackupHistory) — not a setting, so a restore keeps it.
    var backupHistory by remember { mutableStateOf(BackupHistory.all(context)) }
    var showBackupHistory by remember { mutableStateOf(false) }
    fun logBackup(entry: BackupHistory.Entry) {
        BackupHistory.add(context, entry)
        backupHistory = BackupHistory.all(context)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val parts = pendingExportParts
        pendingExportParts = null
        if (uri != null && parts != null) {
            backupBusy = "Saving backup…"
            statusMessage = null
            // Read before saving: a failed export deletes the file.
            val fileName = BackupHistory.displayName(context, uri)
            scope.launch {
                try {
                    val lines = app.backupManager.exportTo(context, uri, parts)
                    statusIsError = false
                    statusMessage = "Backup saved. It holds:\n" + lines.joinToString("\n") { "• $it" }
                    logBackup(
                        BackupHistory.Entry(
                            kind = BackupHistory.EXPORT, at = System.currentTimeMillis(),
                            fileName = fileName, success = true, lines = lines
                        )
                    )
                } catch (e: Exception) {
                    statusIsError = true
                    statusMessage = "The backup could not be saved: ${e.message ?: e.javaClass.simpleName}"
                    logBackup(
                        BackupHistory.Entry(
                            kind = BackupHistory.EXPORT, at = System.currentTimeMillis(),
                            fileName = fileName, success = false,
                            error = e.message ?: e.javaClass.simpleName
                        )
                    )
                } finally {
                    backupBusy = null
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            backupBusy = "Reading backup…"
            statusMessage = null
            scope.launch {
                try {
                    pendingRestore = uri to app.backupManager.preview(context, uri)
                } catch (e: Exception) {
                    statusIsError = true
                    statusMessage = e.message ?: "Couldn't read that file."
                    logBackup(
                        BackupHistory.Entry(
                            kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                            fileName = BackupHistory.displayName(context, uri), success = false,
                            error = "Not restored: " + (e.message ?: "couldn't read that file.")
                        )
                    )
                } finally {
                    backupBusy = null
                }
            }
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = ThemeState.mode == mode,
                        onClick = {
                            ThemeState.mode = mode
                            SettingsPrefs.setThemeMode(context, mode)
                        },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Accent color", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AccentPreset.entries.forEach { preset ->
                    val selected = ThemeState.preset == preset
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(preset.swatch)
                                .border(
                                    width = if (selected) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable {
                                    ThemeState.preset = preset
                                    SettingsPrefs.setAccentPreset(context, preset)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            preset.label.substringBefore(" ("),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Printer", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Thermal paper width, for the Bluetooth receipt printer button. " +
                    "Printing a full page on regular A4 paper (any Wi-Fi/USB printer, " +
                    "or \"Save as PDF\") is offered separately on each receipt and doesn't need this.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = paperWidthMm == 58,
                    onClick = { paperWidthMm = 58; SettingsPrefs.setPaperWidthMm(context, 58) },
                    label = { Text("58mm (narrow)") }
                )
                FilterChip(
                    selected = paperWidthMm == 80,
                    onClick = { paperWidthMm = 80; SettingsPrefs.setPaperWidthMm(context, 80) },
                    label = { Text("80mm (wide)") }
                )
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Money", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Due / Credits, Borrow , and advance orders paid for up front.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenCreditSales, modifier = Modifier.fillMaxWidth()) {
                Text("Credit, payables & advance orders")
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Customers", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenCustomers, modifier = Modifier.fillMaxWidth()) {
                Text("Manage customers")
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            if (shopMode == ShopMode.MAIN) {
                Text("Outlets", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Import the outlets' end-of-day files and see every shop's sales, profit, " +
                        "dues and stock.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenOutlets, modifier = Modifier.fillMaxWidth()) {
                    Text("Outlets: day files & reports")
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
                    Text("Admin settings are locked", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Currency, business details, staff accounts, and backup/restore " +
                        "need an admin PIN.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { showAdminPinDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Unlock with admin PIN")
                }
                Spacer(Modifier.height(16.dp))
            } else {
                Text("Currency symbol", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = currencySymbol,
                    onValueChange = {
                        currencySymbol = it
                        Money.symbol = it.ifBlank { "$" }
                        SettingsPrefs.setCurrencySymbol(context, it)
                    },
                    modifier = Modifier.fillMaxWidth(0.4f)
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Business details", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Printed on the header of every bill.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it; SettingsPrefs.setBusinessName(context, it) },
                    label = { Text("Business name") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessAddress,
                    onValueChange = { businessAddress = it; SettingsPrefs.setBusinessAddress(context, it) },
                    label = { Text("Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessPhone,
                    onValueChange = { businessPhone = it; SettingsPrefs.setBusinessPhone(context, it) },
                    label = { Text("Phone") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                ShopsSettingsSection(refreshKey = settingsVersion, onChanged = { shopMode = ShopIdentity.mode(context) })

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Bank names", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Shown as quick-pick buttons at checkout when payment is \"Bank transfer\". " +
                        "Edit this list to match the banks you actually deal with.",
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
                        onValueChange = { newBankText = it },
                        label = { Text("Add a bank") },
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
                    }) { Text("Add") }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Bill design", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Arrange the logo, text, fields and QR code on your thermal and PDF bills, " +
                        "and choose what they show.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenBillDesigner, modifier = Modifier.fillMaxWidth()) {
                    Text("Open bill designer")
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Staff accounts", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Optional, off by default. A local PIN only — there is no " +
                        "internet login involved. Admins can do everything. Cashiers " +
                        "can sell; anything more (reports, discounts, refunds, products, " +
                        "stock, expenses, credit) is a permission an admin switches on " +
                        "per cashier in Manage staff.",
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
                    Text("Require staff PIN to use this app")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenStaff, modifier = Modifier.fillMaxWidth()) {
                    Text("Manage staff")
                }
                if (requireStaffPin) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onLockNow, modifier = Modifier.fillMaxWidth()) {
                        Text("Lock now / switch user")
                    }
                }
                if (requireStaffPin || hasRecoveryCode) {
                    Spacer(Modifier.height(16.dp))
                    Text("Recovery code", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    if (hasRecoveryCode) {
                        Text(
                            "If every admin PIN is forgotten, \"Forgot admin PIN?\" on the lock " +
                                "screen takes this code and lets you set a new one. Lost the paper? " +
                                "Make a new code; the old one stops working.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { confirmReplaceRecovery = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Make a new recovery code")
                        }
                    } else {
                        Text(
                            "No recovery code yet. If every admin PIN is forgotten, the lock " +
                                "can't be opened. Make one now and write it down.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                newRecoveryCode = RecoveryCode.createNew(context)
                                hasRecoveryCode = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Make a recovery code") }
                    }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "This app has no account and no cloud sync. Everything is stored only " +
                        "on this device. A backup saves all of it — sales, products and their " +
                        "photos, customers, staff, money records and every setting — into one " +
                        ".zip file you keep somewhere safe (a computer, a memory card, a cloud " +
                        "folder). If this phone is lost or broken, install OpenPOS on another " +
                        "phone and import that file to get everything back.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                val lastExportAt = backupHistory.firstOrNull { it.isExport && it.ok }?.at
                Text(
                    if (lastExportAt != null) {
                        "Last backup exported: ${DateFmt.full(lastExportAt)} (${daysAgoLabel(lastExportAt)})"
                    } else {
                        "No backup has been exported from this phone yet."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (lastExportAt == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = { showBackupPartsDialog = true },
                    enabled = backupBusy == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export backup file") }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    // Any type: zips are reported under several MIME types, and
                    // older backups are .json. The file is checked once picked.
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = backupBusy == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import backup file") }

                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { showBackupHistory = true }) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (backupHistory.isEmpty()) "Backup history" else "Backup history (${backupHistory.size})"
                    )
                }

                backupBusy?.let {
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
                "OpenPOS is free, open-source point-of-sale software. " +
                    "No login, no subscription, no feature is ever locked behind payment.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showBackupPartsDialog) {
        AlertDialog(
            onDismissRequest = { showBackupPartsDialog = false },
            title = { Text("What to include in this backup?") },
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
                        Text("Everything (recommended)", fontWeight = FontWeight.SemiBold)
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
                            "Restoring this file will replace only the ticked parts and leave the rest alone.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedBackupParts.isNotEmpty(),
                    onClick = {
                        pendingExportParts = selectedBackupParts
                        showBackupPartsDialog = false
                        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
                        exportLauncher.launch("OpenPOS-backup-$stamp.zip")
                    }
                ) { Text("Export") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupPartsDialog = false }) { Text("Cancel") }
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

    pendingRestore?.let { (uri, preview) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    preview.exportedAt?.let {
                        Text("Saved ${DateFmt.full(it)}", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("This file holds:", style = MaterialTheme.typography.labelLarge)
                    preview.lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        when {
                            preview.isOldFormat ->
                                "This is an older backup file. Restoring it replaces all sales, products, " +
                                    "customers, expenses, staff and other records on this phone. Older " +
                                    "backups don't hold settings or photos, so those stay as they are here."
                            preview.parts == allBackupParts ->
                                "Restoring replaces everything on this phone with the copy in this file."
                            else ->
                                "Restoring replaces only the parts listed above. Everything else on this " +
                                    "phone stays as it is."
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "This can't be undone. If you might still need what's on this phone now, " +
                            "export a backup of it first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    backupBusy = "Restoring…"
                    statusMessage = null
                    val fileName = BackupHistory.displayName(context, uri)
                    scope.launch {
                        try {
                            val lines = app.backupManager.restoreFrom(context, uri)
                            settingsVersion++
                            statusIsError = false
                            statusMessage = "Backup restored:\n" + lines.joinToString("\n") { "• $it" }
                            logBackup(
                                BackupHistory.Entry(
                                    kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                                    fileName = fileName, success = true, lines = lines,
                                    backupMadeAt = preview.exportedAt
                                )
                            )
                        } catch (e: Exception) {
                            statusIsError = true
                            statusMessage = "Restore failed, so nothing on this phone was replaced. " +
                                (e.message ?: e.javaClass.simpleName)
                            logBackup(
                                BackupHistory.Entry(
                                    kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                                    fileName = fileName, success = false,
                                    error = "Restore failed, nothing was replaced. " + (e.message ?: e.javaClass.simpleName),
                                    backupMadeAt = preview.exportedAt
                                )
                            )
                        } finally {
                            backupBusy = null
                        }
                    }
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text("Cancel") }
            }
        )
    }
}

/** "today", "yesterday", "5 days ago". */
private fun daysAgoLabel(millis: Long): String {
    val days = ((DateFmt.startOfDay() - DateFmt.startOfDay(millis)) / (24L * 60 * 60 * 1000)).toInt()
    return when {
        days <= 0 -> "today"
        days == 1 -> "yesterday"
        else -> "$days days ago"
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
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear backup history?") },
            text = { Text("This only clears the list. No backup file and no shop data is deleted.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backup history") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (entries.isEmpty()) {
                    Text("No backups exported or imported on this phone yet.")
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
                                    entry.isExport && entry.ok -> "Exported"
                                    entry.isExport -> "Export failed"
                                    entry.ok -> "Imported (restored)"
                                    else -> "Import failed"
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
                                    "Backup made ${DateFmt.full(it)}",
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
                        "Kept on this phone only (the last 50), and not changed by restoring a backup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (entries.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) { Text("Clear history") }
            }
        }
    )
}

@Composable
private fun FlowRowBanks(banks: List<String>, onRemove: (String) -> Unit) {
    if (banks.isEmpty()) {
        Text("No banks added yet.", style = MaterialTheme.typography.bodySmall)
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
                        Icon(Icons.Default.Close, contentDescription = "Remove $bank", modifier = Modifier.size(14.dp))
                    }
                }
            )
        }
    }
}
