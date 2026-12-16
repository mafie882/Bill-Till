package com.openpos.app.receipt

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FineTuneBlockControls(
    element: BillElement,
    paperWidth: Float,
    onUpdate: (BillElement) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxX = (paperWidth - element.width).coerceAtLeast(0f)

    fun nudge(dx: Float = 0f, dy: Float = 0f) {
        onUpdate(
            element.copy(
                x = (element.x + dx).coerceIn(0f, maxX),
                y = (element.y + dy).coerceAtLeast(0f)
            )
        )
    }

    fun centerHorizontally() {
        onUpdate(element.copy(x = ((paperWidth - element.width) / 2f).coerceIn(0f, maxX)))
    }

    Surface(
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Position (${element.x.roundToInt()}, ${element.y.roundToInt()})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = ::centerHorizontally,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Center X", style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = { nudge(dx = -4f) }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Move left 4")
                    Text("-4", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { nudge(dx = -1f) }) {
                    Text("-1", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { nudge(dx = 1f) }) {
                    Text("+1", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { nudge(dx = 4f) }) {
                    Text("+4", style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.Default.ChevronRight, contentDescription = "Move right 4")
                }
                OutlinedButton(onClick = { nudge(dy = -4f) }) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up 4", modifier = Modifier.size(16.dp))
                    Text("Up", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { nudge(dy = 4f) }) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down 4", modifier = Modifier.size(16.dp))
                    Text("Down", style = MaterialTheme.typography.labelMedium)
                }
            }

            Text(
                text = "Frame / Shape",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ElementShape.entries.forEach { shape ->
                    FilterChip(
                        selected = element.shape == shape,
                        onClick = { onUpdate(element.copy(shape = shape)) },
                        label = {
                            Text(
                                text = shape.name.replace('_', ' ').lowercase()
                                    .replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }

            if (element.shape != ElementShape.NONE || element.type == ElementType.DIVIDER) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Stroke ${element.borderWidth.roundToInt()}pt",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.width(76.dp)
                    )
                    Slider(
                        value = element.borderWidth.coerceIn(1f, 8f),
                        onValueChange = { onUpdate(element.copy(borderWidth = it)) },
                        valueRange = 1f..8f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
