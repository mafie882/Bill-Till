package com.openpos.app.ui.receipt

import com.openpos.app.R
import com.openpos.app.i18n.str
import android.net.Uri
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.receipt.ElementType
import com.openpos.app.util.ImageStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillDesignerScreen(onBack: () -> Unit, vm: BillDesignerViewModel = viewModel()) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var showFields by remember { mutableStateOf(false) }
    var showLayouts by remember { mutableStateOf(false) }
    var editingText by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.load(context) }

    fun setLogo(path: String?) {
        ImageStore.delete(SettingsPrefs.businessLogoPath(context))
        SettingsPrefs.setBusinessLogoPath(context, path)
        vm.refresh(context)
    }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) ImageStore.copyToInternal(context, uri, ImageStore.BUSINESS_LOGO_DIR)?.let(::setLogo)
    }
    val pickLogo = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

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
                            vm.save(context)
                            android.widget.Toast.makeText(context, str(R.string.design_saved), android.widget.Toast.LENGTH_SHORT).show()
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
                    onAddBlock = { showAdd = true }
                )
            } else {
                PreviewHint()
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            DesignerToolbar(vm, onLayouts = { showLayouts = true })
            ReceiptCanvas(vm, Modifier.weight(1f).fillMaxWidth())
        }
    }

    if (showAdd) AddBlockSheet(vm, onPickLogo = pickLogo, onDismiss = { showAdd = false })
    if (showFields) FieldsSheet(vm, onDismiss = { showFields = false })
    if (showLayouts) LayoutsSheet(vm, onDismiss = { showLayouts = false })

    if (editingText) {
        vm.selected?.let { element ->
            TextEditorDialog(
                initial = element.content,
                onDismiss = { editingText = false },
                onConfirm = { text ->
                    val type = when {
                        element.type == ElementType.QR_CODE -> element.type
                        "{{" in text -> ElementType.DYNAMIC_FIELD
                        else -> ElementType.TEXT
                    }
                    vm.update(element.copy(content = text, type = type))
                    editingText = false
                }
            )
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(str(R.string.reset_to_default_q)) },
            text = { Text(str(R.string.reset_design_warning)) },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; vm.reset(context) }) { Text(str(R.string.reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(str(R.string.cancel)) } }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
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
