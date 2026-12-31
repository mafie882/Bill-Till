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
                prices = products.mapNotNull { p -> p.uid?.let { it to p.sellPrice } }.toMap(),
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
                        val minBill = offer.minBill
                        val target =
                            if (minBill != null) str(R.string.offer_whole_bill)
                            else if (offer.productUid != null) products.firstOrNull { it.uid == offer.productUid }?.name
                            else categories.firstOrNull { it.id == offer.categoryId }?.name
                        val buy = offer.buyQty
                        val free = offer.freeQty
                        val bundle = offer.bundlePrice
                        val amount =
                            if (minBill != null) str(
                                R.string.offer_spend,
                                Money.format(minBill),
                                if (offer.isPercent) str(R.string.offer_percent_off, offer.value.trimZeros())
                                else str(R.string.offer_taka_off, Money.format(offer.value))
                            )
                            else if (buy != null && free != null) str(R.string.offer_buy_get, buy.trimZeros(), free.trimZeros())
                            else if (buy != null && bundle != null) str(R.string.offer_bundle, buy.trimZeros(), Money.format(bundle))
                            else if (offer.isPercent) str(R.string.offer_percent_off, offer.value.trimZeros())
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

/** What the dialog is making; saved offers say it by which fields they fill. */
private enum class OfferKind { DISCOUNT, FREE, BUNDLE, BILL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfferDialog(
    existing: Offer?,
    /** Permanent id to name. */
    products: List<Pair<String, String>>,
    prices: Map<String, Double>,
    categories: List<Pair<Long, String>>,
    onDismiss: () -> Unit,
    onSave: (Offer) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var kind by rememberSaveable {
        mutableStateOf(
            when {
                existing?.minBill != null -> OfferKind.BILL
                existing?.freeQty != null -> OfferKind.FREE
                existing?.bundlePrice != null -> OfferKind.BUNDLE
                else -> OfferKind.DISCOUNT
            }
        )
    }
    var buyText by rememberSaveable { mutableStateOf(existing?.buyQty?.trimZeros() ?: "") }
    var freeText by rememberSaveable { mutableStateOf(existing?.freeQty?.trimZeros() ?: "") }
    var minText by rememberSaveable { mutableStateOf(existing?.minBill?.trimZeros() ?: "") }
    var bundleText by rememberSaveable { mutableStateOf(existing?.bundlePrice?.trimZeros() ?: "") }
    var onCategory by rememberSaveable { mutableStateOf(existing?.categoryId != null) }
    var productUid by rememberSaveable { mutableStateOf(existing?.productUid) }
    var categoryId by rememberSaveable { mutableStateOf(existing?.categoryId) }
    var search by rememberSaveable { mutableStateOf("") }
    var isPercent by rememberSaveable { mutableStateOf(existing?.isPercent ?: true) }
    var valueText by rememberSaveable { mutableStateOf(existing?.value?.takeIf { it > 0.0 }?.trimZeros() ?: "") }
    var startAt by rememberSaveable { mutableStateOf(existing?.startAt ?: DateFmt.startOfDay()) }
    var endAt by rememberSaveable {
        mutableStateOf(existing?.endAt ?: DateFmt.localDayEndFromUtc(DateFmt.utcDayFromLocal(System.currentTimeMillis())))
    }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var active by rememberSaveable { mutableStateOf(existing?.isActive ?: true) }

    val value = valueText.toAmountOrNull()
    val buy = buyText.toAmountOrNull()?.takeIf { it > 0.0 }
    val free = freeText.toAmountOrNull()?.takeIf { it > 0.0 }
    val bundle = bundleText.toAmountOrNull()?.takeIf { it > 0.0 }
    val minBill = minText.toAmountOrNull()?.takeIf { it > 0.0 }
    // A quantity offer counts one product: there is no mixing and matching.
    val category = onCategory && kind == OfferKind.DISCOUNT
    val targetChosen =
        kind == OfferKind.BILL || if (category) categoryId != null else productUid != null
    // A percentage stops at 100, and an amount off a bill at the amount to be spent.
    val valueFits = value != null && value > 0.0 &&
        if (isPercent) value <= 100.0 else kind != OfferKind.BILL || minBill == null || value <= minBill
    val amountsFilled = when (kind) {
        OfferKind.DISCOUNT -> valueFits
        OfferKind.BILL -> valueFits && minBill != null
        OfferKind.FREE -> buy != null && free != null
        OfferKind.BUNDLE -> buy != null && bundle != null
    }
    val valid = name.isNotBlank() && targetChosen && amountsFilled && endAt >= startAt

    @Composable
    fun NumberField(text: String, label: String, onChange: (String) -> Unit, isError: Boolean) {
        OutlinedTextField(
            value = text,
            onValueChange = { AdminIdle.touch(); onChange(it) },
            label = { Text(label) },
            isError = isError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }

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
                listOf(
                    OfferKind.DISCOUNT to R.string.offer_kind_discount,
                    OfferKind.FREE to R.string.offer_kind_free,
                    OfferKind.BUNDLE to R.string.offer_kind_bundle,
                    OfferKind.BILL to R.string.offer_kind_bill
                ).forEach { (option, label) ->
                    FilterChip(selected = kind == option, onClick = { kind = option; search = "" }, label = { Text(str(label)) })
                }
                if (kind == OfferKind.DISCOUNT) {
                    Row {
                        FilterChip(selected = !onCategory, onClick = { onCategory = false; search = "" }, label = { Text(str(R.string.offer_on_product)) })
                        Spacer(Modifier.width(8.dp))
                        FilterChip(selected = onCategory, onClick = { onCategory = true; search = "" }, label = { Text(str(R.string.offer_on_category)) })
                    }
                }
                if (kind != OfferKind.BILL) {
                    val chosen =
                        if (category) categories.firstOrNull { it.first == categoryId }?.second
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
                    if (category) {
                        categories.filter { it.second.contains(search.trim(), ignoreCase = true) }.take(8).forEach { (id, label) ->
                            TextButton(onClick = { categoryId = id }) { Text(label) }
                        }
                    } else if (search.isNotBlank()) {
                        products.filter { it.second.contains(search.trim(), ignoreCase = true) }.take(8).forEach { (uid, label) ->
                            TextButton(onClick = { productUid = uid; search = "" }) { Text(label) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                fun bad(text: String, parsed: Double?) = text.isNotBlank() && parsed == null
                when (kind) {
                    OfferKind.DISCOUNT -> {
                        Row {
                            FilterChip(selected = isPercent, onClick = { isPercent = true }, label = { Text("%") })
                            Spacer(Modifier.width(8.dp))
                            FilterChip(selected = !isPercent, onClick = { isPercent = false }, label = { Text(str(R.string.offer_per_unit, Money.symbol)) })
                        }
                        NumberField(valueText, str(R.string.offer_value), { valueText = it }, valueText.isNotBlank() && !valueFits)
                    }
                    OfferKind.BILL -> {
                        NumberField(minText, str(R.string.offer_min_bill, Money.symbol), { minText = it }, bad(minText, minBill))
                        Row {
                            FilterChip(selected = isPercent, onClick = { isPercent = true }, label = { Text("%") })
                            Spacer(Modifier.width(8.dp))
                            FilterChip(selected = !isPercent, onClick = { isPercent = false }, label = { Text(str(R.string.offer_taka_off, Money.symbol)) })
                        }
                        NumberField(valueText, str(R.string.offer_value), { valueText = it }, valueText.isNotBlank() && !valueFits)
                        Text(str(R.string.offer_bill_explain), style = MaterialTheme.typography.bodySmall)
                    }
                    OfferKind.FREE -> {
                        NumberField(buyText, str(R.string.offer_buy_qty), { buyText = it }, bad(buyText, buy))
                        NumberField(freeText, str(R.string.offer_free_qty), { freeText = it }, bad(freeText, free))
                        Text(str(R.string.offer_free_explain), style = MaterialTheme.typography.bodySmall)
                    }
                    OfferKind.BUNDLE -> {
                        NumberField(buyText, str(R.string.offer_bundle_qty), { buyText = it }, bad(buyText, buy))
                        NumberField(bundleText, str(R.string.offer_bundle_price, Money.symbol), { bundleText = it }, bad(bundleText, bundle))
                        val unit = products.firstOrNull { it.first == productUid }?.let { prices[it.first] }
                        if (unit != null && buy != null && bundle != null && bundle >= buy * unit) {
                            Text(
                                str(R.string.offer_bundle_no_saving, Money.format(buy * unit)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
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
                            productUid = productUid.takeIf { !category && kind != OfferKind.BILL },
                            categoryId = categoryId.takeIf { category },
                            isPercent = (kind == OfferKind.DISCOUNT || kind == OfferKind.BILL) && isPercent,
                            value = if (kind == OfferKind.DISCOUNT || kind == OfferKind.BILL) value ?: return@TextButton else 0.0,
                            startAt = startAt,
                            endAt = endAt,
                            isActive = active,
                            buyQty = buy.takeIf { kind == OfferKind.FREE || kind == OfferKind.BUNDLE },
                            freeQty = free.takeIf { kind == OfferKind.FREE },
                            bundlePrice = bundle.takeIf { kind == OfferKind.BUNDLE },
                            minBill = minBill.takeIf { kind == OfferKind.BILL }
                        )
                    )
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
