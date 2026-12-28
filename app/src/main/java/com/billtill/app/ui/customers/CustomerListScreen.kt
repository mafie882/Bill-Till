package com.billtill.app.ui.customers

import com.billtill.app.util.latinDigits
import androidx.compose.runtime.saveable.rememberSaveable
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.data.entity.Customer
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.ui.common.appViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerListScreen(
    onBack: () -> Unit,
    onOpenCustomer: (Long) -> Unit,
    canDelete: Boolean
) {
    val vm = appViewModel { app -> CustomerViewModel(app.repository) }
    val customers by vm.customers.collectAsState()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Customer?>(null) }
    var searchText by rememberSaveable { mutableStateOf("") }
    val filteredCustomers = remember(customers, searchText) {
        if (searchText.isBlank()) {
            customers
        } else {
            val q = searchText.latinDigits().trim().lowercase()
            customers.filter {
                it.name.latinDigits().lowercase().contains(q) ||
                    (it.phone?.latinDigits()?.lowercase()?.contains(q) == true) ||
                    (it.email?.lowercase()?.contains(q) == true)
            }
        }
    }

    if (showAddDialog) {
        CustomerEditDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = { customer ->
                vm.saveCustomer(customer)
                showAddDialog = false
            }
        )
    }

    deleting?.takeIf { canDelete }?.let { customer ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_name_title, customer.name),
            message = str(R.string.delete_customer_explain),
            onDismiss = { deleting = null },
            onConfirm = { vm.deleteCustomer(customer) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.customers)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = str(R.string.add_customer))
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (customers.isNotEmpty()) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    label = { Text(str(R.string.search_name_phone_email)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 4.dp)
                )
            }
            if (customers.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_customers_yet))
                }
            } else if (filteredCustomers.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_customers_match_search, searchText))
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(filteredCustomers, key = { it.id }) { customer ->
                        ListItem(
                            headlineContent = { Text(customer.name, fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                val sub = listOfNotNull(customer.phone, customer.email).joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub)
                            },
                            trailingContent = if (canDelete) {
                                {
                                    IconButton(onClick = { deleting = customer }) {
                                        Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                                    }
                                }
                            } else null,
                            modifier = Modifier.clickable { onOpenCustomer(customer.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun CustomerEditDialog(
    initial: Customer?,
    onDismiss: () -> Unit,
    onSave: (Customer) -> Unit
) {
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var phone by rememberSaveable(initial?.id) { mutableStateOf(initial?.phone ?: "") }
    var email by rememberSaveable(initial?.id) { mutableStateOf(initial?.email ?: "") }
    var note by rememberSaveable(initial?.id) { mutableStateOf(initial?.note ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) str(R.string.new_customer) else str(R.string.edit_customer)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(str(R.string.name_required)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(phone, { phone = it }, label = { Text(str(R.string.phone)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(email, { email = it }, label = { Text(str(R.string.email)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it }, label = { Text(str(R.string.note)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: Customer(name = "")).copy(
                            name = name.trim(),
                            phone = phone.trim().ifBlank { null },
                            email = email.trim().ifBlank { null },
                            note = note.trim().ifBlank { null }
                        )
                    )
                }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
