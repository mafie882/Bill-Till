package com.billtill.app.ui.receipt

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.receipt.BillData
import com.billtill.app.receipt.BillElement
import com.billtill.app.receipt.BillLayout
import com.billtill.app.receipt.DocData
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.BlockStyles
import com.billtill.app.receipt.BlockOrder
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.PreviewScenario
import com.billtill.app.receipt.ReceiptPreset
import com.billtill.app.receipt.ReceiptPresets
import com.billtill.app.receipt.ReceiptRenderer
import com.billtill.app.receipt.ReceiptTemplate
import com.billtill.app.receipt.TemplateStore
import java.util.UUID
import kotlin.math.abs
import kotlin.math.round

/** The design being edited. Survives rotation; written to storage only on [save]. */
class BillDesignerViewModel : ViewModel() {
    var template by mutableStateOf<ReceiptTemplate?>(null)
        private set
    var renderer by mutableStateOf<ReceiptRenderer?>(null)
        private set
    var selectedId by mutableStateOf<String?>(null)

    /** Which paper is being designed: the sale bill, a money receipt or the quotation. */
    var kind by mutableStateOf(DocKind.SALE_BILL)
        private set
    var dirty by mutableStateOf(false)
        private set

    /** True while the dragged block is snapped to the middle of the paper. */
    var guide by mutableStateOf(false)

    /** Whether the grid is showing and blocks snap to it as they are dragged. Only while editing; not saved. */
    var gridOn by mutableStateOf(false)

    /** How much the preview is magnified: 1 fits the screen width. Only while editing; not saved. */
    var zoom by mutableStateOf(1f)
        private set

    /** The block whose look *Copy style* took, to be put on another block with *Paste style*. */
    var styleSource by mutableStateOf<BillElement?>(null)
        private set

    /** A just-added block the canvas should scroll to. */
    var reveal by mutableStateOf<String?>(null)

    /** The sample bill the design is being looked at with, or null while editing. */
    var scenario by mutableStateOf<PreviewScenario?>(null)
        private set
    /** Draws [scenario]; null while editing. */
    var previewRenderer by mutableStateOf<ReceiptRenderer?>(null)
        private set

    private var undoStack by mutableStateOf(emptyList<ReceiptTemplate>())
    private var redoStack by mutableStateOf(emptyList<ReceiptTemplate>())
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** The design as a drag or slide began, so that the whole gesture is one undo step. */
    private var gestureStart: ReceiptTemplate? = null

    private var logoPath: String? = null
    private var logo: Bitmap? = null

    val selected: BillElement? get() = template?.elements?.firstOrNull { it.id == selectedId }

    fun load(context: Context) {
        if (template != null) return
        refresh(context)
        template = TemplateStore.load(context, kind).normalized()
    }

    /** Moves to another paper's design. Whatever wasn't saved on the paper being left is dropped. */
    fun switchKind(context: Context, value: DocKind) {
        if (value == kind) return
        endGesture()
        kind = value
        template = null
        undoStack = emptyList()
        redoStack = emptyList()
        selectedId = null
        styleSource = null
        scenario = null
        previewRenderer = null
        dirty = false
        load(context)
    }

    /** Re-reads business details, logo and field switches. */
    fun refresh(context: Context) {
        val path = SettingsPrefs.businessLogoPath(context)
        if (path != logoPath) { // decoding is too slow to repeat on every keystroke
            logoPath = path
            logo = BillData.loadLogo(context)
        }
        renderer = ReceiptRenderer(
            if (kind == DocKind.SALE_BILL) BillData.sample(context, logo) else DocData.sample(context, kind, null, logo)
        )
        template = template?.normalized()
        scenario?.let { show(context, it) }
    }

    /** Shows the design as it prints for a sample bill; null goes back to editing. */
    fun show(context: Context, value: PreviewScenario?) {
        previewRenderer = value?.let {
            ReceiptRenderer(
                if (kind == DocKind.SALE_BILL) ReceiptPresets.previewData(context, it, logo)
                else DocData.sample(context, kind, it, logo)
            )
        }
        scenario = value
        if (value != null) selectedId = null
    }

    /** [reflow] also refits heights and pushes blocks down; leave it off mid-drag. */
    fun update(element: BillElement, reflow: Boolean = true) =
        replace(template?.elements.orEmpty().map { if (it.id == element.id) element else it }, reflow)

