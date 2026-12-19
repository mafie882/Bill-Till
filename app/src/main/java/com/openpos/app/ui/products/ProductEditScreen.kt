package com.openpos.app.ui.products

import com.openpos.app.util.latinDigits
import com.openpos.app.util.toAmountOrNull
import com.openpos.app.R
import com.openpos.app.i18n.str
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.openpos.app.data.entity.Product
import com.openpos.app.data.repository.MAX_PRODUCT_COPIES
import com.openpos.app.ui.common.ConfirmDeleteDialog
import com.openpos.app.ui.common.LocalProductImage
import com.openpos.app.util.ImageStore
import com.openpos.app.util.rememberBarcodeScanner
import kotlinx.coroutines.launch

/** Common units of measurement; a product can also use a custom one typed in below. */
val commonUnits = listOf("pcs", "kg", "g", "l", "ml", "box", "dozen", "pack", "m", "ft")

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
    val vm = com.openpos.app.ui.common.appViewModel { app -> ProductViewModel(app.repository) }
    val categories by vm.categories.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var loaded by remember { mutableStateOf(productId == 0L) }
    var imageUri by remember { mutableStateOf<String?>(null) }
    // The photo file the saved product points at. It stays on disk until a
    // different one has been saved.
    var savedImage by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val picked = uri?.let { ImageStore.copyToInternal(context, it) }
        if (picked != null) {
            if (imageUri != savedImage) ImageStore.delete(imageUri)
            imageUri = picked
        }
    }
    // Leaving without saving: a newly picked photo belongs to no product.
    DisposableEffect(Unit) {
        onDispose { if (imageUri != savedImage) ImageStore.delete(imageUri) }
    }
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var barcode by remember { mutableStateOf("") }
    var sellPrice by remember { mutableStateOf("") }
    var costPrice by remember { mutableStateOf("") }
    var taxPercent by remember { mutableStateOf("0") }
    var stockQty by remember { mutableStateOf("0") }
    var lowStockThreshold by remember { mutableStateOf("5") }
    var trackStock by remember { mutableStateOf(true) }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var unit by remember { mutableStateOf("pcs") }
    var existing by remember { mutableStateOf<Product?>(null) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Why the last press of Save didn't save.
    var problem by remember { mutableStateOf<String?>(null) }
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
                name = p.name
                sku = p.sku ?: ""
                barcode = p.barcode ?: ""
                sellPrice = p.sellPrice.toString()
                costPrice = p.costPrice.toString()
                taxPercent = p.taxPercent.toString()
                stockQty = p.stockQty.toString()
                lowStockThreshold = p.lowStockThreshold.toString()
                trackStock = p.trackStock
                categoryId = p.categoryId
                imageUri = p.imageUri
                savedImage = p.imageUri
                unit = p.unit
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

            val scanForBarcode = rememberBarcodeScanner { code ->
                if (code != null) barcode = code
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(sku, { sku = it }, label = { Text(str(R.string.sku)) }, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    barcode, { barcode = it }, label = { Text(str(R.string.barcode)) },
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
                        stockQty = if (trackStock && stockEditable) stockQty else "",
                        lowStockThreshold = if (trackStock) lowStockThreshold else ""
                    )
                    if (problem != null) return@Button
                    // Null leaves the saved count alone, so saving a price can't
                    // undo a sale or a count made since this screen opened.
                    val typedStock = stockQty.toAmountOrNull()
                    val newStock = if (!trackStock || !stockEditable || typedStock == existing?.stockQty) null else typedStock
                    val product = Product(
                        id = productId,
                        name = name.trim(),
                        sku = sku.trim().ifBlank { null },
                        barcode = barcode.trim().ifBlank { null },
                        categoryId = categoryId,
                        sellPrice = sellPrice.toAmountOrNull() ?: 0.0,
                        costPrice = costPrice.toAmountOrNull() ?: 0.0,
                        taxPercent = taxPercent.toAmountOrNull() ?: 0.0,
                        stockQty = existing?.stockQty ?: 0.0,
                        trackStock = trackStock,
                        lowStockThreshold = lowStockThreshold.toAmountOrNull() ?: 5.0,
                        isActive = true,
                        imageUri = imageUri,
                        unit = unit.trim().ifBlank { "pcs" }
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
    var countText by remember { mutableStateOf("1") }
    var copyStock by remember { mutableStateOf(false) }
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
