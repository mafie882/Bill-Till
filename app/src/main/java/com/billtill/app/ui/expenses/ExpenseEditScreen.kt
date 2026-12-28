package com.billtill.app.ui.expenses

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.billtill.app.util.qtyText
import com.billtill.app.util.toAmountOrNull
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.entity.Expense
import com.billtill.app.data.entity.ExpenseCategory
import com.billtill.app.ui.common.ConfirmDeleteDialog
import com.billtill.app.util.Money

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditScreen(expenseId: Long, onDone: () -> Unit) {
    val vm = com.billtill.app.ui.common.appViewModel { app -> ExpenseViewModel(app.repository) }
    val expenses by vm.expenses.collectAsState()
    val categories by vm.categories.collectAsState()
    val existing = remember(expenseId, expenses) { expenses.find { it.id == expenseId } }

    // Saveable, so turning the phone doesn't lose what was typed. A saved
    // expense fills the fields once, when it has loaded.
    var categoryName by rememberSaveable(expenseId) { mutableStateOf("") }
    var amountText by rememberSaveable(expenseId) { mutableStateOf("") }
    var note by rememberSaveable(expenseId) { mutableStateOf("") }
    var formFilled by rememberSaveable(expenseId) { mutableStateOf(false) }
    LaunchedEffect(existing) {
        if (!formFilled && existing != null) {
            categoryName = existing.categoryName
            // Not toString(): that shows 1,50,00,000 as 1.5E7.
            amountText = existing.amount.qtyText()
            note = existing.note ?: ""
            formFilled = true
        }
    }
    var newCategoryText by rememberSaveable { mutableStateOf("") }
    // Why the last press of Save didn't save.
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var deletingCategory by remember { mutableStateOf<ExpenseCategory?>(null) }

    deletingCategory?.let { category ->
        ConfirmDeleteDialog(
            title = str(R.string.delete_category_named_q, category.name),
            message = str(R.string.delete_expense_category_explain),
            onDismiss = { deletingCategory = null },
            onConfirm = {
                vm.deleteCategory(category)
                if (categoryName == category.name) categoryName = ""
            }
        )
    }

    if (confirmDelete && existing != null) {
        ConfirmDeleteDialog(
            title = str(R.string.delete_expense_q),
            message = str(R.string.delete_expense_explain, Money.format(existing.amount), existing.categoryName),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                vm.delete(existing)
                onDone()
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (expenseId == 0L) str(R.string.new_expense) else str(R.string.edit_expense)) },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                        }
                    }
                }
            )
        }
    ) { padding ->
        // Scrolls, so Save can be reached with the phone sideways or with large text.
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(str(R.string.category), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = categoryName == cat.name,
                        onClick = { categoryName = cat.name },
                        label = { Text(cat.name) }
                    )
                }
            }
            categories.firstOrNull { it.name == categoryName }?.let { selected ->
                TextButton(onClick = { deletingCategory = selected }) {
                    Text(str(R.string.delete_category_named, selected.name))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newCategoryText,
                    onValueChange = { newCategoryText = it },
                    label = { Text(str(R.string.new_category)) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    if (newCategoryText.isNotBlank()) {
                        vm.addCategory(newCategoryText.trim())
                        categoryName = newCategoryText.trim()
                        newCategoryText = ""
                    }
                }) { Text(str(R.string.add)) }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text(str(R.string.amount_required)) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(str(R.string.note)) },
                modifier = Modifier.fillMaxWidth()
            )
            problem?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val amount = amountText.toAmountOrNull() ?: 0.0
                    if (saved) return@Button
                    if (amount <= 0.0 || categoryName.isBlank()) {
                        problem = str(R.string.expense_needs_both)
                        return@Button
                    }
                    saved = true
                    vm.save(
                        Expense(
                            id = expenseId,
                            categoryName = categoryName,
                            amount = amount,
                            note = note.ifBlank { null },
                            createdAt = existing?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                    onDone()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(str(R.string.save_expense)) }
        }
    }
}
