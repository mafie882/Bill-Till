package com.billtill.app.ui.customers

import androidx.compose.runtime.saveable.rememberSaveable
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.data.entity.Customer
import com.billtill.app.data.entity.Sale
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    customerId: Long,
    onBack: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    canEdit: Boolean
) {
    val vm = appViewModel { app -> CustomerViewModel(app.repository) }
    var customer by remember { mutableStateOf<Customer?>(null) }
    var sales by remember { mutableStateOf<List<Sale>>(emptyList()) }
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(customerId, refreshTrigger) {
        customer = vm.getCustomer(customerId)
        sales = vm.salesFor(customerId).sortedByDescending { it.createdAt }
    }

    // Not until the customer is loaded: without one the dialog would add a new customer.
    if (canEdit && showEditDialog && customer != null) {
        CustomerEditDialog(
            initial = customer,
            onDismiss = { showEditDialog = false },
            onSave = {
                vm.saveCustomer(it) {
                    showEditDialog = false
                    refreshTrigger++
                }
            }
        )
    }

    val totalSpent = sales.filter { !it.isVoided }.sumOf { it.total - it.refundedAmount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(customer?.name ?: str(R.string.customer)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                },
                actions = {
                    if (canEdit) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = str(R.string.edit))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            customer?.let { c ->
                Column(Modifier.padding(16.dp)) {
                    val contact = listOfNotNull(c.phone, c.email).joinToString(" · ")
                    if (contact.isNotBlank()) Text(contact, style = MaterialTheme.typography.bodyMedium)
                    if (!c.note.isNullOrBlank()) Text(c.note, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        str(R.string.lifetime_spend, Money.format(totalSpent), sales.count { !it.isVoided }),
                        fontWeight = FontWeight.Medium
                    )
                }
                HorizontalDivider()
            }
            if (sales.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(str(R.string.no_sales_for_customer))
                }
            } else {
                LazyColumn {
                    items(sales, key = { it.id }) { sale ->
                        ListItem(
                            headlineContent = { Text(sale.invoiceNo, fontWeight = FontWeight.Medium) },
                            supportingContent = { Text(DateFmt.full(sale.createdAt)) },
                            trailingContent = {
                                if (sale.isVoided) {
                                    Text(str(R.string.void_word), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                } else {
                                    Text(Money.format(sale.total - sale.refundedAmount), fontWeight = FontWeight.Bold)
                                }
                            },
                            modifier = Modifier.clickable { onOpenReceipt(sale.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