    /** Drags [start] by ([dx], [dy]). Snaps to the middle of the paper, to the side margins and, with the grid on, to the grid. */
    fun move(start: BillElement, dx: Float, dy: Float, snap: Float) {
        if (start.locked) return
        val paper = template?.widthDp ?: return
        val maxX = (paper - start.width).coerceAtLeast(0f)
        var x = (start.x + dx).coerceIn(0f, maxX)
        var y = (start.y + dy).coerceAtLeast(0f)
        if (gridOn) {
            x = (round(x / GRID_STEP) * GRID_STEP).coerceIn(0f, maxX)
            y = round(y / GRID_STEP) * GRID_STEP
        }
        guide = abs(x + start.width / 2 - paper / 2) < snap
        if (guide) {
            x = maxX / 2
        } else if (abs(x - EDGE) < snap) {
            x = EDGE.coerceAtMost(maxX)
        } else if (abs(x + start.width - (paper - EDGE)) < snap) {
            x = (paper - EDGE - start.width).coerceIn(0f, maxX)
        }
        update(start.copy(x = x, y = y), reflow = false)
    }

    /**
     * Pulls the corner of [start] by ([dx], [dy]). The right edge snaps to the side margin and, with
     * the grid on, the size snaps to the grid, like dragging a block does.
     */
    fun resize(start: BillElement, dx: Float, dy: Float, snap: Float = 0f) {
        if (start.locked) return
        val paper = template?.widthDp ?: return
        val maxWidth = (paper - start.x).coerceAtLeast(32f)
        var width = (start.width + dx).coerceIn(32f, maxWidth)
        var height = when (start.type) {
            ElementType.ITEMS_TABLE -> start.height // follows the number of items
            ElementType.DIVIDER, ElementType.SPACER -> (start.height + dy).coerceAtLeast(8f)
            else -> (start.height + dy).coerceAtLeast(20f)
        }
        if (gridOn) {
            width = (round(width / GRID_STEP) * GRID_STEP).coerceIn(32f, maxWidth)
            if (start.type != ElementType.ITEMS_TABLE) height = round(height / GRID_STEP) * GRID_STEP
        }
        val margin = paper - EDGE - start.x
        if (margin >= 32f && abs(width - margin) < snap) width = margin
        update(start.copy(width = width, height = height), reflow = false)
    }

    fun reflow() = replace(template?.elements.orEmpty(), reflow = true)

    fun nudge(dx: Float, dy: Float) {
        val e = selected ?: return
        if (e.locked) return
        val paper = template?.widthDp ?: return
        val x = (e.x + dx).coerceIn(0f, (paper - e.width).coerceAtLeast(0f))
        update(e.copy(x = x, y = (e.y + dy).coerceAtLeast(0f)), reflow = false)
    }

    fun centre() {
        val e = selected ?: return
        if (e.locked) return
        val paper = template?.widthDp ?: return
        update(e.copy(x = ((paper - e.width) / 2).coerceAtLeast(0f)), reflow = false)
    }

    /** The selected block against the left margin. */
    fun alignLeft() {
        val e = selected ?: return
        if (e.locked) return
        update(e.copy(x = EDGE), reflow = false)
    }

    /** The selected block against the right margin. */
    fun alignRight() {
        val e = selected ?: return
        if (e.locked) return
        val paper = template?.widthDp ?: return
        update(e.copy(x = (paper - EDGE - e.width).coerceAtLeast(0f)), reflow = false)
    }

    /** The selected block as wide as the paper allows, inside the margins. */
    fun fullWidth() {
        val e = selected ?: return
        if (e.locked) return
        val paper = template?.widthDp ?: return
        update(e.copy(x = EDGE, width = (paper - 2 * EDGE).coerceAtLeast(32f)))
    }

    /** Magnifies the preview in steps: fits the screen, one and a half times, twice, and round again. */
    fun cycleZoom() {
        zoom = when {
            zoom < 1.25f -> 1.5f
            zoom < 1.75f -> 2f
            else -> 1f
        }
    }

    /** Remembers how the selected block looks, to put on another one. */
    fun copyStyle() {
        styleSource = selected
    }

    /** Gives the selected block the look that was copied: not its place, size, text or conditions. */
    fun pasteStyle() {
        val from = styleSource ?: return
        val e = selected ?: return
        if (e.locked) return
        update(BlockStyles.apply(from, e))
    }

    /** Trades places with the block above ([direction] below zero) or under it. */
    fun moveInOrder(id: String, direction: Int) {
        endGesture()
        replace(BlockOrder.move(template?.elements.orEmpty(), id, direction), reflow = true)
    }

