package com.billtill.app.ui.staff

import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.util.latinDigits
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.billtill.app.data.RecoveryCode
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.data.pinTakenBy

/**
 * Shows a brand-new recovery code. This is the only time it's ever shown —
 * just a hash is kept — so the dialog can't be closed until the owner says
 * they've written it down.
 */
@Composable
fun NewRecoveryCodeDialog(code: String, onDone: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    AlertDialog(
        modifier = Modifier.countsAsUse(),
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(str(R.string.write_down_code)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    str(R.string.code_explain)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    code,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    str(R.string.code_shown_once),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { confirmed = !confirmed },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text(str(R.string.written_down))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = confirmed, onClick = onDone) { Text(str(R.string.done)) }
        }
    )
}

/**
 * "Forgot admin PIN?" on the lock screen: the recovery code, then a new PIN
 * for one admin account, then straight in as that admin.
 */
@Composable
fun ForgotAdminPinDialog(
    allStaff: List<StaffUser>,
    onDismiss: () -> Unit,
    onReset: (StaffUser) -> Unit
) {
    val context = LocalContext.current
    val hasCode = remember { RecoveryCode.isSetUp(context) }
    var verified by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }
    val admins = allStaff.filter { it.isActiveAdmin() }
    var chosenId by remember { mutableStateOf<Long?>(null) }
    val chosen = admins.firstOrNull { it.id == chosenId } ?: admins.firstOrNull()
    var newPin by remember { mutableStateOf("") }
    val pinOwner = if (chosen != null && newPin.length >= 4) pinTakenBy(allStaff, newPin, chosen.id) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (verified) str(R.string.set_new_admin_pin) else str(R.string.forgot_admin_pin)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    !hasCode -> Text(
                        str(R.string.no_recovery_code_here)
                    )
                    !verified -> {
                        Text(str(R.string.type_recovery_code))
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.take(20); codeError = null },
                            label = { Text(str(R.string.recovery_code)) },
                            placeholder = { Text("XXXX-XXXX-XXXX") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                keyboardType = KeyboardType.Ascii
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        codeError?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    chosen == null -> Text(
                        str(R.string.no_active_admin)
                    )
                    else -> {
                        if (admins.size > 1) {
                            Text(str(R.string.which_admin), style = MaterialTheme.typography.labelLarge)
                            admins.forEach { admin ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { chosenId = admin.id },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = admin.id == chosen.id, onClick = { chosenId = admin.id })
                                    Text(admin.name)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        } else {
                            Text(str(R.string.new_pin_for, chosen.name))
                            Spacer(Modifier.height(10.dp))
                        }
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = { newPin = it.latinDigits().filter { c -> c.isDigit() }.take(8) },
                            label = { Text(str(R.string.new_pin_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                        pinOwner?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(str(R.string.pin_in_use, it), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                !hasCode -> TextButton(onClick = onDismiss) { Text(str(R.string.ok)) }
                !verified -> TextButton(
                    enabled = codeText.isNotBlank(),
                    onClick = {
                        if (RecoveryCode.matches(context, codeText)) verified = true
                        else codeError = str(R.string.wrong_recovery_code)
                    }
                ) { Text(str(R.string.next)) }
                chosen == null -> TextButton(onClick = onDismiss) { Text(str(R.string.ok)) }
                else -> TextButton(
                    enabled = newPin.length >= 4 && pinOwner == null,
                    onClick = { onReset(chosen.copy(pin = newPin)) }
                ) { Text(str(R.string.save_and_login)) }
            }
        },
        dismissButton = {
            if (hasCode) TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
