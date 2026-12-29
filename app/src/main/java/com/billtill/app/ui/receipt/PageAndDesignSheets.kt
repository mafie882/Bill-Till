package com.billtill.app.ui.receipt

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.receipt.BillElement
import com.billtill.app.receipt.DesignLibrary
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.ReceiptTemplate
import com.billtill.app.receipt.SavedDesign
import com.billtill.app.receipt.ShowWhen
import com.billtill.app.receipt.TemplateStore
import com.billtill.app.util.DateFmt
import kotlin.math.roundToInt

/** Border around the bill, the grid, and the extra paper after the bill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit) {
    val template = vm.template ?: return
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(str(R.string.page_options), style = MaterialTheme.typography.titleMedium)
            Text(str(R.string.page_options_note), style = MaterialTheme.typography.bodySmall)

            SwitchRow(str(R.string.page_frame), template.pageFrame) { vm.setFrame(it) }
            SwitchRow(str(R.string.page_grid), vm.gridOn) { vm.gridOn = it }
            Text(str(R.string.page_grid_note), style = MaterialTheme.typography.bodySmall)

            Spacer(Modifier.height(12.dp))
            Text(str(R.string.page_feed_n, template.feedMm), style = MaterialTheme.typography.titleSmall)
            Slider(
                value = template.feedMm.toFloat(),
                onValueChange = { AdminIdle.touch();
                    vm.beginGesture()
                    vm.setFeed(it.roundToInt())
                },
                onValueChangeFinished = { vm.endGesture() },
                valueRange = 0f..ReceiptTemplate.MAX_FEED_MM.toFloat()
            )
            Text(str(R.string.page_feed_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Every block in order down the bill: tap one to select it, or move it up or down a place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocksSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val template = vm.template ?: return
    val order = template.elements.sortedWith(compareBy({ it.y }, { it.x }))
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(str(R.string.blocks_list), style = MaterialTheme.typography.titleMedium)
                Text(str(R.string.blocks_list_note), style = MaterialTheme.typography.bodySmall)
            }
            order.forEachIndexed { index, element ->
                val selected = element.id == vm.selectedId
                ListItem(
                    headlineContent = { Text(blockTitle(element)) },
                    supportingContent = { Text(blockDetail(element)) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { vm.moveInOrder(element.id, -1) }, enabled = index > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = str(R.string.move_up))
                            }
                            IconButton(onClick = { vm.moveInOrder(element.id, 1) }, enabled = index < order.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = str(R.string.move_down))
                            }
                        }
                    },
                    colors = if (selected) {
                        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    } else {
                        ListItemDefaults.colors()
                    },
                    modifier = Modifier.clickable {
                        vm.show(context, null) // a block can only be selected while editing
                        vm.selectedId = element.id
                        vm.reveal = element.id
                        onDismiss()
                    }
                )
            }
        }
    }
}

/** What a block shows in the list: its text if it has some, else what kind of block it is. */
private fun blockTitle(e: BillElement): String {
    val text = e.content.replace('\n', ' ').trim().take(32)
    val hasText = e.isText || e.type == ElementType.QR_CODE || e.type == ElementType.BARCODE
    return if (hasText && text.isNotEmpty()) text else e.type.label()
}

private fun blockDetail(e: BillElement): String {
    val parts = buildList {
        add(e.type.label())
        if (e.showWhen != ShowWhen.ALWAYS) add(e.showWhen.label())
        if (e.locked) add(str(R.string.lock_block))
    }
    return parts.joinToString(" \u00B7 ")
}

/** Named designs to keep and come back to, and a design as a file to move to another phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignsSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit, onExport: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    var designs by remember { mutableStateOf(TemplateStore.savedDesigns(context)) }
    var name by rememberSaveable { mutableStateOf("") }
    var replacing by rememberSaveable { mutableStateOf(false) }
    // By name, so the question survives the phone being turned.
    var deletingName by rememberSaveable { mutableStateOf<String?>(null) }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun saveCurrent() {
        val current = vm.template ?: return
        val updated = DesignLibrary.with(designs, name, current, System.currentTimeMillis())
        if (updated == null) {
            toast(str(R.string.designs_full, DesignLibrary.MAX_DESIGNS))
            return
        }
        TemplateStore.setSavedDesigns(context, updated)
        designs = updated
        toast(str(R.string.design_saved_as, DesignLibrary.cleanName(name)))
        name = ""
    }

    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.countsAsUse()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(str(R.string.my_designs), style = MaterialTheme.typography.titleMedium)
                Text(str(R.string.my_designs_note), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { AdminIdle.touch(); name = it.take(DesignLibrary.MAX_NAME) },
                    label = { Text(str(R.string.design_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    enabled = DesignLibrary.cleanName(name).isNotEmpty(),
                    onClick = { if (DesignLibrary.replaces(designs, name)) replacing = true else saveCurrent() }
                ) { Text(str(R.string.save_design)) }
            }

            designs.forEach { design ->
                ListItem(
                    headlineContent = { Text(design.name) },
                    supportingContent = { Text(DateFmt.short(design.savedAt)) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                vm.loadDesign(context, design.template)
                                toast(str(R.string.design_loaded, design.name))
                                onDismiss()
                            }) { Text(str(R.string.use_design)) }
                            IconButton(onClick = { deletingName = design.name }) {
                                Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                            }
                        }
                    }
                )
            }

            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { onDismiss(); onExport() }) { Text(str(R.string.export_design)) }
                OutlinedButton(onClick = { onDismiss(); onImport() }) { Text(str(R.string.import_design)) }
            }
            Text(
                str(R.string.design_file_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }

    if (replacing) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { replacing = false },
            title = { Text(str(R.string.replace_design_q, DesignLibrary.cleanName(name))) },
            text = { Text(str(R.string.replace_design_note)) },
            confirmButton = {
                TextButton(onClick = { replacing = false; saveCurrent() }) { Text(str(R.string.design_replace)) }
            },
            dismissButton = { TextButton(onClick = { replacing = false }) { Text(str(R.string.cancel)) } }
        )
    }

    designs.firstOrNull { it.name == deletingName }?.let { design ->
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { deletingName = null },
            title = { Text(str(R.string.delete_design_q, design.name)) },
            text = { Text(str(R.string.delete_design_note)) },
            confirmButton = {
                TextButton(onClick = {
                    val updated = DesignLibrary.without(designs, design.name)
                    TemplateStore.setSavedDesigns(context, updated)
                    designs = updated
                    deletingName = null
                }) { Text(str(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deletingName = null }) { Text(str(R.string.cancel)) } }
        )
    }
}
