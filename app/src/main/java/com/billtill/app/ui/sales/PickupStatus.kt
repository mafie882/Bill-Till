package com.billtill.app.ui.sales

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.PickupState
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.pickupStateOf
import com.billtill.app.i18n.str
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money

internal val Sale.pickupState: PickupState get() = pickupStateOf(pickupPending, pickedUpAt, isVoided)

/** "Still in the shop" or "received on ...", in words; null when nothing was recorded. */
internal fun pickupLine(sale: Sale): String? = when (sale.pickupState) {
    PickupState.NOT_TRACKED -> null
    PickupState.WAITING -> str(R.string.goods_still_here)
    PickupState.RECEIVED -> str(R.string.goods_received_on, DateFmt.full(sale.pickedUpAt ?: 0L))
}

/**
 * The top of a bill on screen (never printed): whether the goods are still
 * here, with the button that records the customer receiving them.
 */
@Composable
internal fun PickupCard(
    sale: Sale,
    vm: SalesViewModel,
    staffName: String?,
    /** Taking a record back needs the same permission as voiding a bill. */
    canCorrect: Boolean,
    onChanged: () -> Unit
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    var correcting by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    val state = sale.pickupState
    val line = pickupLine(sale) ?: return

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (state == PickupState.WAITING) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(line, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            sale.pickedUpBy?.let { Text(str(R.string.handed_over_by, it)) }
            sale.pickupNote?.let { Text(it) }
            if (state == PickupState.WAITING) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.confirm_received))
                }
            }
            if (canCorrect) {
                TextButton(onClick = { correcting = true }) { Text(str(R.string.marked_by_mistake)) }
            }
        }
    }

    if (confirming && state == PickupState.WAITING) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(str(R.string.confirm_received_q)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sale.invoiceNo)
                    if (sale.dueAmount > 0) {
                        Text(
                            str(R.string.due_amount_label, Money.format(sale.dueAmount)),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(note, { note = it }, label = { Text(str(R.string.collected_by_optional)) })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    vm.confirmPickup(sale.id, staffName, note, onChanged)
                }) { Text(str(R.string.confirm_received)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(str(R.string.cancel)) } }
        )
    }

    if (correcting) {
        AlertDialog(
            onDismissRequest = { correcting = false },
            title = { Text(str(R.string.marked_by_mistake)) },
            text = {
                Text(
                    str(if (state == PickupState.RECEIVED) R.string.undo_received_explain else R.string.undo_left_explain)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    correcting = false
                    if (state == PickupState.RECEIVED) vm.undoPickup(sale.id, onChanged)
                    else vm.unmarkLeftInShop(sale.id, onChanged)
                }) { Text(str(R.string.undo_mark)) }
            },
            dismissButton = { TextButton(onClick = { correcting = false }) { Text(str(R.string.cancel)) } }
        )
    }
}
