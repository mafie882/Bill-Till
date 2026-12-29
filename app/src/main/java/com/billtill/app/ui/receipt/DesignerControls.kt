package com.billtill.app.ui.receipt

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.R
import com.billtill.app.i18n.docStr
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.receipt.BillAlign
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.BillElement
import com.billtill.app.receipt.BillFontStyle
import com.billtill.app.receipt.ElementShape
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.LineStyle
import com.billtill.app.receipt.PreviewScenario
import com.billtill.app.receipt.ReceiptPreset
import kotlin.math.roundToInt

/** Handy characters for the text editor. Symbols, not words, so they need no translation. */
private val SYMBOLS = listOf("\u09F3", "\u2605", "\u2713", "\u2665", "\u260E", "\u2702", "\u27A4", "\u2022", "\u2550", "\u2500")

/** The bar under the preview: what can be changed on the selected block, plus "Add block". */
@Composable
fun PropertyBar(
    vm: BillDesignerViewModel,
    onEditText: () -> Unit,
    onPickLogo: () -> Unit,
    onRemoveLogo: () -> Unit,
    onAddBlock: () -> Unit,
    onStyle: () -> Unit
) {
    val context = LocalContext.current
    val e = vm.selected
    var positioning by rememberSaveable { mutableStateOf(false) }
    val sized = e != null && (e.isText || e.type == ElementType.ITEMS_TABLE || e.type == ElementType.BARCODE)

    Surface(tonalElevation = 4.dp) {
        // Two rows of fixed height, so the preview doesn't jump when the selection changes.
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                if (e != null && sized) {
                    Text(str(R.string.size_n, e.fontSize.toInt()), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = e.fontSize,
                        onValueChange = { AdminIdle.touch();
                            vm.beginGesture()
                            vm.update(e.copy(fontSize = it), reflow = false)
                        },
                        onValueChangeFinished = {
                            vm.reflow()
                            vm.endGesture()
                        },
                        valueRange = 12f..64f,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        e?.type?.label() ?: str(R.string.tap_a_block, vm.template?.paperWidthMm ?: 58),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAddBlock) { Text(str(R.string.add_block)) }
            }
            Row(
                Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (e != null) {
                    @Composable
                    fun chip(label: String, onClick: () -> Unit) =
                        AssistChip(onClick = onClick, label = { Text(label) })

                    val isText = e.isText
                    val spacer = e.type == ElementType.SPACER
                    if (isText || e.type == ElementType.QR_CODE || e.type == ElementType.BARCODE) {
                        chip(str(R.string.edit_text), onEditText)
                    }
                    if (isText || e.type == ElementType.ITEMS_TABLE) {
                        chip(str(R.string.font_x, e.fontStyle.label())) { vm.update(e.copy(fontStyle = e.fontStyle.next<BillFontStyle>())) }
                    }
                    if (isText || e.type == ElementType.ITEMS_TABLE) {
                        chip(str(R.string.align_x, e.textAlign.label())) { vm.update(e.copy(textAlign = e.textAlign.next<BillAlign>())) }
                    }
                    if (e.type == ElementType.LOGO) {
                        chip(str(R.string.choose_image), onPickLogo)
                        chip(str(R.string.remove_image), onRemoveLogo)
                    }
                    if (e.type == ElementType.DIVIDER) {
                        // A divider saved as a dashed box (older designs) counts as dashed; the next style replaces it.
                        chip(str(R.string.line_style_x, e.lineKind.label())) {
                            vm.update(e.copy(lineStyle = e.lineKind.next<LineStyle>(), shape = ElementShape.NONE))
                        }
                    } else if (!spacer) {
                        chip(str(R.string.shape_x, e.shape.label())) {
                            var next = e.shape.next<ElementShape>()
                            // Round outlines would cut through a tall list of items.
                            while (e.type == ElementType.ITEMS_TABLE && (next == ElementShape.PILL || next == ElementShape.CIRCLE)) {
                                next = next.next<ElementShape>()
                            }
                            vm.update(e.copy(shape = next))
                        }
                    }
                    if (e.type == ElementType.DIVIDER || (!spacer && e.shape != ElementShape.NONE)) {
                        chip(str(R.string.line_width_n, e.borderWidth.toInt())) { vm.update(e.copy(borderWidth = e.borderWidth.toInt() % 4 + 1f)) }
                    }
                    if (e.type != ElementType.DIVIDER && e.type != ElementType.LOGO && !spacer) {
                        FilterChip(
                            selected = e.invertedColors,
                            onClick = { vm.update(e.copy(invertedColors = !e.invertedColors)) },
                            label = { Text(str(R.string.inverted)) }
                        )
                    }
                    if (e.type == ElementType.ITEMS_TABLE) {
                        var notes by remember(vm.renderer) { mutableStateOf(SettingsPrefs.showItemNotesOnBill(context)) }
                        FilterChip(
                            selected = notes,
                            onClick = {
                                notes = !notes
                                SettingsPrefs.setShowItemNotesOnBill(context, notes)
                                vm.refresh(context)
                            },
                            label = { Text(str(R.string.item_notes)) }
                        )
                    }
                    if (e.type == ElementType.BARCODE) {
                        FilterChip(
                            selected = e.caption,
                            onClick = { vm.update(e.copy(caption = !e.caption)) },
                            label = { Text(str(R.string.barcode_caption)) }
                        )
                    }
                    chip(str(R.string.style_more), onStyle)
                    if (!spacer) chip(str(R.string.copy_style)) { vm.copyStyle() }
                    if (!spacer && vm.styleSource != null && vm.styleSource?.id != e.id && !e.locked) {
                        chip(str(R.string.paste_style)) { vm.pasteStyle() }
                    }
                    FilterChip(
                        selected = e.locked,
                        onClick = { vm.update(e.copy(locked = !e.locked), reflow = false) },
                        label = { Text(str(R.string.lock_block)) }
                    )
                    FilterChip(
                        selected = positioning,
                        onClick = { positioning = !positioning },
                        label = { Text(str(R.string.position)) }
                    )
                    // One list of items is all a bill needs.
                    if (e.type != ElementType.ITEMS_TABLE) chip(str(R.string.duplicate_block)) { vm.duplicate() }
                }
            }
            if (e != null && positioning) FineTuneBlockControls(vm)
        }
    }
}

