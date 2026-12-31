package com.billtill.app.ui.offers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.OfferRules
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Offer
import com.billtill.app.i18n.str
import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.util.trimZeros

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OffersScreen(onBack: () -> Unit) {
    val vm = appViewModel { app -> OffersViewModel(app.repository) }
    val offers by vm.offers.collectAsState()
    val products by vm.products.collectAsState()
    val categories by vm.categories.collectAsState()
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(SettingsPrefs.offersEnabled(context)) }
    /** The id of the offer being edited, 0 for a new one, null when none is. */
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Offer?>(null) }

    deleting?.let { offer ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_item_q, offer.name),
            message = str(R.string.delete_offer_explain),
            onDismiss = { deleting = null },
            onConfirm = { vm.delete(offer) }
        )
    }

    editing?.let { id ->
        val existing = offers.firstOrNull { it.id == id }
        if (id == 0L || existing != null) {
            OfferDialog(
                existing = existing,
                products = products.mapNotNull { p -> p.uid?.let { it to p.name } },
                categories = categories.map { it.id to it.name },
                onDismiss = { editing = null },
                onSave = { vm.save(it); editing = null }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.offers)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        SettingsPrefs.setOffersEnabled(context, it)
                    }
                )
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.apply_offers))
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { editing = 0L }, modifier = Modifier.fillMaxWidth()) {
                Text(str(R.string.new_offer))
            }
            Spacer(Modifier.height(8.dp))
            if (offers.isEmpty()) {
                Text(str(R.string.no_offers))
            } else {
                val now = System.currentTimeMillis()
                LazyColumn {
                    items(offers, key = { it.id }) { offer ->
                        val target =
                            if (offer.productUid != null) products.firstOrNull { it.uid == offer.productUid }?.name
                            else categories.firstOrNull { it.id == offer.categoryId }?.name
                        val amount =
                            if (offer.isPercent) str(R.string.offer_percent_off, offer.value.trimZeros())
                            else str(R.string.offer_amount_off, Money.format(offer.value))
                        val state = when {
                            !offer.isActive -> str(R.string.offer_off)
                            OfferRules.isRunning(offer, now) -> str(R.string.offer_running)
                            now < offer.startAt -> str(R.string.offer_not_started)
                            else -> str(R.string.offer_ended)
                        }
                        ListItem(
                            modifier = Modifier.clickable { editing = offer.id },
                            headlineContent = { Text(offer.name) },
                            supportingContent = {
                                Column {
                                    Text((target ?: str(R.string.offer_target_gone)) + " · " + amount)
                                    Text(DateFmt.day(offer.startAt) + " – " + DateFmt.day(offer.endAt) + " · " + state)
                                }
                            },
                            trailingContent = {
                                IconButton(onClick = { deleting = offer }) {
                                    Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfferDialog(
    existing: Offer?,
    /** Permanent id to name. */
    products: List<Pair<String, String>>,
    categories: List<Pair<Long, String>>,
    onDismiss: () -> Unit,
    onSave: (Offer) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var onCategory by rememberSaveable { mutableStateOf(existing?.categoryId != null) }
    var productUid by rememberSaveable { mutableStateOf(existing?.productUid) }
    var categoryId by rememberSaveable { mutableStateOf(existing?.categoryId) }
    var search by rememberSaveable { mutableStateOf("") }
    var isPercent by rememberSaveable { mutableStateOf(existing?.isPercent ?: true) }
    var valueText by rememberSaveable { mutableStateOf(existing?.value?.trimZeros() ?: "") }
    var startAt by rememberSaveable { mutableStateOf(existing?.startAt ?: DateFmt.startOfDay()) }
    var endAt by rememberSaveable {
        mutableStateOf(existing?.endAt ?: DateFmt.localDayEndFromUtc(DateFmt.utcDayFromLocal(System.currentTimeMillis())))
    }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var active by rememberSaveable { mutableStateOf(existing?.isActive ?: true) }

    val value = valueText.toAmountOrNull()
    val targetChosen = if (onCategory) categoryId != null else productUid != null
    val valid = name.isNotBlank() && targetChosen && value != null && value > 0.0 &&
        (!isPercent || value <= 100.0) && endAt >= startAt

    picking?.let { which ->
        val state = rememberDatePickerState(
            initialSelectedDateMillis = DateFmt.utcDayFromLocal(if (which == "start") startAt else endAt)
        )
        DatePickerDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        if (which == "start") startAt = DateFmt.localDayStartFromUtc(it)
                        else endAt = DateFmt.localDayEndFromUtc(it)
                    }
                    picking = null
                }) { Text(str(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(str(R.string.cancel)) } }
        ) {
            DatePicker(state = state)
        }
    }

    AlertDialog(
        modifier = Modifier.countsAsUse(),
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) str(R.string.new_offer) else str(R.string.edit_offer)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { AdminIdle.touch(); name = it },
                    label = { Text(str(R.string.offer_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    FilterChip(selected = !onCategory, onClick = { onCategory = false; search = "" }, label = { Text(str(R.string.offer_on_product)) })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = onCategory, onClick = { onCategory = true; search = "" }, label = { Text(str(R.string.offer_on_category)) })
                }
                val chosen =
                    if (onCategory) categories.firstOrNull { it.first == categoryId }?.second
                    else products.firstOrNull { it.first == productUid }?.second
                Text(str(R.string.offer_chosen, chosen ?: "—"))
                OutlinedTextField(
                    value = search,
                    onValueChange = { AdminIdle.touch(); search = it },
                    label = { Text(str(R.string.offer_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                // A supershop has thousands of products: only the first few matches are listed.
                if (onCategory) {
                    categories.filter { it.second.contains(search.trim(), ignoreCase = true) }.take(8).forEach { (id, label) ->
                        TextButton(onClick = { categoryId = id }) { Text(label) }
                    }
                } else if (search.isNotBlank()) {
                    products.filter { it.second.contains(search.trim(), ignoreCase = true) }.take(8).forEach { (uid, label) ->
                        TextButton(onClick = { productUid = uid; search = "" }) { Text(label) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    FilterChip(selected = isPercent, onClick = { isPercent = true }, label = { Text("%") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = !isPercent, onClick = { isPercent = false }, label = { Text(str(R.string.offer_per_unit, Money.symbol)) })
                }
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { AdminIdle.touch(); valueText = it },
                    label = { Text(str(R.string.offer_value)) },
                    isError = valueText.isNotBlank() && (value == null || value <= 0.0 || (isPercent && value > 100.0)),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { picking = "start" }, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.offer_from, DateFmt.day(startAt)))
                }
                OutlinedButton(onClick = { picking = "end" }, modifier = Modifier.fillMaxWidth()) {
                    Text(str(R.string.offer_until, DateFmt.day(endAt)))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.offer_on))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onSave(
                        Offer(
                            id = existing?.id ?: 0,
                            name = name.trim(),
                            productUid = productUid.takeIf { !onCategory },
                            categoryId = categoryId.takeIf { onCategory },
                            isPercent = isPercent,
                            value = value ?: return@TextButton,
                            startAt = startAt,
                            endAt = endAt,
                            isActive = active
                        )
                    )
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
