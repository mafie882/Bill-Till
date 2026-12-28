package com.billtill.app.ui.sales

import com.billtill.app.data.money
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.repository.PosRepository.VoidResult
import com.billtill.app.i18n.str
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money

private fun voidMessage(result: VoidResult): String = str(
    when (result) {
        VoidResult.VOIDED -> R.string.void_done
        VoidResult.ALREADY_VOIDED -> R.string.void_already
        VoidResult.HAS_RETURNS -> R.string.void_has_returns
        VoidResult.PAID_WITH_EXCHANGE -> R.string.void_has_exchange
        VoidResult.ADVANCE_GIVEN_BACK -> R.string.void_advance_given_back
        VoidResult.NOT_FOUND -> R.string.void_not_found
    }
)

/** Across the top of a voided bill on screen: when it was voided, by whom and why. */
@Composable
internal fun VoidedBanner(sale: Sale) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(str(R.string.void_banner), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val details = listOfNotNull(
                sale.voidedAt?.let { DateFmt.full(it) },
                sale.voidedBy?.takeIf { it.isNotBlank() },
                sale.voidReason?.takeIf { it.isNotBlank() }
            )
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            Text(str(R.string.void_banner_explain), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Asks for the reason and voids [sale], or says why this bill can't be voided. */
@Composable
internal fun VoidSaleDialog(
    sale: Sale,
    items: List<SaleItem>,
    vm: SalesViewModel,
    voidedBy: String?,
    onDismiss: () -> Unit,
    onVoided: () -> Unit
) {
    val context = LocalContext.current
    var checked by remember { mutableStateOf(false) }
    var blocker by remember { mutableStateOf<VoidResult?>(null) }
    // Payment charges taken with later due payments; they are on top of what the bill counts as paid.
    var laterCharges by remember { mutableStateOf(0.0) }
    var giveCharge by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(sale.id) {
        laterCharges = money(vm.getDuePayments(sale.id).sumOf { it.charge ?: 0.0 })
        blocker = vm.voidBlocker(sale)
        checked = true
    }
    if (!checked) return

    val blocked = blocker
    if (blocked != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(str(R.string.void_cant_title)) },
            text = { Text(voidMessage(blocked)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.close)) } }
        )
        return
    }

    var reason by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    // Everything kept for this bill, later due payments included.
    // An advance it used isn't handed back: it is held on the order again.
    val advance = sale.advanceCredit ?: 0.0
    val giveBack = (sale.amountPaid - sale.changeDue - advance).coerceAtLeast(0.0)
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(str(R.string.void_title, sale.invoiceNo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(str(R.string.void_explain))
                Spacer(Modifier.height(8.dp))
                if (laterCharges > 0.009) {
                    Text(str(R.string.void_charge_question, Money.format(laterCharges)), fontWeight = FontWeight.Bold)
                    listOf(
                        true to str(R.string.void_charge_give, Money.format(money(giveBack + laterCharges))),
                        false to str(R.string.void_charge_keep, Money.format(giveBack))
                    ).forEach { (value, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = giveCharge == value, onClick = { giveCharge = value }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = giveCharge == value, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label, Modifier.padding(vertical = 8.dp))
                        }
                    }
                } else {
                    Text(
                        if (giveBack > 0.009) str(R.string.void_give_back, Money.format(giveBack))
                        else str(R.string.void_nothing_to_give),
                        fontWeight = FontWeight.Bold
                    )
                }
                if (advance > 0.009) {
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.void_advance_note, Money.format(advance), sale.advanceOrderNo.orEmpty()))
                }
                if (items.any { !it.sourcedFromShop.isNullOrBlank() }) {
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.void_sourced_note), style = MaterialTheme.typography.bodySmall)
                }
                if (ShopIdentity.mode(context) == ShopMode.OUTLET) {
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.void_outlet_note), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(str(R.string.void_reason)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason.isNotBlank() && !saving && (laterCharges <= 0.009 || giveCharge != null),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                onClick = {
                    saving = true
                    vm.voidSale(sale.id, reason, voidedBy) { result ->
                        Toast.makeText(context, voidMessage(result), Toast.LENGTH_LONG).show()
                        onVoided()
                    }
                }
            ) { Text(str(R.string.void_confirm)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
