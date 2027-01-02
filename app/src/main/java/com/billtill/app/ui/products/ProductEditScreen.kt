package com.billtill.app.ui.products

import com.billtill.app.util.qtyText
import com.billtill.app.util.latinDigits
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import com.billtill.app.data.entity.Product
import com.billtill.app.data.repository.MAX_PRODUCT_COPIES
import com.billtill.app.data.SpecForm
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.ui.common.LocalProductImage
import com.billtill.app.util.ImageStore
import com.billtill.app.util.rememberBarcodeScanner
import kotlinx.coroutines.launch
import java.io.File

/** Common units of measurement; a product can also use a custom one typed in below. */
val commonUnits = listOf("pcs", "kg", "g", "l", "ml", "box", "dozen", "pack", "m", "ft", "sqft", "sheet")

/** The Activity behind a Compose [Context], which may be wrapped (null if there is none). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductEditScreen(
    productId: Long,
    onDone: () -> Unit,
    /** May give a new product its opening stock, and copy stock to duplicates. */
    canAddStock: Boolean,
    /** May change the stock count of a saved product. */
    canCorrectStock: Boolean,
    /** Opens another product's edit screen in place of this one (used after making a single copy). */
    onOpenProduct: (Long) -> Unit = {}
) {
    val vm = com.billtill.app.ui.common.appViewModel { app -> ProductViewModel(app.repository) }
    val categories by vm.categories.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // The activity restarts when the phone is turned (and a cheap phone can kill the
    // whole app while the gallery or camera is open), so what the person typed is
    // rememberSaveable. Two things stay plain `remember` on purpose: `existing` (a
    // Product can't go in a Bundle; it is read again from productId below), and
    // `saving` (a Save in flight finishes on the old screen, so a restored `true`
    // would never clear). `loaded` also stays plain: the form waits for that re-read.
    var loaded by remember { mutableStateOf(productId == 0L) }
    // True once the fields hold the saved product's values or what was typed over
    // them. A restored screen must not fill them from the database a second time.
    var formFilled by rememberSaveable(productId) { mutableStateOf(false) }
    // The stock count the form was filled with: "did the person change it?" is asked
    // against this, not against `existing`, which a restore reads again from the
    // database (a count changed meanwhile would otherwise be overwritten by the old text).
    var filledStock by rememberSaveable(productId) { mutableStateOf<Double?>(null) }
    var imageUri by rememberSaveable { mutableStateOf<String?>(null) }
    // The photo file the saved product points at. It stays on disk until a
    // different one has been saved.
    var savedImage by rememberSaveable { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val picked = uri?.let { ImageStore.copyToInternal(context, it) }
        if (picked != null) {
            if (imageUri != savedImage) ImageStore.delete(imageUri)
            imageUri = picked
        }
    }
    val activity = context.findActivity()
    // Leaving without saving: a newly picked photo belongs to no product.
    DisposableEffect(Unit) {
        onDispose {
            // Turning the phone disposes this screen too, but it comes back with the
            // same picked photo from its saved state, so the file has to stay.
            val rotating = activity?.isChangingConfigurations == true
            if (!rotating && imageUri != savedImage) ImageStore.delete(imageUri)
        }
    }
    // A restored photo whose file is gone (the system can destroy the screen without
    // a rotation) must never be saved: fall back to the saved one.
    LaunchedEffect(Unit) {
        val picked = imageUri
        if (picked != null && picked != savedImage && !File(picked).exists()) imageUri = savedImage
    }
    var name by rememberSaveable { mutableStateOf("") }
    var sku by rememberSaveable { mutableStateOf("") }
    var barcode by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    // The numbers a blank SKU or barcode will be given, shown before saving.
    var autoSku by remember { mutableStateOf("") }
    var autoBarcode by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        autoSku = vm.suggestedSku()
        if (autoBarcode.isEmpty()) autoBarcode = vm.suggestedBarcode()
    }
    var sellPrice by rememberSaveable { mutableStateOf("") }
    var costPrice by rememberSaveable { mutableStateOf("") }
    var taxPercent by rememberSaveable { mutableStateOf("0") }
    var stockQty by rememberSaveable { mutableStateOf("0") }
    var lowStockThreshold by rememberSaveable { mutableStateOf("5") }
    var trackStock by rememberSaveable { mutableStateOf(true) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var unit by rememberSaveable { mutableStateOf("pcs") }
    var existing by remember { mutableStateOf<Product?>(null) }
    // The weight and size fields as typed (SpecForm), kept like the others.
    var specText by rememberSaveable { mutableStateOf("") }
    var showDuplicateDialog by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // Why the last press of Save didn't save.
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val stockEditable = if (productId == 0L) canAddStock else canCorrectStock

    if (confirmDelete) {
        existing?.let { product ->
            ConfirmDeleteDialog(
                title = str(R.string.delete_item_q, product.name),
                message = str(R.string.delete_product_explain),
                onDismiss = { confirmDelete = false },
                onConfirm = {
                    vm.deleteProduct(product)
                    onDone()
                }
            )
        }
    }

    if (showDuplicateDialog) {
        existing?.let { source ->
            DuplicateProductDialog(
                productName = source.name,
                canCopyStock = canAddStock,
                onDismiss = { showDuplicateDialog = false },
                onConfirm = { copies, copyStock ->
                    showDuplicateDialog = false
                    vm.duplicateProduct(
                        source = source,
                        copies = copies,
                        copyStock = copyStock,
                        copyImage = { path -> ImageStore.duplicate(context, path) }
                    ) { newIds ->
                        if (newIds.size == 1) {
                            Toast.makeText(context, str(R.string.copy_created), Toast.LENGTH_SHORT).show()
                            onOpenProduct(newIds.first())
                        } else {
                            Toast.makeText(context, str(R.string.copies_created, newIds.size), Toast.LENGTH_SHORT).show()
                            onDone()
                        }
                    }
                }
            )
        }
    }

    LaunchedEffect(productId) {
        if (productId != 0L) {
            val p = vm.getProduct(productId)
            if (p != null) {
                existing = p
                // After a restore the fields already hold what was typed (and the
                // picked photo): only `existing` is read again.
                if (!formFilled) {
                    name = p.name
                    sku = p.sku ?: ""
                    barcode = p.barcode ?: ""
                    nickname = p.nickname ?: ""
                    sellPrice = p.sellPrice.qtyText()
                    costPrice = p.costPrice.qtyText()
                    taxPercent = p.taxPercent.qtyText()
                    stockQty = p.stockQty.qtyText()
                    lowStockThreshold = p.lowStockThreshold.qtyText()
                    trackStock = p.trackStock
                    categoryId = p.categoryId
                    imageUri = p.imageUri
                    savedImage = p.imageUri
                    unit = p.unit
                    specText = SpecForm.of(p.specJson).encode()
                    filledStock = p.stockQty
                    formFilled = true
                }
            }
            loaded = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (productId == 0L) str(R.string.new_product) else str(R.string.edit_product)) },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back))
                    }
                },
                actions = {
                    if (existing != null) {
                        // Favourite: applies at once (like Duplicate and Delete), not on
                        // Save. It lives here and not on the Sell tiles, where it got
                        // tapped by accident. Saving keeps the star (PosRepository.saveProduct).
                        val starred = existing?.isFavorite == true
                        IconButton(onClick = {
                            existing?.let { product ->
                                vm.setFavorite(product, !starred)
                                existing = product.copy(isFavorite = !starred)
                            }
                        }) {
                            Icon(
                                imageVector = if (starred) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = str(if (starred) R.string.remove_favourite else R.string.add_favourite),
                                tint = if (starred) Color(0xFFF5A623) else LocalContentColor.current
                            )
                        }
                        IconButton(onClick = { showDuplicateDialog = true }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = str(R.string.duplicate_product))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (!loaded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = androidx.compose.ui.Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                LocalProductImage(imageUri, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier
                        .align(androidx.compose.ui.Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(4.dp)
                ) {
                    Icon(
                        Icons.Default.PhotoCamera,
                        contentDescription = str(R.string.change_photo),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(name, { name = it }, label = { Text(str(R.string.product_name)) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                nickname, { nickname = it }, label = { Text(str(R.string.nickname)) },
                supportingText = { Text(str(R.string.nickname_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            val scanForBarcode = rememberBarcodeScanner { code ->
                if (code != null) barcode = code
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    sku, { sku = it }, label = { Text(str(R.string.sku)) },
                    supportingText = { if (sku.isBlank()) Text(str(R.string.blank_gets_number, autoSku)) },
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    barcode, { barcode = it }, label = { Text(str(R.string.barcode)) },
                    supportingText = { if (barcode.isBlank()) Text(str(R.string.blank_gets_number, autoBarcode)) },
                    trailingIcon = {
                        IconButton(onClick = scanForBarcode) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = str(R.string.scan_barcode))
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    sellPrice, { sellPrice = it }, label = { Text(str(R.string.sell_price)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    costPrice, { costPrice = it }, label = { Text(str(R.string.cost_price)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))

            Text(str(R.string.unit_of_measure), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(commonUnits) { u ->
                    FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                unit, { unit = it }, label = { Text(str(R.string.custom_unit)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            SpecEditor(SpecForm.decode(specText)) { specText = it.encode() }
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                taxPercent, { taxPercent = it }, label = { Text(str(R.string.tax_percent)) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Switch(checked = trackStock, onCheckedChange = { trackStock = it })
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.track_stock))
            }

            if (trackStock) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        stockQty, { stockQty = it }, label = { Text(str(R.string.stock_on_hand)) },
                        enabled = stockEditable,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        lowStockThreshold, { lowStockThreshold = it }, label = { Text(str(R.string.low_stock_alert_at)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!stockEditable) {
                    Text(str(R.string.stock_locked_hint), style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(str(R.string.category), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = categoryId == null, onClick = { categoryId = null }, label = { Text(str(R.string.none)) })
                }
                items(categories) { cat ->
                    FilterChip(selected = categoryId == cat.id, onClick = { categoryId = cat.id }, label = { Text(cat.name) })
                }
            }

            Spacer(Modifier.height(24.dp))
            problem?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
            }
            Button(
                enabled = !saving,
                onClick = {
                    problem = productFormProblem(
                        name = name,
                        sellPrice = sellPrice,
                        costPrice = costPrice,
                        taxPercent = taxPercent,
                        // An untouched count isn't checked: overselling can leave it below zero.
                        stockQty = if (trackStock && stockEditable && stockQty != filledStock?.qtyText()) stockQty else "",
                        lowStockThreshold = if (trackStock) lowStockThreshold else ""
                    )
                    val specForm = SpecForm.decode(specText)
                    if (problem == null && !specForm.valid) problem = str(R.string.weight_fields_wrong)
                    if (problem != null) return@Button
                    // Null leaves the saved count alone, so saving a price can't
                    // undo a sale or a count made since this screen opened.
                    val typedStock = stockQty.toAmountOrNull()
                    val newStock = if (!trackStock || !stockEditable || stockQty == filledStock?.qtyText()) null else typedStock
                    val product = Product(
                        id = productId,
                        name = name.trim(),
                        sku = sku.trim().ifBlank { null },
                        barcode = barcode.trim().ifBlank { autoBarcode.ifBlank { null } },
                        categoryId = categoryId,
                        sellPrice = sellPrice.toAmountOrNull() ?: 0.0,
                        costPrice = costPrice.toAmountOrNull() ?: 0.0,
                        taxPercent = taxPercent.toAmountOrNull() ?: 0.0,
                        stockQty = existing?.stockQty ?: 0.0,
                        trackStock = trackStock,
                        lowStockThreshold = lowStockThreshold.toAmountOrNull() ?: 5.0,
                        isActive = true,
                        imageUri = imageUri,
                        unit = unit.trim().ifBlank { "pcs" },
                        specJson = specForm.toJson(),
                        nickname = nickname.trim().ifBlank { null }
                    )
                    val replaced = savedImage
                    savedImage = product.imageUri
                    saving = true
                    vm.saveProduct(
                        product = product,
                        newStock = newStock,
                        checkBarcode = product.barcode != existing?.barcode,
                        onProblem = {
                            savedImage = replaced
                            saving = false
                            problem = it
                        }
                    ) {
                        if (replaced != product.imageUri) ImageStore.delete(replaced)
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(str(R.string.save_product))
            }
        }
    }
}

@Composable
private fun DuplicateProductDialog(
    productName: String,
    canCopyStock: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (copies: Int, copyStock: Boolean) -> Unit
) {
    var countText by rememberSaveable { mutableStateOf("1") }
    var copyStock by rememberSaveable { mutableStateOf(false) }
    val count = countText.toIntOrNull()
    val valid = count != null && count in 1..MAX_PRODUCT_COPIES

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.duplicate_product)) },
        text = {
            Column {
                Text(
                    str(R.string.duplicate_explain, productName),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = countText,
                    onValueChange = { text -> countText = text.latinDigits().filter { c -> c.isDigit() }.take(3) },
                    label = { Text(str(R.string.number_of_copies, MAX_PRODUCT_COPIES)) },
                    isError = countText.isNotEmpty() && !valid,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(checked = copyStock, onCheckedChange = { copyStock = it }, enabled = canCopyStock)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.also_copy_stock))
                }
                if (!canCopyStock) {
                    Text(str(R.string.stock_locked_hint), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    str(R.string.copies_from_saved),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { if (count != null) onConfirm(count, copyStock) }
            ) { Text(str(R.string.create_copies)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