/** Under the top bar: undo and redo, layouts, paper width, page tools, and which bill to look at. */
@Composable
fun DesignerToolbar(
    vm: BillDesignerViewModel,
    onKind: (DocKind) -> Unit,
    onLayouts: () -> Unit,
    onBlocks: () -> Unit,
    onPage: () -> Unit,
    onDesigns: () -> Unit
) {
    val context = LocalContext.current
    val template = vm.template ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        // Which paper is being designed.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DocKind.entries.forEach { kind ->
                FilterChip(selected = vm.kind == kind, onClick = { onKind(kind) }, label = { Text(str(kind.label)) })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = str(R.string.undo))
            }
            IconButton(onClick = { vm.redo() }, enabled = vm.canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = str(R.string.redo))
            }
            if (vm.kind.hasLayouts) AssistChip(onClick = onLayouts, label = { Text(str(R.string.ready_layouts)) })
            AssistChip(onClick = onDesigns, label = { Text(str(R.string.my_designs)) })
            AssistChip(onClick = onBlocks, label = { Text(str(R.string.blocks_list)) })
            AssistChip(onClick = onPage, label = { Text(str(R.string.page_options)) })
            listOf(58, 80).forEach { mm ->
                FilterChip(
                    selected = template.paperWidthMm == mm,
                    onClick = { vm.setPaper(mm) },
                    label = { Text(str(R.string.paper_mm_n, mm.toString())) }
                )
            }
            AssistChip(
                onClick = { vm.cycleZoom() },
                label = { Text(str(R.string.zoom_n, (vm.zoom * 100).roundToInt())) }
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = vm.scenario == null,
                onClick = { vm.show(context, null) },
                label = { Text(str(R.string.edit)) }
            )
            vm.kind.previews.forEach { scenario ->
                FilterChip(
                    selected = vm.scenario == scenario,
                    onClick = { vm.show(context, scenario) },
                    label = { Text(str(scenario.label)) }
                )
            }
        }
    }
}

