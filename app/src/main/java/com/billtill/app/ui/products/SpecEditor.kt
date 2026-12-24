package com.billtill.app.ui.products

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.Gauges
import com.billtill.app.data.LengthUnit
import com.billtill.app.data.METRES_PER_FOOT
import com.billtill.app.data.Material
import com.billtill.app.data.Shape
import com.billtill.app.data.SpecCodec
import com.billtill.app.data.SpecForm
import com.billtill.app.data.WeightPer
import com.billtill.app.data.lengthUnitOf
import com.billtill.app.data.sizeKgPerMetre
import com.billtill.app.i18n.str
import com.billtill.app.util.qtyText

internal fun shapeLabel(shape: Shape): Int = when (shape) {
    Shape.SHEET -> R.string.shape_sheet
    Shape.FLAT -> R.string.shape_flat
    Shape.ROUND_PIPE -> R.string.shape_round_pipe
    Shape.BOX_PIPE -> R.string.shape_box_pipe
    Shape.ANGLE -> R.string.shape_angle
    Shape.ROD -> R.string.shape_rod
    Shape.SQUARE_BAR -> R.string.shape_square_bar
    Shape.OTHER -> R.string.shape_other
}

private fun materialLabel(material: Material): Int = when (material) {
    Material.MS -> R.string.material_ms
    Material.GI -> R.string.material_gi
    Material.SS -> R.string.material_ss
    Material.ALUMINIUM -> R.string.material_aluminium
    Material.COPPER -> R.string.material_copper
    Material.BRASS -> R.string.material_brass
}

private fun weightPerLabel(per: WeightPer): Int = when (per) {
    WeightPer.PIECE -> R.string.per_piece
    WeightPer.FOOT -> R.string.per_foot
    WeightPer.METRE -> R.string.per_metre
    WeightPer.SQFT -> R.string.per_sqft
}

/** A row of choices that scrolls sideways when it doesn't fit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Choices(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
internal fun NumberField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

/** A length in feet may be typed as 8'6", which the number keyboard can't do. */
@Composable
internal fun SizeField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier)
}

private fun threeDecimals(value: Double) = (Math.round(value * 1000) / 1000.0).qtyText()

/** The "Weight and size" part of the product edit screen. */
@Composable
fun SpecEditor(form: SpecForm, onChange: (SpecForm) -> Unit) {
    val shape = Shape.values().firstOrNull { it.name == form.shape } ?: Shape.OTHER
    val widthIn = lengthUnitOf(form.widthUnit)
    val lengthIn = lengthUnitOf(form.lengthUnit)
    var pickGauge by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(str(R.string.weight_and_size), style = MaterialTheme.typography.titleMedium)
        Text(str(R.string.weight_and_size_hint), style = MaterialTheme.typography.bodySmall)
        Choices(Shape.values().toList(), shape, { str(shapeLabel(it)) }) { picked ->
            // Sheets are measured in feet, sections in mm, until something is typed.
            val unit = if (picked == Shape.SHEET) LengthUnit.FT else LengthUnit.MM
            onChange(
                form.copy(
                    shape = picked.name,
                    widthUnit = if (form.width.isBlank() && form.height.isBlank()) unit.name else form.widthUnit
                )
            )
        }

        if (shape != Shape.OTHER) {
            Choices(
                Material.values().toList(),
                Material.values().firstOrNull { it.name == form.material },
                { str(materialLabel(it)) }
            ) { onChange(form.copy(material = it.name)) }

            if (shape != Shape.ROD && shape != Shape.SQUARE_BAR) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        form.thickness, str(R.string.thickness_mm),
                        { onChange(form.copy(thickness = it)) }, Modifier.weight(1f)
                    )
                    TextButton(onClick = { pickGauge = true }) { Text(str(R.string.from_gauge)) }
                }
            }

            val widthName = when (shape) {
                Shape.ROUND_PIPE -> R.string.outer_diameter
                Shape.ROD -> R.string.diameter
                Shape.BOX_PIPE, Shape.ANGLE -> R.string.side_a
                Shape.SQUARE_BAR -> R.string.side
                else -> R.string.width
            }
            Choices(LengthUnit.values().toList(), widthIn, { it.label }) { onChange(form.copy(widthUnit = it.name)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SizeField(
                    form.width, "${str(widthName)} (${widthIn.label})",
                    { onChange(form.copy(width = it)) }, Modifier.weight(1f)
                )
                if (shape == Shape.BOX_PIPE || shape == Shape.ANGLE) {
                    SizeField(
                        form.height, "${str(R.string.side_b)} (${widthIn.label})",
                        { onChange(form.copy(height = it)) }, Modifier.weight(1f)
                    )
                }
            }
        }

        Choices(LengthUnit.values().toList(), lengthIn, { it.label }) { onChange(form.copy(lengthUnit = it.name)) }
        SizeField(
            form.length, "${str(R.string.standard_length)} (${lengthIn.label})",
            { onChange(form.copy(length = it)) }, Modifier.fillMaxWidth()
        )

        NumberField(form.ownKg, str(R.string.own_weight_kg), { onChange(form.copy(ownKg = it)) }, Modifier.fillMaxWidth())
        Choices(
            WeightPer.values().toList(),
            WeightPer.values().firstOrNull { it.name == form.ownKgPer },
            { str(weightPerLabel(it)) }
        ) { onChange(form.copy(ownKgPer = it.name)) }

        val calculated = SpecCodec.decode(form.toJson())?.let { sizeKgPerMetre(it) }
        if (calculated != null) {
            Text(
                str(R.string.calculated_weight, threeDecimals(calculated * METRES_PER_FOOT), threeDecimals(calculated)),
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (shape == Shape.SHEET) {
            OutlinedTextField(
                form.sizes, { onChange(form.copy(sizes = it)) },
                label = { Text(str(R.string.other_sheet_sizes)) }, modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (pickGauge) {
        var useBwg by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pickGauge = false },
            title = { Text(str(R.string.from_gauge)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choices(listOf(false, true), useBwg, { if (it) "BWG" else "SWG" }) { useBwg = it }
                    Gauges.numbers.chunked(4).forEach { row ->
                        Row {
                            row.forEach { gauge ->
                                TextButton(
                                    onClick = {
                                        val mm = if (useBwg) Gauges.bwgMm(gauge) else Gauges.swgMm(gauge)
                                        if (mm != null) onChange(form.copy(thickness = mm.qtyText()))
                                        pickGauge = false
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("$gauge") }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickGauge = false }) { Text(str(R.string.cancel)) } }
        )
    }
}
