package com.openpos.app.ui.receipt

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.receipt.BillData
import com.openpos.app.receipt.BillElement
import com.openpos.app.receipt.BillLayout
import com.openpos.app.receipt.ElementType
import com.openpos.app.receipt.PreviewScenario
import com.openpos.app.receipt.ReceiptPreset
import com.openpos.app.receipt.ReceiptPresets
import com.openpos.app.receipt.ReceiptRenderer
import com.openpos.app.receipt.ReceiptTemplate
import com.openpos.app.receipt.TemplateStore
import java.util.UUID
import kotlin.math.abs

/** The design being edited. Survives rotation; written to storage only on [save]. */
class BillDesignerViewModel : ViewModel() {
    var template by mutableStateOf<ReceiptTemplate?>(null)
        private set
    var renderer by mutableStateOf<ReceiptRenderer?>(null)
        private set
    var selectedId by mutableStateOf<String?>(null)
    var dirty by mutableStateOf(false)
        private set

    /** True while the dragged block is snapped to the middle of the paper. */
    var guide by mutableStateOf(false)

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
        template = TemplateStore.load(context).normalized()
    }

    /** Re-reads business details, logo and field switches. */
    fun refresh(context: Context) {
        val path = SettingsPrefs.businessLogoPath(context)
        if (path != logoPath) { // decoding is too slow to repeat on every keystroke
            logoPath = path
            logo = BillData.loadLogo(context)
        }
        renderer = ReceiptRenderer(BillData.sample(context, logo))
        template = template?.normalized()
        scenario?.let { show(context, it) }
    }

    /** Shows the design as it prints for a sample bill; null goes back to editing. */
    fun show(context: Context, value: PreviewScenario?) {
        previewRenderer = value?.let { ReceiptRenderer(ReceiptPresets.previewData(context, it, logo)) }
        scenario = value
        if (value != null) selectedId = null
    }

    /** [reflow] also refits heights and pushes blocks down; leave it off mid-drag. */
    fun update(element: BillElement, reflow: Boolean = true) =
        replace(template?.elements.orEmpty().map { if (it.id == element.id) element else it }, reflow)

    fun move(start: BillElement, dx: Float, dy: Float, snap: Float) {
        val paper = template?.widthDp ?: return
        var x = (start.x + dx).coerceIn(0f, (paper - start.width).coerceAtLeast(0f))
        guide = abs(x + start.width / 2 - paper / 2) < snap
        if (guide) x = (paper - start.width) / 2
        update(start.copy(x = x, y = (start.y + dy).coerceAtLeast(0f)), reflow = false)
    }

    fun resize(start: BillElement, dx: Float, dy: Float) {
        val paper = template?.widthDp ?: return
        val width = (start.width + dx).coerceIn(32f, (paper - start.x).coerceAtLeast(32f))
        val height = when (start.type) {
            ElementType.ITEMS_TABLE -> start.height // follows the number of items
            ElementType.DIVIDER -> (start.height + dy).coerceAtLeast(8f)
            else -> (start.height + dy).coerceAtLeast(20f)
        }
        update(start.copy(width = width, height = height), reflow = false)
    }

    fun reflow() = replace(template?.elements.orEmpty(), reflow = true)

    fun nudge(dx: Float, dy: Float) {
        val e = selected ?: return
        val paper = template?.widthDp ?: return
        val x = (e.x + dx).coerceIn(0f, (paper - e.width).coerceAtLeast(0f))
        update(e.copy(x = x, y = (e.y + dy).coerceAtLeast(0f)), reflow = false)
    }

    fun centre() {
        val e = selected ?: return
        val paper = template?.widthDp ?: return
        update(e.copy(x = ((paper - e.width) / 2).coerceAtLeast(0f)), reflow = false)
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
            TemplateStore.save(context, it)
            // A design is loaded at the printer's paper width, so the two are saved together.
            SettingsPrefs.setPaperWidthMm(context, it.paperWidthMm)
        }
        dirty = false
    }

    fun reset(context: Context) {
        endGesture()
        template?.let(::record)
        template = TemplateStore.reset(context).normalized()
        selectedId = null
        dirty = false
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
}
