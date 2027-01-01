package com.billtill.app.ui.receipt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.billtill.app.receipt.BillElement
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.ReceiptTemplate

/** Blank space around the paper, in template units, so edge handles stay reachable. */
private const val MARGIN = 20f

/** The grid step, in template units (printer dots): the distance between its lines and what blocks snap to. */
internal const val GRID_STEP = 8f

private enum class Grab { MOVE, RESIZE, DELETE }

/**
 * The live preview: tap to select, drag the selection, pull its corner, tap ✕.
 * With a sample bill chosen it shows the design as that bill prints, read-only.
 */
@Composable
fun ReceiptCanvas(vm: BillDesignerViewModel, modifier: Modifier = Modifier) {
    val template = vm.template ?: return
    val preview = vm.previewRenderer
    val editing = preview == null
    val shown = remember(template, preview) { preview?.layout(template) ?: template }
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error
    val scroll = rememberScrollState()
    val sideScroll = rememberScrollState()

    BoxWithConstraints(modifier) {
        // Pixels per template unit. Zoomed in, the paper is wider than the screen and scrolls sideways.
        val unit = constraints.maxWidth * vm.zoom / (shown.widthDp + 2 * MARGIN)
        val height = with(LocalDensity.current) { ((shown.printHeightDp + 3 * MARGIN) * unit).toDp() }
        val width = with(LocalDensity.current) { ((shown.widthDp + 2 * MARGIN) * unit).toDp() }

        LaunchedEffect(vm.reveal) {
            val element = vm.template?.elements?.firstOrNull { it.id == vm.reveal } ?: return@LaunchedEffect
            withFrameNanos { } // let the taller canvas be measured first
            scroll.animateScrollTo(((element.y - 80) * unit).toInt().coerceAtLeast(0))
            vm.reveal = null
        }

        Canvas(
            Modifier
                .verticalScroll(scroll)
                .horizontalScroll(sideScroll)
                .width(width)
                .height(height)
                .testTag("receipt-canvas")
                .pointerInput(unit, editing) {
                    if (!editing) return@pointerInput
                    val dp = 1.dp.toPx() / unit // one screen dp in template units
                    val reach = 22 * dp
                    val snap = 8 * dp
                    val slop = viewConfiguration.touchSlop / unit
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val point = down.position / unit - Offset(MARGIN, MARGIN)
                        val start = vm.selected
                        val grab = start?.let {
                            // A locked block has no handles and can't be dragged: a touch on it only selects.
                            if (it.locked) return@let null
                            val (close, corner) = handles(it, dp)
                            val toClose = (point - close).getDistance()
                            val toCorner = (point - corner).getDistance()
                            when {
                                toClose < reach && toClose <= toCorner -> Grab.DELETE
                                toCorner < reach -> Grab.RESIZE
                                it.contains(point, 0f) -> Grab.MOVE
                                else -> null
                            }
                        }
                        if (start == null || grab == null) {
                            // A tap selects; a swipe is left to the scroller.
                            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                            up.consume()
                            vm.selectedId = vm.template?.hit(point)?.id
                            return@awaitEachGesture
                        }
                        down.consume()
                        var total = Offset.Zero
                        var dragged = false
                        var released = false
                        vm.beginGesture()
                        try {
                            released = drag(down.id) { change ->
                                total += change.positionChange() / unit
                                change.consume()
                                if (!dragged && total.getDistance() > slop) dragged = true
                                if (dragged && grab == Grab.MOVE) vm.move(start, total.x, total.y, snap)
                                if (dragged && grab == Grab.RESIZE) vm.resize(start, total.x, total.y, snap)
                            }
                            if (dragged && grab == Grab.RESIZE) vm.reflow()
                        } finally {
                            vm.guide = false
                            vm.endGesture()
                        }
                        if (!dragged && released) {
                            if (grab == Grab.DELETE) vm.delete(start.id)
                            // A tap inside a big selected block can pick a smaller one on top of it.
                            if (grab == Grab.MOVE) vm.selectedId = vm.template?.hit(point)?.id
                        }
                    }
                }
        ) {
            val renderer = preview ?: vm.renderer ?: return@Canvas
            val px = 1.dp.toPx() / unit // one screen dp in template units
            withTransform({
                scale(unit, unit, Offset.Zero)
                translate(MARGIN, MARGIN)
            }) {
                drawRect(Color.White, size = Size(shown.widthDp, shown.printHeightDp))
                if (editing && vm.gridOn) {
                    // Every line is a place blocks snap to; every second one is a little darker.
                    val faint = Color(0x14000000)
                    val strong = Color(0x2A000000)
                    var line = 1
                    var gx = GRID_STEP
                    while (gx < shown.widthDp) {
                        drawLine(if (line % 2 == 0) strong else faint, Offset(gx, 0f), Offset(gx, shown.printHeightDp), strokeWidth = px)
                        gx += GRID_STEP
                        line++
                    }
                    line = 1
                    var gy = GRID_STEP
                    while (gy < shown.printHeightDp) {
                        drawLine(if (line % 2 == 0) strong else faint, Offset(0f, gy), Offset(shown.widthDp, gy), strokeWidth = px)
                        gy += GRID_STEP
                        line++
                    }
                }
                drawIntoCanvas { canvas ->
                    renderer.drawFrame(canvas.nativeCanvas, shown)
                    shown.elements.forEach {
                        if (renderer.isHidden(it)) renderer.drawFaded(canvas.nativeCanvas, it)
                        // A sample bill shows the logo in black and white, as the thermal printer gets it.
                        else renderer.draw(canvas.nativeCanvas, it, mono = !editing)
                    }
                }
                if (editing) {
                    // Blocks with nothing to see (spacers) get an outline, so they can be found and tapped.
                    shown.elements.filter { it.type == ElementType.SPACER }.forEach {
                        drawRect(
                            Color.Gray, Offset(it.x, it.y), Size(it.width, it.height),
                            style = Stroke(1.5f * px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * px, 4 * px)))
                        )
                    }
                    // Where the bill ends and the extra paper begins.
                    if (shown.feedMm > 0) {
                        drawLine(
                            Color.Gray, Offset(0f, shown.canvasHeightDp), Offset(shown.widthDp, shown.canvasHeightDp),
                            strokeWidth = 1.5f * px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * px, 5 * px))
                        )
                    }
                }
                if (vm.guide) {
                    val middle = template.widthDp / 2
                    drawLine(
                        Color(0xFFE91E63), Offset(middle, 0f), Offset(middle, template.canvasHeightDp),
                        strokeWidth = 1.5f * px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * px, 4 * px))
                    )
                }
                vm.selected?.let { drawSelection(it, px, accent, danger) }
            }
        }
    }
}

