package com.billtill.app.ui.categories

import androidx.compose.runtime.saveable.rememberSaveable
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.billtill.app.data.entity.Category
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.ui.common.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(onBack: () -> Unit) {
    val vm = appViewModel { app -> CategoryViewModel(app.repository) }
    val categories by vm.categories.collectAsState()
    var newName by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Category?>(null) }

    deleting?.let { category ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_item_q, category.name),
            message = str(R.string.delete_category_explain),
            onDismiss = { deleting = null },
            onConfirm = { vm.delete(category) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.categories)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(str(R.string.new_category_name)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (newName.isNotBlank()) {
                        vm.save(Category(name = newName.trim(), sortOrder = categories.size))
                        newName = ""
                    }
                }) { Text(str(R.string.add)) }
            }

            Spacer(Modifier.height(16.dp))

            if (categories.isEmpty()) {
                Text(str(R.string.no_categories))
            } else {
                LazyColumn {
                    items(categories, key = { it.id }) { category ->
                        ListItem(
                            headlineContent = { Text(category.name) },
                            trailingContent = {
                                IconButton(onClick = { deleting = category }) {
                                    Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
