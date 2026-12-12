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
import com.openpos.app.receipt.ReceiptRenderer
import com.openpos.app.receipt.ReceiptTemplate
import com.openpos.app.receipt.TemplateStore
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

    /** Puts [element] under the selected block, or at the end. */
    fun add(element: BillElement) {
        replace(BillLayout.insert(template?.elements.orEmpty(), element, selected), reflow = true)
        selectedId = element.id
        reveal = element.id
    }

    fun delete(id: String) {
        replace(BillLayout.collapse(template?.elements.orEmpty(), setOf(id)), reflow = true)
        selectedId = null
    }

    fun save(context: Context) {
        template?.let { TemplateStore.save(context, it) }
        dirty = false
    }

    fun reset(context: Context) {
        template = TemplateStore.reset(context).normalized()
        selectedId = null
        dirty = false
    }

    private fun replace(elements: List<BillElement>, reflow: Boolean) {
        val current = template ?: return
        val next = current.copy(elements = elements, canvasHeightDp = BillLayout.height(elements))
        val result = if (reflow) next.normalized() else next
        if (result != current) {
            template = result
            dirty = true
        }
    }

    private fun ReceiptTemplate.normalized() = renderer?.normalize(this) ?: this
}