    /** A border around the whole bill, on or off. */
    fun setFrame(on: Boolean) {
        endGesture()
        val current = template ?: return
        change(current.copy(pageFrame = on))
    }

    /** Extra paper after the bill. A slider calls this many times between [beginGesture] and [endGesture]. */
    fun setFeed(mm: Int) {
        val current = template ?: return
        change(current.copy(feedMm = mm.coerceIn(0, ReceiptTemplate.MAX_FEED_MM)))
    }

    /**
     * Puts a saved or imported design in place of the one on screen, on this
     * phone's paper width. Like any other edit it can be undone, and it isn't stored until [save].
     */
    fun loadDesign(context: Context, design: ReceiptTemplate) {
        endGesture()
        val current = template ?: return
        change(design.sanitized().resizedTo(current.paperWidthMm).normalized())
        selectedId = null
        show(context, null)
    }

    /** Puts [element] under the selected block, or at the end. */
    fun add(element: BillElement) {
        replace(BillLayout.insert(template?.elements.orEmpty(), element, selected), reflow = true)
        selectedId = element.id
        reveal = element.id
    }

    /** A second copy of the selected block, right under it. */
    fun duplicate() {
        val e = selected ?: return
        add(e.copy(id = UUID.randomUUID().toString()))
    }

    fun delete(id: String) {
        replace(BillLayout.collapse(template?.elements.orEmpty(), setOf(id)), reflow = true)
        selectedId = null
    }

    /** Swaps in a ready-made layout. Like any other edit it can be undone, and it isn't stored until [save]. */
    fun applyPreset(context: Context, preset: ReceiptPreset) {
        endGesture()
        val current = template ?: return
        change(ReceiptPresets.build(context, preset, current.paperWidthMm).normalized())
        selectedId = null
        show(context, null)
    }

    fun setPaper(mm: Int) {
        endGesture()
        val current = template ?: return
        if (mm != current.paperWidthMm) change(current.resizedTo(mm).normalized())
    }

    fun undo() {
        endGesture()
        val previous = undoStack.lastOrNull() ?: return
        val current = template ?: return
        undoStack = undoStack.dropLast(1)
        redoStack = redoStack + current
        restore(previous)
    }

    fun redo() {
        endGesture()
        val next = redoStack.lastOrNull() ?: return
        val current = template ?: return
        redoStack = redoStack.dropLast(1)
        undoStack = undoStack + current
        restore(next)
    }

    private fun restore(value: ReceiptTemplate) {
        template = value
        if (value.elements.none { it.id == selectedId }) selectedId = null
        dirty = true
    }

    /** Changes until [endGesture] count as one undo step. */
    fun beginGesture() {
        if (gestureStart == null) gestureStart = template
    }

    fun endGesture() {
        val start = gestureStart ?: return
        gestureStart = null
        if (template != start) record(start)
    }

    private fun record(before: ReceiptTemplate) {
        undoStack = (undoStack + before).takeLast(50)
        redoStack = emptyList()
    }

    fun save(context: Context) {
        template?.let {
            TemplateStore.save(context, it, kind)
            // A design is loaded at the printer's paper width, so the two are saved together.
            SettingsPrefs.setPaperWidthMm(context, it.paperWidthMm)
        }
        dirty = false
    }

    fun reset(context: Context) {
        endGesture()
        // The starting layout is built for the paper on screen, not the one last saved.
        val paper = template?.paperWidthMm ?: SettingsPrefs.paperWidthMm(context)
        template?.let(::record)
        template = TemplateStore.reset(context, paper, kind).normalized()
        selectedId = null
        show(context, null)
        // The starting layout is stored by being cleared; only a paper width not yet saved needs a Save.
        dirty = paper != SettingsPrefs.paperWidthMm(context)
    }

    private fun replace(elements: List<BillElement>, reflow: Boolean) {
        val current = template ?: return
        val next = current.copy(elements = elements, canvasHeightDp = BillLayout.height(elements))
        change(if (reflow) next.normalized() else next)
    }

    private fun change(result: ReceiptTemplate) {
        val current = template ?: return
        if (result == current) return
        if (gestureStart == null) record(current)
        template = result
        dirty = true
    }

    private fun ReceiptTemplate.normalized() = renderer?.normalize(this) ?: this

    private companion object {
        /** The side margin the designs start from. */
        const val EDGE = ReceiptTemplate.SIDE_MARGIN
    }
}
