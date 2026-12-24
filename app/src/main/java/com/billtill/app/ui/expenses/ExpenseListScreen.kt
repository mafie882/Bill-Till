package com.billtill.app.ui.expenses

import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.billtill.app.ui.common.appViewModel
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money

/** "Expenses" on the Money screen. */
@Composable
fun ExpensesTab(onAdd: () -> Unit, onEdit: (Long) -> Unit) {
    val vm = appViewModel { app -> ExpenseViewModel(app.repository) }
    val expenses by vm.expenses.collectAsState()

    Box(Modifier.fillMaxSize()) {
        if (expenses.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(str(R.string.no_expenses_tap))
            }
        } else {
            LazyColumn {
                items(expenses, key = { it.id }) { expense ->
                    ListItem(
                        headlineContent = { Text(expense.categoryName, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Text(expense.note?.takeIf { it.isNotBlank() } ?: DateFmt.day(expense.createdAt))
                        },
                        trailingContent = { Text(Money.format(expense.amount), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.clickable { onEdit(expense.id) }
                    )
                    HorizontalDivider()
                }
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = str(R.string.add_expense))
        }
    }
}
