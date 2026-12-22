package com.openpos.app.ui.quote

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openpos.app.R
import com.openpos.app.data.Ask
import com.openpos.app.data.LengthUnit
import com.openpos.app.data.Measure
import com.openpos.app.data.Priced
import com.openpos.app.data.Shape
import com.openpos.app.data.SpecCodec
import com.openpos.app.data.answer
import com.openpos.app.data.entity.Product
import com.openpos.app.data.lengthUnitOf
import com.openpos.app.data.parseLengthMm
import com.openpos.app.data.parseSizes
import com.openpos.app.data.ratesFor
import com.openpos.app.i18n.str
import com.openpos.app.ui.cart.CartViewModel
import com.openpos.app.ui.products.ProductViewModel
import com.openpos.app.util.SearchUtil
import com.openpos.app.util.latinDigits
import com.openpos.app.util.toAmountOrNull

/** What the customer gave. */
private enum class By(val label: Int) {
    PIECES(R.string.by_pieces),
    LENGTH(R.string.by_length),
    WEIGHT(R.string.by_weight),
    AREA(R.string.by_area),
    MONEY(R.string.by_money),
    UNITS(R.string.quantity)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteCalculatorScreen(
    cartViewModel: CartViewModel,
    onBack: () -> Unit,
    onOpenCart: () -> Unit
) {
    val vm = com.openpos.app.ui.common.appViewModel { app -> ProductViewModel(app.repository) }
    val products by vm.products.collectAsState()
    var productId by rememberSaveable { mutableStateOf<Long?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val product = products.firstOrNull { it.id == productId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.quote_calculator)) },
                navigationIcon = {
                    IconButton(onClick = { if (product != null) productId = null else onBack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (product == null) {
                OutlinedTextField(
                    query, { query = it }, placeholder = { Text(str(R.string.search_product)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                val found = products.filter { SearchUtil.matches(query, listOf(it.name, it.sku)) }
                if (found.isEmpty()) Text(str(R.string.no_products_match))
                found.forEach { p ->
                    Text(
                        p.name,
                        Modifier.fillMaxWidth().clickable { productId = p.id }.padding(vertical = 10.dp)
                    )
                    HorizontalDivider()
                }
            } else {
                // A new product starts with empty fields.
                key(product.id) {
                    Calculator(product, cartViewModel, onOpenCart, onChangeProduct = { productId = null })
                }
            }
        }
    }
}

@Composable
private fun Calculator(
    product: Product,
    cartViewModel: CartViewModel,
    onOpenCart: () -> Unit,
    onChangeProduct: () -> Unit
) {
    val context = LocalContext.current
    val spec = SpecCodec.decode(product.specJson)
    val item = Priced(spec, product.unit, product.sellPrice, product.taxPercent)
    val wide = spec?.shapeValue == Shape.SHEET || spec?.shapeValue == Shape.FLAT

    var widthText by rememberSaveable(product.id) { mutableStateOf("") }
    var lengthText by rememberSaveable(product.id) { mutableStateOf("") }
    var widthUnitName by rememberSaveable(product.id) { mutableStateOf(spec?.widthUnit ?: LengthUnit.FT.name) }
    var lengthUnitName by rememberSaveable(product.id) { mutableStateOf(spec?.lengthUnit ?: LengthUnit.FT.name) }
    var byName by rememberSaveable(product.id) { mutableStateOf("") }
    var amountText by rememberSaveable(product.id) { mutableStateOf("") }
    var askUnitName by rememberSaveable(product.id) { mutableStateOf(LengthUnit.FT.name) }
    var tons by rememberSaveable(product.id) { mutableStateOf(false) }
    var squareMetres by rememberSaveable(product.id) { mutableStateOf(false) }

    val widthIn = lengthUnitOf(widthUnitName)
    val lengthIn = lengthUnitOf(lengthUnitName)
    val widthMm = if (wide) parseLengthMm(widthText.latinDigits(), widthIn) else null
    val lengthMm = parseLengthMm(lengthText.latinDigits(), lengthIn)
    val badSize = (wide && widthText.isNotBlank() && widthMm == null) ||
        (lengthText.isNotBlank() && lengthMm == null)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(product.name, style = MaterialTheme.typography.titleLarge)
            Text(sizeText(spec, null, null), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onChangeProduct) { Text(str(R.string.change_product)) }
    }
    if (spec == null) Text(str(R.string.no_weight_details), style = MaterialTheme.typography.bodySmall)

    // The customer's own size; left empty, the product's standard size is used.
    if (spec != null) {
        val sizes = if (spec.shapeValue == Shape.SHEET) parseSizes(spec.sizes) else emptyList()
        if (sizes.isNotEmpty()) {
            Choices(sizes, null, { "${it.label} ft" }) { size ->
                lengthUnitName = LengthUnit.FT.name
                widthUnitName = LengthUnit.FT.name
                lengthText = (size.lengthMm / LengthUnit.FT.mm).qtyShort()
                widthText = (size.widthMm / LengthUnit.FT.mm).qtyShort()
            }
        }
        Text(str(R.string.customer_size), style = MaterialTheme.typography.labelLarge)
        Choices(LengthUnit.values().toList(), lengthIn, { it.label }) {
            lengthUnitName = it.name
        }
        SizeField(
            lengthText, "${str(R.string.piece_length)} (${lengthIn.label})",
            { lengthText = it }, Modifier.fillMaxWidth()
        )
        if (wide) {
            Choices(LengthUnit.values().toList(), widthIn, { it.label }) { widthUnitName = it.name }
            SizeField(
                widthText, "${str(R.string.width)} (${widthIn.label})",
                { widthText = it }, Modifier.fillMaxWidth()
            )
        }
    }
    if (badSize) {
        Text(str(R.string.bad_size), color = MaterialTheme.colorScheme.error)
        return
    }

    val rates = ratesFor(spec, item.measure, widthMm, lengthMm)
    val options = By.values().filter {
        when (it) {
            By.PIECES -> Measure.PIECE in rates.measures
            By.LENGTH -> Measure.METRE in rates.measures
            By.WEIGHT -> Measure.KG in rates.measures
            By.AREA -> Measure.SQFT in rates.measures
            By.MONEY -> item.price > 0
            By.UNITS -> item.measure == Measure.OTHER || item.measure !in rates.measures
        }
    }
    val askBy = options.firstOrNull { it.name == byName } ?: options.firstOrNull()

    Text(str(R.string.customer_asks_by), style = MaterialTheme.typography.labelLarge)
    Choices(options, askBy, { str(it.label) }) {
        if (it.name != byName) amountText = ""
        byName = it.name
    }
    if (askBy == By.LENGTH) {
        Choices(LengthUnit.values().toList(), lengthUnitOf(askUnitName), { it.label }) { askUnitName = it.name }
    }
    if (askBy == By.WEIGHT) Choices(listOf(false, true), tons, { if (it) "ton" else "kg" }) { tons = it }
    if (askBy == By.AREA) Choices(listOf(false, true), squareMetres, { if (it) "sqm" else "sqft" }) { squareMetres = it }

    val label = when (askBy) {
        By.PIECES -> str(R.string.how_many_pieces)
        By.LENGTH -> "${str(R.string.by_length)} (${lengthUnitOf(askUnitName).label})"
        By.WEIGHT -> "${str(R.string.by_weight)} (${if (tons) "ton" else "kg"})"
        By.AREA -> "${str(R.string.by_area)} (${if (squareMetres) "sqm" else "sqft"})"
        By.MONEY -> str(R.string.by_money)
        By.UNITS, null -> str(R.string.quantity_unit, product.unit)
    }
    if (askBy == By.LENGTH) {
        SizeField(amountText, label, { amountText = it }, Modifier.fillMaxWidth())
    } else {
        NumberField(amountText, label, { amountText = it }, Modifier.fillMaxWidth())
    }

    val number = amountText.trim().toAmountOrNull()
    val ask: Ask? = when (askBy) {
        By.PIECES -> number?.let { Ask.Quantity(it, Measure.PIECE) }
        By.LENGTH -> parseLengthMm(amountText.latinDigits(), lengthUnitOf(askUnitName))
            ?.let { Ask.Quantity(it / 1000, Measure.METRE) }
        By.WEIGHT -> number?.let { Ask.Quantity(it, if (tons) Measure.TON else Measure.KG) }
        By.AREA -> number?.let { Ask.Quantity(it, if (squareMetres) Measure.SQM else Measure.SQFT) }
        By.MONEY -> number?.let { Ask.Money(it) }
        By.UNITS -> number?.let { Ask.Quantity(it, item.measure) }
        null -> null
    }
    val result = ask?.let { answer(item, it, widthMm, lengthMm) }
    val budget = (ask as? Ask.Money)?.amount
    val screen = Words(forCustomer = false)

    val answers = result?.let { answerLines(item, it, budget, screen) }.orEmpty()
    if (answers.isNotEmpty()) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                answers.forEach { Text(it, fontWeight = FontWeight.Medium) }
                if (result?.proRata == true) {
                    Text(str(R.string.price_in_proportion), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    val quantity = result?.billQty?.takeIf { it > 0 }
    if (result != null && quantity != null && item.price > 0) {
        fun add(asQuotation: Boolean) {
            if (cartViewModel.exchange != null) {
                Toast.makeText(context, str(R.string.finish_exchange_first), Toast.LENGTH_SHORT).show()
                return
            }
            if (asQuotation) cartViewModel.isQuotationMode = true
            val note = lineNote(sizeText(spec, widthMm, lengthMm), askBy == By.PIECES, result)
            cartViewModel.addMeasured(product, quantity, note)
            Toast.makeText(context, str(R.string.added_product, product.name), Toast.LENGTH_SHORT).show()
        }
        // A sale in progress isn't turned into a quotation by accident.
        val empty = cartViewModel.lines.value.isEmpty()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (empty || cartViewModel.isQuotationMode) {
                Button(onClick = { add(true) }) { Text(str(R.string.add_to_quotation)) }
            }
            if (empty || !cartViewModel.isQuotationMode) {
                OutlinedButton(onClick = { add(false) }) { Text(str(R.string.add_to_cart)) }
            }
        }
    }
    if (cartViewModel.lines.value.isNotEmpty()) {
        TextButton(onClick = onOpenCart) {
            Text(str(if (cartViewModel.isQuotationMode) R.string.open_quotation else R.string.open_cart))
        }
    }

    val facts = factLines(item, widthMm, lengthMm, screen)
    val sizeList = sizeLines(item, screen)
    Text(str(R.string.about_this_product), style = MaterialTheme.typography.titleMedium)
    facts.forEach { Text(it) }
    if (sizeList.isNotEmpty()) {
        Text(str(R.string.sheet_sizes), style = MaterialTheme.typography.titleMedium)
        sizeList.forEach { Text(it) }
    }

    OutlinedButton(onClick = {
        val customer = Words(forCustomer = true)
        val text = buildList {
            add(product.name)
            sizeText(spec, widthMm, lengthMm).let { if (it.isNotBlank()) add(it) }
            if (result != null && answers.isNotEmpty()) {
                addAll(answerLines(item, result, budget, customer))
            } else {
                addAll(factLines(item, widthMm, lengthMm, customer))
                addAll(sizeLines(item, customer))
            }
        }.joinToString("\n")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, str(R.string.share)))
    }) {
        Icon(Icons.Default.Share, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(str(R.string.share))
    }
}
