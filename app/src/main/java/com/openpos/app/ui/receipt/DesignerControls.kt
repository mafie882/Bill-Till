package com.openpos.app.ui.receipt

import com.openpos.app.R
import com.openpos.app.i18n.docStr
import com.openpos.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.receipt.BillAlign
import com.openpos.app.receipt.BillData
import com.openpos.app.receipt.BillElement
import com.openpos.app.receipt.BillFontStyle
import com.openpos.app.receipt.ElementShape
import com.openpos.app.receipt.ElementType

private fun ElementType.label() = str(
    when (this) {
        ElementType.LOGO -> R.string.logo
        ElementType.TEXT -> R.string.el_text
        ElementType.DYNAMIC_FIELD -> R.string.el_dynamic_field
        ElementType.ITEMS_TABLE -> R.string.block_items
        ElementType.DIVIDER -> R.string.block_divider
        ElementType.QR_CODE -> R.string.block_qr
    }
)

private fun BillFontStyle.label() = str(
    when (this) {
        BillFontStyle.NORMAL -> R.string.font_normal
        BillFontStyle.BOLD -> R.string.font_bold
        BillFontStyle.ITALIC -> R.string.font_italic
        BillFontStyle.BOLD_ITALIC -> R.string.font_bold_italic
        BillFontStyle.MONOSPACE -> R.string.font_monospace
    }
)

private fun BillAlign.label() = str(
    when (this) {
        BillAlign.LEFT -> R.string.align_left
        BillAlign.CENTER -> R.string.align_center
        BillAlign.RIGHT -> R.string.align_right
    }
)

private fun ElementShape.label() = str(
    when (this) {
        ElementShape.NONE -> R.string.shape_none
        ElementShape.RECTANGLE -> R.string.shape_rectangle
        ElementShape.ROUNDED_RECT -> R.string.shape_rounded
        ElementShape.PILL -> R.string.shape_pill
        ElementShape.CIRCLE -> R.string.shape_circle
        ElementShape.DASHED_BOX -> R.string.shape_dashed
    }
)

private inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }

/** The bar under the preview: what can be changed on the selected block, plus "Add block". */
@Composable
fun PropertyBar(
    vm: BillDesignerViewModel,
    onEditText: () -> Unit,
    onPickLogo: () -> Unit,
    onRemoveLogo: () -> Unit,
    onAddBlock: () -> Unit
) {
    val context = LocalContext.current
    val e = vm.selected
    val sized = e != null && e.type in listOf(ElementType.TEXT, ElementType.DYNAMIC_FIELD, ElementType.ITEMS_TABLE)

    Surface(tonalElevation = 4.dp) {
        // Two rows of fixed height, so the preview doesn't jump when the selection changes.
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                if (e != null && sized) {
                    Text(str(R.string.size_n, e.fontSize.toInt()), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = e.fontSize,
                        onValueChange = { vm.update(e.copy(fontSize = it), reflow = false) },
                        onValueChangeFinished = { vm.reflow() },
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

                    val isText = e.type == ElementType.TEXT || e.type == ElementType.DYNAMIC_FIELD
                    if (isText || e.type == ElementType.QR_CODE) chip(str(R.string.edit_text), onEditText)
                    if (isText || e.type == ElementType.ITEMS_TABLE) {
                        chip(str(R.string.font_x, e.fontStyle.label())) { vm.update(e.copy(fontStyle = e.fontStyle.next<BillFontStyle>())) }
                    }
                    if (isText) {
                        chip(str(R.string.align_x, e.textAlign.label())) { vm.update(e.copy(textAlign = e.textAlign.next<BillAlign>())) }
                    }
                    if (e.type == ElementType.LOGO) {
                        chip(str(R.string.choose_image), onPickLogo)
                        chip(str(R.string.remove_image), onRemoveLogo)
                    }
                    if (e.type == ElementType.DIVIDER) {
                        val dashed = e.shape == ElementShape.DASHED_BOX
                        chip(if (dashed) str(R.string.line_dashed) else str(R.string.line_solid)) {
                            vm.update(e.copy(shape = if (dashed) ElementShape.NONE else ElementShape.DASHED_BOX))
                        }
                    } else {
                        chip(str(R.string.shape_x, e.shape.label())) {
                            var next = e.shape.next<ElementShape>()
                            // Round outlines would cut through a tall list of items.
                            while (e.type == ElementType.ITEMS_TABLE && (next == ElementShape.PILL || next == ElementShape.CIRCLE)) {
                                next = next.next<ElementShape>()
                            }
                            vm.update(e.copy(shape = next))
                        }
                    }
                    if (e.type == ElementType.DIVIDER || e.shape != ElementShape.NONE) {
                        chip(str(R.string.line_width_n, e.borderWidth.toInt())) { vm.update(e.copy(borderWidth = e.borderWidth.toInt() % 4 + 1f)) }
                    }
                    if (e.type != ElementType.DIVIDER && e.type != ElementType.LOGO) {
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
                }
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

    ModalBottomSheet(onDismissRequest = onDismiss) {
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
            option(str(R.string.block_payment), str(R.string.block_payment_detail)) {
                vm.add(text(docStr(R.string.block_payment_text), height = 62f))
            }
            option(str(R.string.block_qr), str(R.string.block_qr_detail)) {
                vm.add(
                    BillElement(
                        type = ElementType.QR_CODE, content = "{{qr_payload}}",
                        x = (template.widthDp - 160f) / 2, y = 0f, width = 160f, height = 160f
                    )
                )
            }
            option(str(R.string.block_divider), str(R.string.block_divider_detail)) {
                vm.add(BillElement(type = ElementType.DIVIDER, x = 8f, y = 0f, width = full, height = 10f))
            }
            if (template.elements.none { it.type == ElementType.ITEMS_TABLE }) {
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
    ModalBottomSheet(onDismissRequest = onDismiss) {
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
                onValueChange = {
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

@Composable
fun TextEditorDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.edit_text)) },
        text = {
            Column {
                OutlinedTextField(value = value, onValueChange = { value = it }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Text(str(R.string.split_hint), style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BillData.PLACEHOLDERS.forEach { name ->
                        SuggestionChip(
                            onClick = {
                                val token = "{{$name}}"
                                value = TextFieldValue(
                                    value.text.replaceRange(value.selection.min, value.selection.max, token),
                                    TextRange(value.selection.min + token.length)
                                )
                            },
                            label = { Text(name) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.text) }) { Text(str(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}
