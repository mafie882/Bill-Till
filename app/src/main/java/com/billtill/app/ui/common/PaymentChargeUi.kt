package com.billtill.app.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.money
import com.billtill.app.i18n.str
import com.billtill.app.util.Money
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.util.trimZeros

/**
 * The charge on one payment: filled from the owner's rate ([automatic]), and can be
 * changed for this payment (0 waives it). [base] is the amount before the charge.
 */
@Composable
fun PaymentChargeField(
    name: String,
    automatic: Double,
    base: Double,
    charge: Double,
    typed: String,
    onTyped: (String) -> Unit
) {
    OutlinedTextField(
        value = typed,
        onValueChange = { if ('-' !in it) onTyped(it) },
        label = { Text(str(R.string.payment_charge_label, name)) },
        placeholder = { Text(automatic.trimZeros()) },
        supportingText = { Text(str(R.string.charge_from_rate, Money.format(automatic))) },
        isError = typed.isNotBlank() && typed.toAmountOrNull() == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    if (base > 0.0) {
        Text(str(R.string.customer_pays_by, name, Money.format(money(base + charge))), style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(12.dp))
}
