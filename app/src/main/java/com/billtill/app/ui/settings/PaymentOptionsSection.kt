package com.billtill.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.PaymentOptions
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.StoredText
import com.billtill.app.i18n.str
import com.billtill.app.ui.common.AdminIdle

/** Which payment methods are offered, the owner's own ones, and the mobile services. */
@Composable
internal fun PaymentOptionsSection(refreshKey: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    var hidden by remember(refreshKey) { mutableStateOf(SettingsPrefs.hiddenMethods(context)) }
    var custom by remember(refreshKey) { mutableStateOf(SettingsPrefs.customMethods(context)) }
    var mobiles by remember(refreshKey) { mutableStateOf(SettingsPrefs.mobileNames(context)) }

    Text(str(R.string.payment_options), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(str(R.string.payment_options_explain), style = MaterialTheme.typography.bodySmall)
    PaymentOptions.builtIn.filter { it != PaymentOptions.CASH }.forEach { method ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(StoredText.paymentMethod(method), modifier = Modifier.weight(1f))
            Switch(
                checked = method !in hidden,
                onCheckedChange = { on ->
                    AdminIdle.touch()
                    hidden = if (on) hidden - method else hidden + method
                    SettingsPrefs.setHiddenMethods(context, hidden)
                    onChanged()
                }
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(str(R.string.own_methods), style = MaterialTheme.typography.labelLarge)
    NameList(
        names = custom,
        addLabel = str(R.string.add_method),
        accepts = { PaymentOptions.canAdd(it, custom) },
        onChange = { custom = it; SettingsPrefs.setCustomMethods(context, it); onChanged() }
    )

    Spacer(Modifier.height(24.dp))
    Text(str(R.string.mobile_names), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(str(R.string.mobile_names_explain), style = MaterialTheme.typography.bodySmall)
    NameList(
        names = mobiles,
        addLabel = str(R.string.add_mobile),
        accepts = { name -> mobiles.none { it.equals(name, ignoreCase = true) } },
        onChange = { mobiles = it; SettingsPrefs.setMobileNames(context, it); onChanged() }
    )
}

/** Removable chips and a box to add one more. */
@Composable
private fun NameList(names: List<String>, addLabel: String, accepts: (String) -> Boolean, onChange: (List<String>) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val wanted = text.trim()
    Spacer(Modifier.height(8.dp))
    FlowRowBanks(banks = names, onRemove = { AdminIdle.touch(); onChange(names - it) })
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { AdminIdle.touch(); text = it },
            label = { Text(addLabel) },
            isError = wanted.isNotEmpty() && !accepts(wanted),
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        TextButton(enabled = wanted.isNotEmpty() && accepts(wanted), onClick = {
            onChange(names + wanted)
            text = ""
        }) { Text(str(R.string.add)) }
    }
}
