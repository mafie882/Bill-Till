package com.billtill.app.ui.settings

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.ChargeType
import com.billtill.app.data.PaymentCharge
import com.billtill.app.data.PaymentRate
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.StoredText
import com.billtill.app.i18n.str
import com.billtill.app.util.Money
import com.billtill.app.util.qtyText
import com.billtill.app.util.toAmountOrNull

/** The methods, besides the owner's bank names, that can carry a charge. */
private val chargedMethods = listOf("Bank transfer", "Card", "Mobile payment", "Other")

/** The owner's payment charges, one per bank name or method. Tap a row to set it. */
@Composable
internal fun PaymentChargesSection(banks: List<String>, refreshKey: Int) {
    val context = LocalContext.current
    var rates by remember(refreshKey) {
        mutableStateOf(PaymentCharge.decode(SettingsPrefs.paymentRates(context)))
    }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    fun rateOf(name: String) = rates.firstOrNull { it.name.equals(name, ignoreCase = true) }
    fun shown(name: String) = if (name in chargedMethods) StoredText.paymentMethod(name) else name

    Text(str(R.string.payment_charges), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(str(R.string.payment_charges_explain), style = MaterialTheme.typography.bodySmall)
    (banks + chargedMethods).distinct().forEach { name ->
        val rate = rateOf(name)
        Row(
            Modifier.fillMaxWidth().clickable { editing = name }.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(shown(name))
            Text(
                when {
                    rate == null -> str(R.string.no_charge)
                    rate.type == ChargeType.PERCENT -> "${rate.value.qtyText()}%"
                    else -> Money.format(rate.value)
                },
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    editing?.let { name ->
        val old = rateOf(name)
        var type by rememberSaveable(name) { mutableStateOf(old?.type ?: ChargeType.PERCENT) }
        var text by rememberSaveable(name) { mutableStateOf(old?.value?.qtyText() ?: "") }
        // Empty or 0 takes the charge off.
        val value = if (text.isBlank()) 0.0 else text.toAmountOrNull()
        val usable = value != null && value >= 0.0 && (type == ChargeType.FIXED || value <= 100.0)
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { editing = null },
            title = { Text(shown(name)) },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == ChargeType.PERCENT, onClick = { type = ChargeType.PERCENT }, label = { Text(str(R.string.percent)) })
                        FilterChip(selected = type == ChargeType.FIXED, onClick = { type = ChargeType.FIXED }, label = { Text(str(R.string.amount_fixed)) })
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { AdminIdle.touch(); text = it },
                        label = { Text(if (type == ChargeType.PERCENT) str(R.string.percent) else str(R.string.amount)) },
                        supportingText = { Text(str(R.string.charge_empty_for_none)) },
                        isError = !usable,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = usable, onClick = {
                    val rate = value?.takeIf { it > 0.0 }?.let { PaymentRate(name, type, it) }
                    rates = PaymentCharge.with(rates, name, rate)
                    SettingsPrefs.setPaymentRates(context, PaymentCharge.encode(rates))
                    editing = null
                }) { Text(str(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(str(R.string.cancel)) } }
        )
    }
}
