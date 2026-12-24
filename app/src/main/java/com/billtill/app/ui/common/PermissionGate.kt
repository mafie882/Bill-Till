package com.billtill.app.ui.common

import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.ui.cart.CartViewModel

/**
 * Shows [content] only if the logged-in account is allowed to use
 * [permissionKey] (see com.billtill.app.data.Permission) — otherwise a
 * simple "needs admin permission" message, so a cashier without this
 * permission can't reach the screen at all rather than seeing a
 * half-disabled one.
 */
@Composable
fun RequiresPermission(
    cartViewModel: CartViewModel,
    permissionKey: String,
    content: @Composable () -> Unit
) {
    if (cartViewModel.can(permissionKey)) {
        content()
    } else {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(
                    str(R.string.needs_admin),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    str(R.string.ask_admin),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * The "Require staff PIN" setting as live state: it changes the moment the
 * setting does — from the Settings switch, or from a backup restore.
 */
@Composable
fun rememberRequireStaffPin(): Boolean {
    val context = LocalContext.current.applicationContext
    var value by remember { mutableStateOf(SettingsPrefs.requireStaffPin(context)) }
    DisposableEffect(context) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            value = SettingsPrefs.requireStaffPin(context)
        }
        SettingsPrefs.registerChangeListener(context, listener)
        // In case it changed between the first read and registering.
        value = SettingsPrefs.requireStaffPin(context)
        onDispose { SettingsPrefs.unregisterChangeListener(context, listener) }
    }
    return value
}
