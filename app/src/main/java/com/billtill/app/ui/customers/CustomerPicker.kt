package com.billtill.app.ui.customers

import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.CheckoutCustomer
import com.billtill.app.data.entity.Customer
import com.billtill.app.data.outlets.CustomerMerge
import com.billtill.app.ui.cart.CartViewModel
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.SearchUtil

/**
 * Lists saved customers with a search box — type part of a name or phone
 * number to narrow the list, tap one to pick it.
 */
@Composable
fun CustomerPickerDialog(
    customers: List<Customer>,
    onPick: (Customer) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(customers, query) {
        customers.filter { SearchUtil.matchesCustomer(it, query) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.pick_customer)) },
        text = {
            Column {
                if (customers.isNotEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text(str(R.string.search_name_phone)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = str(R.string.clear_search))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                when {
                    customers.isEmpty() ->
                        Text(str(R.string.no_saved_customers))
                    matches.isEmpty() ->
                        Text(str(R.string.no_customers_match, query.trim()))
                    else ->
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(matches, key = { it.id }) { c ->
                                ListItem(
                                    headlineContent = { Text(c.name) },
                                    supportingContent = if (!c.phone.isNullOrBlank()) {
                                        { Text(c.phone) }
                                    } else {
                                        null
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    modifier = Modifier.clickable { onPick(c) }
                                )
                            }
                        }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.close)) }
        }
    )
}

/**
 * The "Customer" box used on the checkout and quotation screens and in the
 * "Hold this order" dialog: type a name freely, or tap the search icon to
 * find a saved customer by name or phone number. Picking one links the
 * sale/quote/held order to that customer.
 */
@Composable
fun CustomerNameField(
    cartViewModel: CartViewModel,
    label: String,
    modifier: Modifier = Modifier,
    onPicked: (Customer) -> Unit = {}
) {
    val customerVm = appViewModel { app -> CustomerViewModel(app.repository) }
    val savedCustomers by customerVm.customers.collectAsState()
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        CustomerPickerDialog(
            customers = savedCustomers,
            onPick = { c ->
                cartViewModel.customerName = c.name
                cartViewModel.customerId = c.id
                showPicker = false
                onPicked(c)
            },
            onDismiss = { showPicker = false }
        )
    }

    val linkedPhone = cartViewModel.customerId?.let { id ->
        savedCustomers.firstOrNull { it.id == id }?.phone
    }

    OutlinedTextField(
        value = cartViewModel.customerName,
        onValueChange = {
            cartViewModel.customerName = it
            cartViewModel.customerId = null // a free-typed name no longer matches a saved customer
        },
        label = { Text(label) },
        singleLine = true,
        supportingText = if (!linkedPhone.isNullOrBlank()) {
            { Text(str(R.string.saved_customer_phone, linkedPhone)) }
        } else {
            null
        },
        trailingIcon = {
            IconButton(onClick = { showPicker = true }) {
                Icon(Icons.Default.Search, contentDescription = str(R.string.search_saved_customers))
            }
        },
        modifier = modifier
    )
}

/**
 * Under the name box at checkout while nobody is picked: the number to save
 * with a new customer, and what will happen when the sale is completed.
 */
@Composable
fun NewCustomerPhoneField(cartViewModel: CartViewModel) {
    val name = cartViewModel.customerName
    if (cartViewModel.customerId != null || name.isBlank()) return
    val customerVm = appViewModel { app -> CustomerViewModel(app.repository) }
    val savedCustomers by customerVm.customers.collectAsState()
    val phone = cartViewModel.customerPhone
    val match = remember(savedCustomers, name, phone) {
        CheckoutCustomer.resolve(
            name, phone,
            savedCustomers.map { CustomerMerge.Known(it.id, it.name, it.phone, it.email, it.note) }
        )
    }

    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = phone,
        onValueChange = { cartViewModel.customerPhone = it },
        label = { Text(str(R.string.customer_phone_optional)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        supportingText = {
            Text(
                when (match) {
                    is CheckoutCustomer.Result.New -> str(R.string.customer_will_be_saved)
                    is CheckoutCustomer.Result.Saved -> {
                        val saved = savedCustomers.firstOrNull { it.id == match.id }?.name.orEmpty()
                        if (match.fillPhone != null) str(R.string.customer_number_will_be_added, saved)
                        else str(R.string.customer_already_saved, saved)
                    }
                    CheckoutCustomer.Result.Unlinked -> str(R.string.customer_name_shared)
                }
            )
        },
        modifier = Modifier.fillMaxWidth()
    )
}
