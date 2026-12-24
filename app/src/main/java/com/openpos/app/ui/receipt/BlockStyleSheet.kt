package com.openpos.app.ui.receipt

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openpos.app.receipt.BillElement
import com.openpos.app.receipt.BillFontStyle
import com.openpos.app.R
import com.openpos.app.i18n.str
import com.openpos.app.receipt.BillFontFamily
import com.openpos.app.receipt.BillVAlign
import com.openpos.app.receipt.ReceiptRenderer
import com.openpos.app.receipt.withFamily
import com.openpos.app.receipt.ElementShape
import com.openpos.app.receipt.ElementType
import com.openpos.app.receipt.LineStyle
import com.openpos.app.receipt.ShowWhen
import com.openpos.app.receipt.TableLayout
import com.openpos.app.receipt.TextCase
import java.util.Locale
import kotlin.math.roundToInt

/** Everything else about the selected block: type, spacing, table columns, when it prints, lock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockStyleSheet(vm: BillDesignerViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            val e = vm.selected
            if (e == null) {
                Text(str(R.string.style_pick_block), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(str(R.string.style_title, e.type.label()), style = MaterialTheme.typography.titleMedium)

                if (e.isText || e.type == ElementType.ITEMS_TABLE) {
                    // This sheet covers the bill, so the block is shown here as it prints.
                    vm.renderer?.let { BlockPreview(it, e) }
                    ChoiceRow(str(R.string.style_family), BillFontFamily.entries, e.fontFamily, { it.label() }) {
                        vm.update(e.withFamily(it))
                    }
                    // A line in this block's own typeface (built the way the printer builds it), so the
                    // owner can see on this phone whether the font and the Bangla letters are drawn.
                    Text(
                        str(R.string.font_sample),
                        fontSize = 22.sp,
                        fontFamily = FontFamily(sampleTypeface(e)),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Text(str(R.string.style_family_note), style = MaterialTheme.typography.bodySmall)
                }

                if (e.isText || e.type == ElementType.ITEMS_TABLE) {
                    ChoiceRow(str(R.string.style_case), TextCase.entries, e.textCase, { it.label() }) {
                        vm.update(e.copy(textCase = it))
                    }
                    SectionTitle(str(R.string.style_decoration))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = e.underline,
                            onClick = { vm.update(e.copy(underline = !e.underline)) },
                            label = { Text(str(R.string.style_underline)) }
                        )
                        FilterChip(
                            selected = e.strikethrough,
                            onClick = { vm.update(e.copy(strikethrough = !e.strikethrough)) },
                            label = { Text(str(R.string.style_strikethrough)) }
                        )
                    }
                    SliderRow(
                        str(R.string.style_letter_spacing_n, (e.letterSpacing * 100).roundToInt()),
                        e.letterSpacing, 0f..0.3f, vm
                    ) { vm.update(e.copy(letterSpacing = it), reflow = false) }
                    SliderRow(
                        str(R.string.style_line_spacing_n, String.format(Locale.US, "%.1f", e.lineSpacing)),
                        e.lineSpacing, 1f..2f, vm
                    ) { vm.update(e.copy(lineSpacing = it), reflow = false) }
                    if (e.isText) {
                        ChoiceRow(str(R.string.style_valign), BillVAlign.entries, e.verticalAlign, { it.label() }) {
                            vm.update(e.copy(verticalAlign = it))
                        }
                    }
                }

                if (e.type == ElementType.ITEMS_TABLE) {
                    ChoiceRow(str(R.string.style_table_layout), TableLayout.entries, e.tableLayout, { it.label() }) {
                        vm.update(e.copy(tableLayout = it))
                    }
                    SwitchRow(str(R.string.style_serial), e.serialNumbers) { vm.update(e.copy(serialNumbers = it)) }
                    SwitchRow(str(R.string.style_header), e.tableHeader) { vm.update(e.copy(tableHeader = it)) }
                }

                if (e.type == ElementType.BARCODE) {
                    SwitchRow(str(R.string.barcode_caption), e.caption) { vm.update(e.copy(caption = it)) }
                    Text(str(R.string.barcode_note), style = MaterialTheme.typography.bodySmall)
                }

                if (e.type == ElementType.DIVIDER) {
                    ChoiceRow(str(R.string.style_line), LineStyle.entries, e.lineKind, { it.label() }) {
                        vm.update(e.copy(lineStyle = it, shape = ElementShape.NONE))
                    }
                }

                ChoiceRow(str(R.string.style_show_when), ShowWhen.entries, e.showWhen, { it.label() }) {
                    vm.update(e.copy(showWhen = it))
                }
                Text(str(R.string.style_show_when_note), style = MaterialTheme.typography.bodySmall)

                SwitchRow(str(R.string.lock_block), e.locked) { vm.update(e.copy(locked = it), reflow = false) }
                Text(str(R.string.lock_block_note), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The selected block alone, drawn by the bill's own renderer on white paper. */
@Composable
private fun BlockPreview(renderer: ReceiptRenderer, e: BillElement) {
    if (e.width <= 0f || e.height <= 0f) return
    Canvas(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .aspectRatio((e.width / e.height).coerceAtLeast(1.5f))
            .background(Color.White)
            .clipToBounds()
    ) {
        val scale = minOf(size.width / e.width, size.height / e.height)
        drawIntoCanvas { canvas ->
            val paper = canvas.nativeCanvas
            paper.save()
            paper.scale(scale, scale)
            paper.translate(-e.x, -e.y)
            if (renderer.isHidden(e)) renderer.drawFaded(paper, e) else renderer.draw(paper, e)
            paper.restore()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

/** A title and a scrolling row of choices, one picked. */
@Composable
private fun <T> ChoiceRow(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    SectionTitle(title)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onPick(option) }, label = { Text(label(option)) })
        }
    }
}

/** A label with a switch at the end of the line. */
@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** A titled slider whose whole drag is one undo step. [onChange] gets each value as it is dragged. */
@Composable
private fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    vm: BillDesignerViewModel,
    onChange: (Float) -> Unit
) {
    SectionTitle(title)
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = {
            vm.beginGesture()
            onChange(it)
        },
        onValueChangeFinished = {
            vm.reflow()
            vm.endGesture()
        },
        valueRange = range
    )
}

/** The same typeface the renderer picks for this block (see `ReceiptRenderer.paint`). */
private fun sampleTypeface(e: BillElement): Typeface {
    val style = when (e.fontStyle) {
        BillFontStyle.BOLD -> Typeface.BOLD
        BillFontStyle.ITALIC -> Typeface.ITALIC
        BillFontStyle.BOLD_ITALIC -> Typeface.BOLD_ITALIC
        else -> Typeface.NORMAL
    }
    return when {
        e.fontStyle == BillFontStyle.MONOSPACE -> Typeface.create(Typeface.MONOSPACE, style)
        e.fontFamily == BillFontFamily.SERIF -> Typeface.create("serif", style)
        e.fontFamily == BillFontFamily.CONDENSED -> Typeface.create("sans-serif-condensed", style)
        e.fontFamily == BillFontFamily.CURSIVE -> Typeface.create("cursive", style)
        else -> Typeface.create(Typeface.DEFAULT, style)
    }
}
