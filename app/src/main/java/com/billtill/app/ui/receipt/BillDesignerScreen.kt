package com.billtill.app.ui.receipt

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.ReceiptTemplate
import com.billtill.app.util.ImageStore
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** A design file is a few tens of kilobytes; anything much bigger isn't one. */
private const val MAX_DESIGN_FILE_BYTES = 1_000_000

/** The text in [stream], or null if it is longer than [limit] bytes. */
private fun readLimited(stream: InputStream, limit: Int): String? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > limit) return null
    }
    return out.toString(Charsets.UTF_8.name())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillDesignerScreen(onBack: () -> Unit, vm: BillDesignerViewModel = viewModel()) {
    val context = LocalContext.current
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showFields by rememberSaveable { mutableStateOf(false) }
    var showLayouts by rememberSaveable { mutableStateOf(false) }
    var showStyle by rememberSaveable { mutableStateOf(false) }
    var showBlocks by rememberSaveable { mutableStateOf(false) }
    var showPage by rememberSaveable { mutableStateOf(false) }
    var showDesigns by rememberSaveable { mutableStateOf(false) }
    var editingText by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmWidth by rememberSaveable { mutableStateOf(false) }
    /** The paper chosen while the one on screen has unsaved changes; waits for the owner's answer. */
    var pendingKind by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.load(context) }
    // The text editor belongs to the selected block: with none selected (after the phone was
    // restarted, say) it must not wait and pop up over the next one that is picked.
    LaunchedEffect(editingText, vm.selected) { if (editingText && vm.selected == null) editingText = false }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun setLogo(path: String?) {
        ImageStore.delete(SettingsPrefs.businessLogoPath(context))
        SettingsPrefs.setBusinessLogoPath(context, path)
        vm.refresh(context)
    }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) AdminIdle.touch()
        if (uri != null) ImageStore.copyToInternal(context, uri, ImageStore.BUSINESS_LOGO_DIR)?.let(::setLogo)
    }
    val pickLogo = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    // The design as a file, to keep or to move to another phone. Plain text, like a backup: no network.
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) AdminIdle.touch()
        val json = vm.template?.toJson()
        if (uri != null && json != null) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
            }.getOrDefault(false)
            toast(str(if (saved) R.string.design_exported else R.string.design_export_failed))
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) AdminIdle.touch()
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_DESIGN_FILE_BYTES) }
            }.getOrNull()
            // A file that isn't a design (or has no blocks in it) leaves the design on screen alone.
            val design = text?.let { ReceiptTemplate.fromJson(it) }?.takeIf { it.elements.isNotEmpty() }
            if (design == null) {
                toast(str(R.string.design_import_failed))
            } else {
                vm.loadDesign(context, design)
                toast(str(R.string.design_imported))
            }
        }
    }

    fun chooseKind(kind: DocKind) {
        when {
            kind == vm.kind -> Unit
            vm.dirty -> pendingKind = kind.name
            else -> vm.switchKind(context, kind)
        }
    }

    fun save() {
        vm.save(context)
        toast(str(R.string.design_saved))
    }

    fun leave() {
        if (vm.dirty) confirmDiscard = true else onBack()
    }
    BackHandler { leave() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.bill_design)) },
                navigationIcon = {
                    IconButton(onClick = { leave() }) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = { showFields = true }) {
                        Icon(Icons.Default.Tune, contentDescription = str(R.string.fields_and_footer))
                    }
                    IconButton(onClick = { confirmReset = true }) {
                        Icon(Icons.Default.RestartAlt, contentDescription = str(R.string.reset_to_default))
                    }
                    TextButton(
                        enabled = vm.dirty,
                        onClick = {
                            // Saving a design on other paper changes the width everything prints at: ask first.
                            val mm = vm.template?.paperWidthMm
                            if (mm != null && mm != SettingsPrefs.paperWidthMm(context)) confirmWidth = true else save()
                        }
                    ) { Text(str(R.string.save)) }
                }
            )
        },
        bottomBar = {
            if (vm.scenario == null) {
                PropertyBar(
                    vm = vm,
                    onEditText = { editingText = true },
                    onPickLogo = pickLogo,
                    onRemoveLogo = { setLogo(null) },
                    onAddBlock = { showAdd = true },
                    onStyle = { showStyle = true }
                )
            } else {
                PreviewHint()
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            DesignerToolbar(
                vm,
                onKind = ::chooseKind,
                onLayouts = { showLayouts = true },
                onBlocks = { showBlocks = true },
                onPage = { showPage = true },
                onDesigns = { showDesigns = true }
            )
            ReceiptCanvas(vm, Modifier.weight(1f).fillMaxWidth())
        }
    }

    if (showAdd) AddBlockSheet(vm, onPickLogo = pickLogo, onDismiss = { showAdd = false })
    if (showFields) FieldsSheet(vm, onDismiss = { showFields = false })
    if (showLayouts) LayoutsSheet(vm, onDismiss = { showLayouts = false })
    if (showStyle) BlockStyleSheet(vm, onDismiss = { showStyle = false })
    if (showBlocks) BlocksSheet(vm, onDismiss = { showBlocks = false })
    if (showPage) PageSheet(vm, onDismiss = { showPage = false })
    if (showDesigns) {
        DesignsSheet(
            vm,
            onDismiss = { showDesigns = false },
            onExport = { exporter.launch("BillTill-bill-design.json") },
            onImport = { importer.launch(arrayOf("*/*")) }
        )
    }

    if (editingText) {
        vm.selected?.let { element ->
            TextEditorDialog(
                initial = element.content,
                placeholders = vm.kind.placeholders,
                preview = { vm.renderer?.resolve(it) ?: it },
                onDismiss = { editingText = false },
                onConfirm = { text ->
                    val type = when {
                        element.type == ElementType.QR_CODE || element.type == ElementType.BARCODE -> element.type
                        "{{" in text -> ElementType.DYNAMIC_FIELD
                        else -> ElementType.TEXT
                    }
                    vm.update(element.copy(content = text, type = type))
                    editingText = false
                }
            )
        }
    }

    if (confirmWidth) {
        val mm = vm.template?.paperWidthMm?.toString().orEmpty()
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmWidth = false },
            title = { Text(str(R.string.change_width_q, mm)) },
            text = { Text(str(R.string.change_width_warning, mm)) },
            confirmButton = {
                TextButton(onClick = { confirmWidth = false; save() }) { Text(str(R.string.change_width_save)) }
            },
            dismissButton = { TextButton(onClick = { confirmWidth = false }) { Text(str(R.string.cancel)) } }
        )
    }

    if (confirmReset) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmReset = false },
            title = { Text(str(R.string.reset_to_default_q)) },
            text = { Text(str(R.string.reset_design_warning)) },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; vm.reset(context) }) { Text(str(R.string.reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(str(R.string.cancel)) } }
        )
    }

    pendingKind?.let { name ->
        val next = DocKind.entries.firstOrNull { it.name == name }
        if (next == null) {
            pendingKind = null
        } else {
            AlertDialog(
                modifier = Modifier.countsAsUse(),
                onDismissRequest = { pendingKind = null },
                title = { Text(str(R.string.discard_changes_q)) },
                text = { Text(str(R.string.design_unsaved_switch, str(vm.kind.label))) },
                confirmButton = {
                    TextButton(onClick = { pendingKind = null; vm.switchKind(context, next) }) { Text(str(R.string.discard)) }
                },
                dismissButton = { TextButton(onClick = { pendingKind = null }) { Text(str(R.string.keep_editing)) } }
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { confirmDiscard = false },
            title = { Text(str(R.string.discard_changes_q)) },
            text = { Text(str(R.string.design_unsaved)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onBack() }) { Text(str(R.string.discard)) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(str(R.string.keep_editing)) } }
        )
    }
}