@Composable
fun PreviewHint() {
    Surface(tonalElevation = 4.dp) {
        Text(
            str(R.string.preview_hint),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutsSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(str(R.string.ready_layouts), style = MaterialTheme.typography.titleMedium)
                Text(str(R.string.ready_layouts_note), style = MaterialTheme.typography.bodySmall)
            }
            ReceiptPreset.entries.forEach { preset ->
                ListItem(
                    headlineContent = { Text(str(preset.title)) },
                    supportingContent = { Text(str(preset.detail)) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        vm.applyPreset(context, preset)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddBlockSheet(vm: BillDesignerViewModel, onPickLogo: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val template = vm.template ?: return
    val full = template.widthDp - 16f

    fun text(content: String, height: Float = 34f, align: BillAlign = BillAlign.LEFT) = BillElement(
        type = if ("{{" in content) ElementType.DYNAMIC_FIELD else ElementType.TEXT,
        content = content, x = 8f, y = 0f, width = full, height = height, textAlign = align
    )

    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            @Composable
            fun option(label: String, detail: String, onClick: () -> Unit) = ListItem(
                headlineContent = { Text(label) },
                supportingContent = { Text(detail) },
                modifier = Modifier.clickable { onDismiss(); onClick() }
            )

            option(str(R.string.block_custom_text), str(R.string.block_custom_text_detail)) {
                vm.add(text(docStr(R.string.block_your_text), align = BillAlign.CENTER))
            }
            option(str(R.string.logo), str(R.string.block_logo_detail)) {
                vm.add(BillElement(type = ElementType.LOGO, x = (template.widthDp - 128f) / 2, y = 0f, width = 128f, height = 96f))
                if (SettingsPrefs.businessLogoPath(context) == null) onPickLogo()
            }
            option(str(R.string.block_customer), str(R.string.block_customer_detail)) {
                SettingsPrefs.setShowCustomerNameOnBill(context, true)
                vm.refresh(context)
                vm.add(text(docStr(R.string.block_customer_text)))
            }
            if (vm.kind == DocKind.SALE_BILL) {
                option(str(R.string.block_payment), str(R.string.block_payment_detail)) {
                    vm.add(text(docStr(R.string.block_payment_text), height = 62f))
                }
            }
            if (vm.kind.hasItems) {
                option(str(R.string.block_counts), str(R.string.block_counts_detail)) {
                    vm.add(
                        text(docStr(R.string.doc_items_line, "{{item_count}}") + "||" + docStr(R.string.doc_qty_line, "{{total_qty}}"))
                    )
                }
            }
            option(str(R.string.block_qr), str(R.string.block_qr_detail)) {
                vm.add(
                    BillElement(
                        type = ElementType.QR_CODE,
                        content = if (vm.kind == DocKind.SALE_BILL) "{{qr_payload}}"
                        else "{{shop_name}}\n{{${vm.kind.idField}}}\n{{date}}",
                        x = (template.widthDp - 160f) / 2, y = 0f, width = 160f, height = 160f
                    )
                )
            }
            option(str(R.string.block_barcode), str(R.string.block_barcode_detail)) {
                vm.add(
                    BillElement(
                        type = ElementType.BARCODE, content = "{{${vm.kind.idField}}}",
                        x = 8f, y = 0f, width = full, height = 70f, fontSize = 18f
                    )
                )
            }
            option(str(R.string.block_divider), str(R.string.block_divider_detail)) {
                vm.add(BillElement(type = ElementType.DIVIDER, x = 8f, y = 0f, width = full, height = 10f))
            }
            option(str(R.string.block_spacer), str(R.string.block_spacer_detail)) {
                vm.add(BillElement(type = ElementType.SPACER, x = 8f, y = 0f, width = full, height = 24f))
            }
            if (vm.kind.hasItems && !template.showsNote) {
                option(str(R.string.additional_info), str(R.string.block_note_detail)) {
                    vm.add(text(docStr(R.string.mr_note_line, "{{note}}")))
                }
            }
            if (vm.kind.hasItems && template.elements.none { it.type == ElementType.ITEMS_TABLE }) {
                option(str(R.string.block_items), str(R.string.block_items_detail)) {
                    vm.add(BillElement(type = ElementType.ITEMS_TABLE, x = 8f, y = 0f, width = full, height = 100f))
                }
            }
        }
    }
}

/** The switches for optional fields and the footer line. These save at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldsSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(str(R.string.fields_on_bill), style = MaterialTheme.typography.titleMedium)
            Text(str(R.string.applies_at_once), style = MaterialTheme.typography.bodySmall)

            @Composable
            fun field(label: String, read: (android.content.Context) -> Boolean, write: (android.content.Context, Boolean) -> Unit) {
                var on by remember { mutableStateOf(read(context)) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { on = it; write(context, it); vm.refresh(context) })
                }
            }

            field(str(R.string.field_business_address), SettingsPrefs::showBusinessAddressOnBill, SettingsPrefs::setShowBusinessAddressOnBill)
            field(str(R.string.field_business_phone), SettingsPrefs::showBusinessPhoneOnBill, SettingsPrefs::setShowBusinessPhoneOnBill)
            field(str(R.string.field_customer_name), SettingsPrefs::showCustomerNameOnBill, SettingsPrefs::setShowCustomerNameOnBill)
            field(str(R.string.field_staff_name), SettingsPrefs::showStaffNameOnBill, SettingsPrefs::setShowStaffNameOnBill)
            field(str(R.string.item_notes), SettingsPrefs::showItemNotesOnBill, SettingsPrefs::setShowItemNotesOnBill)
            field(str(R.string.field_total_words), SettingsPrefs::showAmountInWordsOnBill, SettingsPrefs::setShowAmountInWordsOnBill)

            Spacer(Modifier.height(8.dp))
            var footer by remember { mutableStateOf(SettingsPrefs.footerMessage(context)) }
            OutlinedTextField(
                value = footer,
                onValueChange = { AdminIdle.touch();
                    footer = it
                    SettingsPrefs.setFooterMessage(context, it)
                    vm.refresh(context)
                },
                label = { Text(str(R.string.footer_message)) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Edits a block's text. [preview] turns what is typed into what it prints for
 * the sample bill, shown under the field as it is typed.
 */
@Composable
fun TextEditorDialog(
    initial: String,
    placeholders: List<String>,
    preview: (String) -> String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    fun insert(token: String) {
        value = TextFieldValue(
            value.text.replaceRange(value.selection.min, value.selection.max, token),
            TextRange(value.selection.min + token.length)
        )
    }
    AlertDialog(
        modifier = Modifier.countsAsUse(),
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.edit_text)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = value, onValueChange = { AdminIdle.touch(); value = it }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Text(str(R.string.split_hint), style = MaterialTheme.typography.bodySmall)

                Spacer(Modifier.height(8.dp))
                Text(str(R.string.text_preview), style = MaterialTheme.typography.labelMedium)
                val shown = preview(value.text).replace("||", "     ")
                Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (shown.isBlank()) str(R.string.text_preview_empty) else shown,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(str(R.string.insert_field), style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    placeholders.forEach { name ->
                        SuggestionChip(onClick = { insert("{{$name}}") }, label = { Text(name) })
                    }
                }

                Text(str(R.string.insert_symbol), style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SYMBOLS.forEach { symbol ->
                        SuggestionChip(onClick = { insert(symbol) }, label = { Text(symbol) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.text) }) { Text(str(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
