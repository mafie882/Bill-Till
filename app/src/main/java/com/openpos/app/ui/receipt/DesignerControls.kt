package com.openpos.app.ui.receipt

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

private fun Enum<*>.label() = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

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
                    Text("Size ${e.fontSize.toInt()}", style = MaterialTheme.typography.labelMedium)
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
                        e?.type?.label() ?: "${vm.template?.paperWidthMm ?: 58}mm paper. Tap a block, then drag it.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAddBlock) { Text("Add block") }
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
                    if (isText || e.type == ElementType.QR_CODE) chip("Edit text", onEditText)
                    if (isText || e.type == ElementType.ITEMS_TABLE) {
                        chip("Font: ${e.fontStyle.label()}") { vm.update(e.copy(fontStyle = e.fontStyle.next<BillFontStyle>())) }
                    }
                    if (isText) {
                        chip("Align: ${e.textAlign.label()}") { vm.update(e.copy(textAlign = e.textAlign.next<BillAlign>())) }
                    }
                    if (e.type == ElementType.LOGO) {
                        chip("Choose image", onPickLogo)
                        chip("Remove image", onRemoveLogo)
                    }
                    if (e.type == ElementType.DIVIDER) {
                        val dashed = e.shape == ElementShape.DASHED_BOX
                        chip(if (dashed) "Line: Dashed" else "Line: Solid") {
                            vm.update(e.copy(shape = if (dashed) ElementShape.NONE else ElementShape.DASHED_BOX))
                        }
                    } else {
                        chip("Shape: ${e.shape.label()}") {
                            var next = e.shape.next<ElementShape>()
                            // Round outlines would cut through a tall list of items.
                            while (e.type == ElementType.ITEMS_TABLE && (next == ElementShape.PILL || next == ElementShape.CIRCLE)) {
                                next = next.next<ElementShape>()
                            }
                            vm.update(e.copy(shape = next))
                        }
                    }
                    if (e.type == ElementType.DIVIDER || e.shape != ElementShape.NONE) {
                        chip("Line ${e.borderWidth.toInt()}") { vm.update(e.copy(borderWidth = e.borderWidth.toInt() % 4 + 1f)) }
                    }
                    if (e.type != ElementType.DIVIDER && e.type != ElementType.LOGO) {
                        FilterChip(
                            selected = e.invertedColors,
                            onClick = { vm.update(e.copy(invertedColors = !e.invertedColors)) },
                            label = { Text("Inverted") }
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
                            label = { Text("Item notes") }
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

            option("Custom text", "Your own words, with or without placeholders") {
                vm.add(text("Your text", align = BillAlign.CENTER))
            }
            option("Logo", "The shop logo") {
                vm.add(BillElement(type = ElementType.LOGO, x = (template.widthDp - 128f) / 2, y = 0f, width = 128f, height = 96f))
                if (SettingsPrefs.businessLogoPath(context) == null) onPickLogo()
            }
            option("Customer info", "Customer name on the bill") {
                SettingsPrefs.setShowCustomerNameOnBill(context, true)
                vm.refresh(context)
                vm.add(text("Customer: {{customer_name}}"))
            }
            option("Payment / due", "Amount paid, amount due, payment status") {
                vm.add(text("{{payments}}\nDUE||{{due_amount}}\n{{payment_status}}", height = 62f))
            }
            option("QR code", "Invoice number, date and total; editable") {
                vm.add(
                    BillElement(
                        type = ElementType.QR_CODE, content = "{{qr_payload}}",
                        x = (template.widthDp - 160f) / 2, y = 0f, width = 160f, height = 160f
                    )
                )
            }
            option("Divider", "A solid or dashed line") {
                vm.add(BillElement(type = ElementType.DIVIDER, x = 8f, y = 0f, width = full, height = 10f))
            }
            if (template.elements.none { it.type == ElementType.ITEMS_TABLE }) {
                option("Items table", "Items, subtotal, tax and charges") {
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
            Text("Fields on the bill", style = MaterialTheme.typography.titleMedium)
            Text("Applies at once, to money receipts too.", style = MaterialTheme.typography.bodySmall)

            @Composable
            fun field(label: String, read: (android.content.Context) -> Boolean, write: (android.content.Context, Boolean) -> Unit) {
                var on by remember { mutableStateOf(read(context)) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { on = it; write(context, it); vm.refresh(context) })
                }
            }

            field("Business address", SettingsPrefs::showBusinessAddressOnBill, SettingsPrefs::setShowBusinessAddressOnBill)
            field("Business phone", SettingsPrefs::showBusinessPhoneOnBill, SettingsPrefs::setShowBusinessPhoneOnBill)
            field("Customer name", SettingsPrefs::showCustomerNameOnBill, SettingsPrefs::setShowCustomerNameOnBill)
            field("Staff name", SettingsPrefs::showStaffNameOnBill, SettingsPrefs::setShowStaffNameOnBill)
            field("Item notes", SettingsPrefs::showItemNotesOnBill, SettingsPrefs::setShowItemNotesOnBill)
            field("Total in words", SettingsPrefs::showAmountInWordsOnBill, SettingsPrefs::setShowAmountInWordsOnBill)

            Spacer(Modifier.height(8.dp))
            var footer by remember { mutableStateOf(SettingsPrefs.footerMessage(context)) }
            OutlinedTextField(
                value = footer,
                onValueChange = {
                    footer = it
                    SettingsPrefs.setFooterMessage(context, it)
                    vm.refresh(context)
                },
                label = { Text("Footer message") },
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
        title = { Text("Edit text") },
        text = {
            Column {
                OutlinedTextField(value = value, onValueChange = { value = it }, modifier = Modifier.fillMaxWidth(), maxLines = 6)
                Text("Use || to push the rest of a line to the right.", style = MaterialTheme.typography.bodySmall)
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
        confirmButton = { TextButton(onClick = { onConfirm(value.text) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
