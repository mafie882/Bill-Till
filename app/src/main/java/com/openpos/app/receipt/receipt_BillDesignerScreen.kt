package com.openpos.app.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private fun renderElementBitmap(
    renderer: ReceiptRenderer,
    element: BillElement,
    faded: Boolean
): Bitmap {
    val w = ceil(element.width).toInt().coerceAtLeast(1)
    val h = ceil(element.height).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (!faded && !element.invertedColors && element.type != ElementType.DIVIDER) {
        canvas.drawColor(Color.WHITE)
    }
    canvas.save()
    canvas.translate(-element.x, -element.y)
    if (faded) {
        renderer.drawFaded(canvas, element)
    } else {
        renderer.draw(canvas, element, mono = false)
    }
    canvas.restore()
    return bmp
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BillDesignerScreen(
    onBack: () -> Unit,
    onSaved: (ReceiptTemplate) -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val initialTemplate = remember { TemplateStore.load(context) }
    var template by remember { mutableStateOf(initialTemplate) }
    var undoStack by remember { mutableStateOf<List<ReceiptTemplate>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<ReceiptTemplate>>(emptyList()) }

    var scenario by remember { mutableStateOf(PreviewScenario.PAID) }
    var selectedId by remember { mutableStateOf<String?>(initialTemplate.elements.firstOrNull()?.id) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var snapCenterGuide by remember { mutableStateOf(false) }

    val billData = remember(context, scenario) {
        ReceiptPresets.previewData(context, scenario)
    }
    DisposableEffect(billData) {
        onDispose { billData.logo?.recycle() }
    }

    val renderer = remember(billData) { ReceiptRenderer(billData) }

    val laidElements = remember(template, renderer) {
        BillLayout.flow(template.elements, renderer::heightFor)
    }
    val canvasHeightUnits = remember(laidElements) {
        maxOf(BillLayout.height(laidElements), 360f)
    }
    val selectedElement = remember(laidElements, selectedId) {
        laidElements.find { it.id == selectedId }
    }

    fun mutateTemplate(transform: (ReceiptTemplate) -> ReceiptTemplate) {
        val updated = transform(template)
        if (updated == template) return
        undoStack = (undoStack + template).takeLast(30)
        redoStack = emptyList()
        template = updated
    }

    fun undo() {
        val last = undoStack.lastOrNull() ?: return
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + template).takeLast(30)
        template = last
    }

    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        redoStack = redoStack.dropLast(1)
        undoStack = (undoStack + template).takeLast(30)
        template = next
    }

    fun setPaperWidth(mm: Int) {
        mutateTemplate { current ->
            val resized = current.resizedTo(mm)
            val flowed = BillLayout.flow(resized.elements, renderer::heightFor)
            resized.copy(
                paperWidthMm = mm,
                elements = flowed,
                canvasHeightDp = BillLayout.height(flowed)
            )
        }
    }

    fun addNewElement(type: ElementType) {
        val paper = template.widthDp
        val margin = 8f
        val fullWidth = paper - margin * 2
        val newElement = when (type) {
            ElementType.TEXT -> BillElement(
                type = ElementType.TEXT,
                content = "Custom note",
                x = margin,
                y = 0f,
                width = fullWidth,
                height = 30f,
                fontSize = 20f,
                textAlign = BillAlign.CENTER
            )
            ElementType.DYNAMIC_FIELD -> BillElement(
                type = ElementType.DYNAMIC_FIELD,
                content = "{{customer_name}}",
                x = margin,
                y = 0f,
                width = fullWidth,
                height = 28f,
                fontSize = 20f
            )
            ElementType.DIVIDER -> BillElement(
                type = ElementType.DIVIDER,
                x = margin,
                y = 0f,
                width = fullWidth,
                height = 12f,
                shape = ElementShape.DASHED_BOX,
                borderWidth = 1.5f
            )
            ElementType.QR_CODE -> {
                val side = minOf(120f, fullWidth * 0.35f)
                BillElement(
                    type = ElementType.QR_CODE,
                    content = "{{qr_payload}}",
                    x = (paper - side) / 2f,
                    y = 0f,
                    width = side,
                    height = side
                )
            }
            ElementType.LOGO -> BillElement(
                type = ElementType.LOGO,
                x = (paper - 112f) / 2f,
                y = 0f,
                width = 112f,
                height = 80f
            )
            ElementType.ITEMS_TABLE -> BillElement(
                type = ElementType.ITEMS_TABLE,
                x = margin,
                y = 0f,
                width = fullWidth,
                height = 96f,
                fontSize = 20f
            )
        }

        mutateTemplate { current ->
            val afterTarget = current.elements.find { it.id == selectedId }
            val inserted = BillLayout.insert(current.elements, newElement, afterTarget)
            val flowed = BillLayout.flow(inserted, renderer::heightFor)
            current.copy(elements = flowed, canvasHeightDp = BillLayout.height(flowed))
        }
        selectedId = newElement.id
        showAddSheet = false
    }

    fun duplicateSelected() {
        val current = selectedElement ?: return
        val copy = current.copy(
            id = UUID.randomUUID().toString(),
            y = current.y + current.height + 6f
        )
        mutateTemplate { t ->
            val inserted = BillLayout.insert(t.elements, copy, current)
            val flowed = BillLayout.flow(inserted, renderer::heightFor)
            t.copy(elements = flowed, canvasHeightDp = BillLayout.height(flowed))
        }
        selectedId = copy.id
    }

    fun deleteSelected() {
        val targetId = selectedId ?: return
        mutateTemplate { t ->
            val collapsed = BillLayout.collapse(t.elements, setOf(targetId))
            val flowed = BillLayout.flow(collapsed, renderer::heightFor)
            t.copy(elements = flowed, canvasHeightDp = BillLayout.height(flowed))
        }
        selectedId = null
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Bill Designer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${template.paperWidthMm}mm • ${laidElements.size} blocks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = ::undo, enabled = undoStack.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = ::redo, enabled = redoStack.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    TextButton(
                        onClick = {
                            val normalized = template.copy(
                                elements = laidElements,
                                canvasHeightDp = BillLayout.height(laidElements)
                            )
                            TemplateStore.save(context, normalized)
                            SettingsPrefs.setPaperWidthMm(context, normalized.paperWidthMm)
                            onSaved(normalized)
                            onBack()
                        }
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { showAddSheet = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Block")
                    }
                    OutlinedButton(onClick = { showPresetsSheet = true }) {
                        Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Presets")
                    }
                    if (selectedElement != null) {
                        IconButton(onClick = ::duplicateSelected) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate")
                        }
                        IconButton(onClick = ::deleteSelected) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val reset = TemplateStore.reset(context)
                            mutateTemplate { reset }
                            selectedId = reset.elements.firstOrNull()?.id
                        }
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(58, 80).forEach { mm ->
                    FilterChip(
                        selected = template.paperWidthMm == mm,
                        onClick = { setPaperWidth(mm) },
                        label = { Text("${mm}mm") }
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .width(1.dp)
                        .height(24.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                PreviewScenario.entries.forEach { item ->
                    FilterChip(
                        selected = scenario == item,
                        onClick = { scenario = item },
                        label = { Text(item.label) }
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .verticalScroll(rememberScrollState())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { selectedId = null }
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                val availableWidthPx = with(density) { maxWidth.toPx() }
                val paperUnits = template.widthDp
                val scale = (availableWidthPx / paperUnits).coerceIn(0.45f, 1.5f)
                val paperDp = with(density) { (paperUnits * scale).toDp() }
                val heightDp = with(density) { (canvasHeightUnits * scale).toDp() }

                Box(
                    modifier = Modifier
                        .width(paperDp)
                        .height(heightDp)
                        .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(4.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                ) {
                    if (snapCenterGuide) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .width(1.dp)
                                .height(heightDp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                        )
                    }

                    laidElements.forEach { el ->
                        val isHidden = renderer.isHidden(el)
                        val isSelected = el.id == selectedId

                        var dragOffsetX by remember(el.id, el.x) { mutableFloatStateOf(0f) }
                        var dragOffsetY by remember(el.id, el.y) { mutableFloatStateOf(0f) }

                        val bmp = remember(el, billData, isHidden) {
                            renderElementBitmap(renderer, el, faded = isHidden)
                        }
                        DisposableEffect(bmp) {
                            onDispose { bmp.recycle() }
                        }

                        val boxX = ((el.x + dragOffsetX) * scale).roundToInt()
                        val boxY = ((el.y + dragOffsetY) * scale).roundToInt()
                        val boxW = with(density) { (el.width * scale).toDp() }
                        val boxH = with(density) { (el.height * scale).toDp() }

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(boxX, boxY) }
                                .size(width = boxW, height = boxH)
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    },
                                    shape = RoundedCornerShape(3.dp)
                                )
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    },
                                    RoundedCornerShape(3.dp)
                                )
                                .clickable { selectedId = el.id }
                                .pointerInput(el.id, scale, paperUnits) {
                                    detectDragGestures(
                                        onDragStart = {
                                            selectedId = el.id
                                            dragOffsetX = 0f
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            val rawX = el.x + dragOffsetX
                                            val rawY = (el.y + dragOffsetY).coerceAtLeast(0f)
                                            val centerX = (paperUnits - el.width) / 2f
                                            val snappedX = when {
                                                abs(rawX - centerX) <= 6f -> centerX
                                                abs(rawX - 8f) <= 5f -> 8f
                                                else -> rawX
                                            }.coerceIn(0f, (paperUnits - el.width).coerceAtLeast(0f))

                                            dragOffsetX = 0f
                                            dragOffsetY = 0f
                                            snapCenterGuide = false

                                            mutateTemplate { current ->
                                                val moved = current.elements.map { item ->
                                                    if (item.id == el.id) {
                                                        item.copy(x = snappedX, y = rawY)
                                                    } else {
                                                        item
                                                    }
                                                }
                                                val flowed = BillLayout.flow(moved, renderer::heightFor)
                                                current.copy(
                                                    elements = flowed,
                                                    canvasHeightDp = BillLayout.height(flowed)
                                                )
                                            }
                                        },
                                        onDragCancel = {
                                            dragOffsetX = 0f
                                            dragOffsetY = 0f
                                            snapCenterGuide = false
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetX += dragAmount.x / scale
                                            dragOffsetY += dragAmount.y / scale
                                            val centerX = (paperUnits - el.width) / 2f
                                            snapCenterGuide = abs((el.x + dragOffsetX) - centerX) <= 6f
                                        }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = el.type.name,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            if (selectedElement != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BlockInspectorCard(
                        element = selectedElement,
                        onUpdate = { updated ->
                            mutateTemplate { current ->
                                val replaced = current.elements.map { item ->
                                    if (item.id == updated.id) updated else item
                                }
                                val flowed = BillLayout.flow(replaced, renderer::heightFor)
                                current.copy(
                                    elements = flowed,
                                    canvasHeightDp = BillLayout.height(flowed)
                                )
                            }
                        }
                    )
                    FineTuneBlockControls(
                        element = selectedElement,
                        paperWidth = template.widthDp,
                        onUpdate = { updated ->
                            mutateTemplate { current ->
                                val replaced = current.elements.map { item ->
                                    if (item.id == updated.id) updated else item
                                }
                                val flowed = BillLayout.flow(replaced, renderer::heightFor)
                                current.copy(
                                    elements = flowed,
                                    canvasHeightDp = BillLayout.height(flowed)
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Add Receipt Block",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                val options = listOf(
                    Triple(ElementType.TEXT, "Custom Text", "Shop notice, promo, or thank-you line"),
                    Triple(ElementType.DYNAMIC_FIELD, "Live Field", "Insert {{customer_name}}, {{due_amount}}, etc."),
                    Triple(ElementType.DIVIDER, "Divider Line", "Dashed or solid separator rule"),
                    Triple(ElementType.QR_CODE, "QR Code", "Scannable bill summary or payment link"),
                    Triple(ElementType.LOGO, "Shop Logo", "Business emblem from settings"),
                    Triple(ElementType.ITEMS_TABLE, "Items Table", "Purchased items, quantities & totals")
                )
                options.forEach { (type, title, desc) ->
                    Surface(
                        onClick = { addNewElement(type) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showPresetsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPresetsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Starter Layouts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                ReceiptPresets.all().forEach { preset ->
                    Surface(
                        onClick = {
                            val built = ReceiptPresets.build(context, preset, template.paperWidthMm)
                            mutateTemplate { built }
                            selectedId = built.elements.firstOrNull()?.id
                            showPresetsSheet = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(preset.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockInspectorCard(
    element: BillElement,
    onUpdate: (BillElement) -> Unit
) {
    Surface(
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Edit: ${element.type.name.replace('_', ' ')}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onUpdate(element.copy(textAlign = BillAlign.LEFT)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.FormatAlignLeft, contentDescription = "Left", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onUpdate(element.copy(textAlign = BillAlign.CENTER)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.FormatAlignCenter, contentDescription = "Center", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onUpdate(element.copy(textAlign = BillAlign.RIGHT)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.FormatAlignRight, contentDescription = "Right", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            val nextStyle = when (element.fontStyle) {
                                BillFontStyle.BOLD -> BillFontStyle.NORMAL
                                BillFontStyle.BOLD_ITALIC -> BillFontStyle.ITALIC
                                BillFontStyle.ITALIC -> BillFontStyle.BOLD_ITALIC
                                else -> BillFontStyle.BOLD
                            }
                            onUpdate(element.copy(fontStyle = nextStyle))
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.FormatBold, contentDescription = "Bold", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onUpdate(element.copy(invertedColors = !element.invertedColors)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.InvertColors, contentDescription = "Invert", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (element.type == ElementType.TEXT || element.type == ElementType.DYNAMIC_FIELD) {
                OutlinedTextField(
                    value = element.content,
                    onValueChange = { onUpdate(element.copy(content = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3,
                    label = { Text("Text or {{placeholder}}") }
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BillData.PLACEHOLDERS.forEach { token ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                val insertion = "{{$token}}"
                                val next = if (element.content.isBlank()) insertion else "${element.content} $insertion"
                                onUpdate(element.copy(content = next))
                            },
                            label = { Text("{{$token}}", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Size ${element.fontSize.roundToInt()}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(64.dp)
                    )
                    Slider(
                        value = element.fontSize.coerceIn(12f, 38f),
                        onValueChange = { onUpdate(element.copy(fontSize = it)) },
                        valueRange = 12f..38f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
