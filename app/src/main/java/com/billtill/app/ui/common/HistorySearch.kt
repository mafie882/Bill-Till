package com.billtill.app.ui.common

import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.billtill.app.util.DateFmt

/** An inclusive range of local time, from the first to the last millisecond of the picked days. */
data class DateRange(val fromMillis: Long, val toMillis: Long)

/**
 * What the person has typed / picked on a history screen. Kept in
 * rememberSaveable (see [HistorySearchState.Saver]) so the search is still
 * there after opening a receipt and coming back.
 */
class HistorySearchState(
    initialQuery: String = "",
    initialFrom: Long? = null,
    initialTo: Long? = null
) {
    var query by mutableStateOf(initialQuery)
    var from by mutableStateOf(initialFrom)
    var to by mutableStateOf(initialTo)

    val range: DateRange?
        get() {
            val f = from
            val t = to
            return if (f != null && t != null) DateRange(f, t) else null
        }

    fun setRange(range: DateRange?) {
        from = range?.fromMillis
        to = range?.toMillis
    }

    /** True when nothing is being searched or filtered. */
    val isEmpty: Boolean get() = query.isBlank() && range == null

    fun dateMatches(millis: Long): Boolean {
        val r = range ?: return true
        return millis >= r.fromMillis && millis <= r.toMillis
    }

    companion object {
        val Saver: Saver<HistorySearchState, Any> = listSaver<HistorySearchState, Any?>(
            save = { listOf(it.query, it.from, it.to) },
            restore = { HistorySearchState(it[0] as String, it[1] as Long?, it[2] as Long?) }
        )
    }
}

private fun rangeLabel(range: DateRange): String {
    val from = DateFmt.day(range.fromMillis)
    val to = DateFmt.day(range.toMillis)
    return if (from == to) from else "$from – $to"
}

/** A search box with a calendar button; a chip under it shows (and clears) the picked dates. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySearchBar(
    state: HistorySearchState,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedStartDateMillis != null,
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        val end = pickerState.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            state.setRange(
                                DateRange(
                                    DateFmt.localDayStartFromUtc(start),
                                    DateFmt.localDayEndFromUtc(end)
                                )
                            )
                        }
                        showPicker = false
                    }
                ) { Text(str(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(str(R.string.cancel)) }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                modifier = Modifier.height(500.dp)
            )
        }
    }

    Column(modifier) {
        OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            singleLine = true,
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                Row {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { state.query = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = str(R.string.clear_search))
                        }
                    }
                    IconButton(onClick = { showPicker = true }) {
                        Icon(Icons.Default.DateRange, contentDescription = str(R.string.filter_by_date))
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
        state.range?.let { range ->
            FilterChip(
                selected = true,
                onClick = { state.setRange(null) },
                label = { Text(rangeLabel(range)) },
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = str(R.string.clear_date_filter),
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
            )
        }
    }
}
