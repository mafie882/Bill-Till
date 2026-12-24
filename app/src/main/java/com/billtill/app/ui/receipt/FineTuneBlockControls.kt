package com.billtill.app.ui.receipt

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.i18n.str

/** How far one tap moves a block, in template units (printer dots). */
private const val STEP = 2f

/**
 * Moves the selected block a little at a time, for placing it more finely than a finger can,
 * and puts it against the margins or across the whole paper.
 */
@Composable
fun FineTuneBlockControls(vm: BillDesignerViewModel) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { vm.nudge(-STEP, 0f) }) {
            Icon(Icons.Default.ChevronLeft, contentDescription = str(R.string.move_left))
        }
        IconButton(onClick = { vm.nudge(STEP, 0f) }) {
            Icon(Icons.Default.ChevronRight, contentDescription = str(R.string.move_right))
        }
        IconButton(onClick = { vm.nudge(0f, -STEP) }) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = str(R.string.move_up))
        }
        IconButton(onClick = { vm.nudge(0f, STEP) }) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = str(R.string.move_down))
        }
        TextButton(onClick = { vm.alignLeft() }) { Text(str(R.string.edge_left)) }
        TextButton(onClick = { vm.centre() }) { Text(str(R.string.centre_block)) }
        TextButton(onClick = { vm.alignRight() }) { Text(str(R.string.edge_right)) }
        TextButton(onClick = { vm.fullWidth() }) { Text(str(R.string.full_width)) }
    }
}
