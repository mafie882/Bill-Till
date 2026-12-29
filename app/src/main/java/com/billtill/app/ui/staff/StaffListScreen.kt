package com.billtill.app.ui.staff

import com.billtill.app.ui.common.AdminIdle
import com.billtill.app.ui.common.countsAsUse
import com.billtill.app.util.latinDigits
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.data.Permission
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.data.lastAdminProblem
import com.billtill.app.data.permissionSet
import com.billtill.app.data.permissionsToString
import com.billtill.app.data.pinTakenBy
import com.billtill.app.ui.common.appViewModel

private val roles = listOf("CASHIER", "ADMIN")

/**
 * Manage local, on-device staff PIN accounts. Nothing here is a real
 * login — just a 4+ digit code this app checks against its own local
 * database, so you can tell who rang up a sale.
 *
 * While the PIN lock is on, the last active admin can't be deleted,
 * switched off or made a cashier: nobody could open Settings again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffListScreen(
    requireStaffPin: Boolean,
    loggedInStaffId: Long?,
    onBack: () -> Unit
) {
    val vm = appViewModel { app -> StaffViewModel(app.repository) }
    val staff by vm.staff.collectAsState()
    // The account behind an open dialog is found again by id (a StaffUser can't go in a Bundle).
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editing = staff.firstOrNull { it.id == editingId }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deleting = staff.firstOrNull { it.id == deletingId }

    // After a restore the list may still be loading: wait for it, or an edit of an
    // existing account would open as "New staff" and Save would add a second one.
    if (showEditor && (editingId == null || editing != null)) {
        StaffEditDialog(
            initial = editing,
            allStaff = staff,
            requireStaffPin = requireStaffPin,
            onDismiss = { showEditor = false },
            onSave = {
                vm.saveStaff(it) { showEditor = false }
            }
        )
    }

    deleting?.let { target ->
        val problem = lastAdminProblem(requireStaffPin, staff, target, null)
        AlertDialog(
            modifier = Modifier.countsAsUse(),
            onDismissRequest = { deletingId = null },
            title = { Text(if (problem == null) str(R.string.delete_name_title, target.name) else str(R.string.cant_delete_name, target.name)) },
            text = {
                Text(
                    problem ?: buildString {
                        append(str(R.string.pin_will_stop))
                        if (requireStaffPin && target.id == loggedInStaffId) {
                            append(str(R.string.you_will_be_logged_out, target.name))
                        }
                    }
                )
            },
            confirmButton = {
                if (problem == null) {
                    TextButton(onClick = { vm.deleteStaff(target); deletingId = null }) { Text(str(R.string.delete)) }
                } else {
                    TextButton(onClick = { deletingId = null }) { Text(str(R.string.ok)) }
                }
            },
            dismissButton = {
                if (problem == null) {
                    TextButton(onClick = { deletingId = null }) { Text(str(R.string.cancel)) }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.staff_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = str(R.string.back)) }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editingId = null; showEditor = true }) {
                Icon(Icons.Default.Add, contentDescription = str(R.string.add_staff))
            }
        }
    ) { padding ->
        if (staff.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(str(R.string.no_staff_yet))
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(staff, key = { it.id }) { s ->
                    ListItem(
                        headlineContent = { Text(if (s.id == loggedInStaffId) str(R.string.name_you, s.name) else s.name) },
                        supportingContent = { Text(staffSummary(s)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editingId = s.id; showEditor = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = str(R.string.edit))
                                }
                                IconButton(onClick = { deletingId = s.id }) {
                                    Icon(Icons.Default.Delete, contentDescription = str(R.string.delete))
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun staffSummary(s: StaffUser): String {
    val role = if (s.role == "ADMIN") str(R.string.admin_full_access) else {
        val count = s.permissionSet().count { key -> Permission.all.any { it.first == key } }
        when (count) {
            0 -> str(R.string.cashier_selling_only)
            1 -> str(R.string.cashier_one_extra)
            else -> str(R.string.cashier_extras, count)
        }
    }
    return if (s.isActive) role else str(R.string.switched_off, role)
}

/** A set of permission keys, saved as a list (a Set may not be Bundle-safe). */
private val StringSetSaver: Saver<Set<String>, Any> = listSaver(
    save = { it.toList() },
    restore = { it.toSet() }
)

@Composable
private fun StaffEditDialog(
    initial: StaffUser?,
    allStaff: List<StaffUser>,
    requireStaffPin: Boolean,
    onDismiss: () -> Unit,
    onSave: (StaffUser) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var pin by rememberSaveable { mutableStateOf(initial?.pin ?: "") }
    // The first account is usually the owner's, so suggest admin while there's no active admin.
    var role by rememberSaveable { mutableStateOf(initial?.role ?: if (allStaff.none { it.isActiveAdmin() }) "ADMIN" else "CASHIER") }
    var isActive by rememberSaveable { mutableStateOf(initial?.isActive ?: true) }
    var permissions by rememberSaveable(stateSaver = StringSetSaver) { mutableStateOf<Set<String>>(initial?.permissionSet() ?: emptySet()) }

    val edited = (initial ?: StaffUser(name = "", pin = "")).copy(
        name = name.trim(),
        pin = pin,
        role = role,
        isActive = isActive,
        permissions = permissionsToString(permissions)
    )
    val pinOwner = if (pin.length >= 4) pinTakenBy(allStaff, pin, initial?.id ?: 0L) else null
    val problem = when {
        pinOwner != null -> str(R.string.pin_one_person, pinOwner)
        initial != null -> lastAdminProblem(requireStaffPin, allStaff, initial, edited)
        else -> null
    }

    AlertDialog(
        modifier = Modifier.countsAsUse(),
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) str(R.string.new_staff) else str(R.string.edit_staff)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { AdminIdle.touch(); name = it }, label = { Text(str(R.string.name_required)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    pin, { AdminIdle.touch(); pin = it.latinDigits().filter { c -> c.isDigit() }.take(8) },
                    label = { Text(str(R.string.pin_label)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    roles.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { role = r },
                            label = { Text(if (r == "ADMIN") str(R.string.admin) else str(R.string.cashier)) }
                        )
                    }
                }
                if (initial != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.active_can_login))
                    }
                }
                if (role == "ADMIN") {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        str(R.string.admin_can_everything),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    Text(str(R.string.special_permissions), style = MaterialTheme.typography.labelLarge)
                    Text(
                        str(R.string.cashier_default),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Permission.all.forEach { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = key in permissions,
                                onCheckedChange = { checked ->
                                    permissions = if (checked) permissions + key else permissions - key
                                }
                            )
                        }
                    }
                }
                problem?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && pin.length >= 4 && problem == null,
                onClick = { onSave(edited) }
            ) { Text(str(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        }
    )
}
