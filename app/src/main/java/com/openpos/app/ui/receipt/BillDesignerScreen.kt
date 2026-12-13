package com.openpos.app.ui.receipt

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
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
                title = { Text("Bill design") },
                navigationIcon = {
                    IconButton(onClick = { leave() }) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { showFields = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "Fields and footer")
                    }
                    IconButton(onClick = { confirmReset = true }) {
                        Icon(Icons.Default.RestartAlt, contentDescription = "Reset to default")
                    }
                    TextButton(
                        enabled = vm.dirty,
                        onClick = {
                            vm.save(context)
                            android.widget.Toast.makeText(context, "Design saved", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("Save") }
                }
            )
        },
        bottomBar = {
            PropertyBar(
                vm = vm,
                onEditText = { editingText = true },
                onPickLogo = pickLogo,
                onRemoveLogo = { setLogo(null) },
                onAddBlock = { showAdd = true }
            )
        }
    ) { padding ->
        ReceiptCanvas(vm, Modifier.padding(padding).fillMaxSize())
    }

    if (showAdd) AddBlockSheet(vm, onPickLogo = pickLogo, onDismiss = { showAdd = false })
    if (showFields) FieldsSheet(vm, onDismiss = { showFields = false })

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
            title = { Text("Reset to default?") },
            text = { Text("Your saved design is replaced by the default layout right away.") },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; vm.reset(context) }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("The design has changes that aren't saved.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onBack() }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}
