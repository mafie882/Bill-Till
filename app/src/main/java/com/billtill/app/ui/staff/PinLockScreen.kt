package com.billtill.app.ui.staff

import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.billtill.app.data.PinGuard
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.ui.common.appViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shown before the main app when Settings > "Require staff PIN" is on.
 * Checks the entered PIN against the local StaffUser table only — there
 * is no server round-trip, no account, nothing to fail without a network.
 */
@Composable
fun PinLockScreen(onUnlocked: (StaffUser) -> Unit) {
    val vm = appViewModel { app -> StaffViewModel(app.repository) }
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedRole by remember { mutableStateOf("STAFF") }
    val allStaff by vm.staff.collectAsState()
    var showForgot by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var waitMs by remember { mutableLongStateOf(PinGuard.remainingMs(context)) }
    LaunchedEffect(waitMs > 0) {
        while (waitMs > 0) { delay(500); waitMs = PinGuard.remainingMs(context) }
    }

    if (showForgot) {
        ForgotAdminPinDialog(
            allStaff = allStaff,
            onDismiss = { showForgot = false },
            onReset = { admin ->
                vm.saveStaff(admin) {
                    showForgot = false
                    PinGuard.clear(context)
                    onUnlocked(admin)
                }
            }
        )
    }

    fun submit() {
        scope.launch {
            if (PinGuard.remainingMs(context) > 0) return@launch
            val staff = vm.byPin(pin)
            when {
                staff == null -> {
                    error = str(R.string.incorrect_pin)
                    pin = ""
                    waitMs = PinGuard.recordFailure(context)
                }
                selectedRole == "ADMIN" && staff.role != "ADMIN" -> {
                    error = str(R.string.pin_belongs_to_staff)
                    pin = ""
                }
                // An admin PIN is allowed to continue through the Staff tab too —
                // admins already have full access everywhere, so there's no need
                // to make them switch tabs first.
                else -> {
                    if (staff.isActiveAdmin()) PinGuard.clear(context)
                    onUnlocked(staff)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(str(R.string.who_is_logging_in), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = selectedRole == "STAFF",
                    onClick = { selectedRole = "STAFF"; error = null },
                    label = { Text(str(R.string.staff_tab)) }
                )
                FilterChip(
                    selected = selectedRole == "ADMIN",
                    onClick = { selectedRole = "ADMIN"; error = null },
                    label = { Text(str(R.string.admin)) }
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                pin.map { "•" }.joinToString(" ").ifBlank { "— — — —" },
                style = MaterialTheme.typography.displaySmall
            )
            val shown = if (waitMs > 0) str(R.string.pin_wait, ((waitMs + 999) / 1000).toString()) else error
            shown?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.width(260.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items((1..9).toList()) { digit ->
                    OutlinedButton(
                        onClick = { if (pin.length < 8) pin += digit; error = null },
                        modifier = Modifier.size(72.dp)
                    ) { Text(digit.toString(), style = MaterialTheme.typography.titleLarge) }
                }
                item {
                    OutlinedButton(
                        onClick = { pin = pin.dropLast(1); error = null },
                        modifier = Modifier.size(72.dp)
                    ) { Text("⌫") }
                }
                item {
                    OutlinedButton(
                        onClick = { if (pin.length < 8) pin += "0"; error = null },
                        modifier = Modifier.size(72.dp)
                    ) { Text("0", style = MaterialTheme.typography.titleLarge) }
                }
                item {
                    Button(
                        onClick = { submit() },
                        enabled = pin.length >= 4 && waitMs <= 0,
                        modifier = Modifier.size(72.dp)
                    ) { Text(str(R.string.ok)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { showForgot = true }) { Text(str(R.string.forgot_admin_pin)) }
        }
    }
}