/** Centres of ✕ (top right) and the resize dot (bottom right), spread apart on thin blocks. */
private fun handles(e: BillElement, dp: Float): Pair<Offset, Offset> {
    val spread = ((32 * dp - e.height) / 2).coerceAtLeast(0f)
    return Offset(e.x + e.width, e.y - spread) to Offset(e.x + e.width, e.y + e.height + spread)
}

private fun DrawScope.drawSelection(e: BillElement, px: Float, accent: Color, danger: Color) {
    if (e.locked) {
        // Dashed and without handles: it can't be moved, resized or removed until it is unlocked.
        drawRect(
            accent, Offset(e.x, e.y), Size(e.width, e.height),
            style = Stroke(2 * px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * px, 4 * px)))
        )
        return
    }
    drawRect(accent, Offset(e.x, e.y), Size(e.width, e.height), style = Stroke(2 * px))

    val (close, corner) = handles(e, px)
    drawCircle(Color.White, 10 * px, corner)
    drawCircle(accent, 8 * px, corner)

    val arm = 4 * px
    drawCircle(danger, 11 * px, close)
    drawLine(Color.White, close - Offset(arm, arm), close + Offset(arm, arm), strokeWidth = 2 * px)
    drawLine(Color.White, close + Offset(-arm, arm), close + Offset(arm, -arm), strokeWidth = 2 * px)
}

private fun BillElement.contains(point: Offset, slack: Float): Boolean =
    point.x in x - slack..x + width + slack && point.y in y - slack..y + height + slack

/** The smallest block under the finger, with a little slack for thin dividers. */
private fun ReceiptTemplate.hit(point: Offset): BillElement? =
    elements.filter { it.contains(point, 4f) }.minByOrNull { it.width * it.height }
