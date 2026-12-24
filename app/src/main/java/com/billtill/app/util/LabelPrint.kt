package com.billtill.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.billtill.app.data.LabelCode
import com.billtill.app.data.LabelRules
import java.io.FileOutputStream
import kotlin.math.ceil

/** One product's label and how many of it to print. A blank [name] or [price] is left off. */
data class ProductLabel(val code: String, val name: String, val price: String, val copies: Int)

/**
 * Draws product labels, and prints them on the thermal printer or on full
 * pages. All sizes are printer dots (8 to the millimetre).
 */
object LabelPrint {
    private const val WIDTH = LabelRules.LABEL_WIDTH
    private const val PAD = 8f
    private const val NAME_HEIGHT = 64f
    private const val BAR_HEIGHT = 88f
    private const val QR_SIDE = 200f
    private const val CODE_HEIGHT = 30f
    private const val PRICE_HEIGHT = 40f

    /** Room below a thermal label for the dashed line to cut along. */
    private const val CUT_SPACE = 24

    /** Labels of one print job are all the same height. */
    private fun height(labels: List<ProductLabel>, type: LabelCode): Float =
        PAD + (if (labels.any { it.name.isNotBlank() }) NAME_HEIGHT else 0f) +
            (if (type == LabelCode.BARCODE) BAR_HEIGHT else QR_SIDE) + CODE_HEIGHT +
            (if (labels.any { it.price.isNotBlank() }) PRICE_HEIGHT else 0f) + PAD

    private fun textPaint(size: Float, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    /** [text] centred across the label from [top], cut off with "…" after [maxLines]. */
    private fun Canvas.centred(text: String, paint: TextPaint, top: Float, maxLines: Int) {
        val width = WIDTH - 2 * PAD.toInt()
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        save()
        translate(PAD, top)
        layout.draw(this)
        restore()
    }

    private fun draw(canvas: Canvas, label: ProductLabel, type: LabelCode, hasName: Boolean) {
        val ink = Paint().apply { color = Color.BLACK }
        var top = PAD
        if (hasName) {
            canvas.centred(label.name, textPaint(24f, true), top, 2)
            top += NAME_HEIGHT
        }
        if (type == LabelCode.BARCODE) {
            LabelRules.barcodeBars(label.code)?.let { bars ->
                // Whole dots per bar keep the code sharp on paper.
                val module = (WIDTH - 2 * LabelRules.QUIET_ZONE) / bars.size
                val left = (WIDTH - module * bars.size) / 2
                bars.forEachIndexed { i, dark ->
                    if (dark) {
                        val x = (left + i * module).toFloat()
                        canvas.drawRect(x, top, x + module, top + BAR_HEIGHT - 6f, ink)
                    }
                }
            }
            top += BAR_HEIGHT
        } else {
            LabelRules.qrCells(label.code)?.let { cells ->
                val module = (QR_SIDE.toInt() - 16) / cells.size
                val side = module * cells.size
                val left = (WIDTH - side) / 2
                val qrTop = top + (QR_SIDE.toInt() - side) / 2
                cells.forEachIndexed { y, row ->
                    row.forEachIndexed { x, dark ->
                        if (dark) {
                            val l = (left + x * module).toFloat()
                            val t = qrTop + y * module
                            canvas.drawRect(l, t, l + module, t + module, ink)
                        }
                    }
                }
            }
            top += QR_SIDE
        }
        canvas.centred(label.code, textPaint(22f, false), top, 1)
        top += CODE_HEIGHT
        if (label.price.isNotBlank()) canvas.centred(label.price, textPaint(30f, true), top, 1)
    }

    /** The labels as ESC/POS bytes, centred on paper [paperWidthMm] wide, each followed by a cut line. */
    fun thermalBytes(labels: List<ProductLabel>, type: LabelCode, paperWidthMm: Int): ByteArray {
        val paperDots = if (paperWidthMm >= 80) 576 else 384
        val labelHeight = ceil(height(labels, type)).toInt()
        val hasName = labels.any { it.name.isNotBlank() }
        val dash = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        val pictures = labels.asSequence().map { label ->
            val bitmap = Bitmap.createBitmap(paperDots, labelHeight + CUT_SPACE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.translate((paperDots - WIDTH) / 2f, 0f)
            draw(canvas, label, type, hasName)
            canvas.restore()
            val cut = labelHeight + CUT_SPACE / 2f
            canvas.drawLine(0f, cut, paperDots.toFloat(), cut, dash)
            bitmap to label.copies
        }
        return EscPos.buildLabels(pictures)
    }

    /** The labels in rows on full pages, through Android's print dialog (any printer, or "Save as PDF"). */
    fun printPages(context: Context, jobName: String, labels: List<ProductLabel>, type: LabelCode) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val attributes = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
        manager.print(jobName, PagesAdapter(context.applicationContext, jobName, labels, type), attributes)
    }

    private class PagesAdapter(
        private val context: Context,
        private val name: String,
        private val labels: List<ProductLabel>,
        private val type: LabelCode
    ) : PrintDocumentAdapter() {
        private var attributes: PrintAttributes? = null
        private val cells = labels.flatMap { label -> List(label.copies) { label } }

        // Page sizes are in points (72 to the inch); a label prints at its true size.
        private val scale = 72f / 25.4f / 8f
        private val margin = 10f * 72f / 25.4f
        private val gap = 3f * 72f / 25.4f
        private val cellWidth = WIDTH * scale
        private val cellHeight = height(labels, type) * scale

        private fun grid(media: PrintAttributes.MediaSize): Pair<Int, Int> {
            val width = media.widthMils * 72f / 1000f - 2 * margin
            val height = media.heightMils * 72f / 1000f - 2 * margin
            return LabelRules.fitCount(width, cellWidth, gap) to LabelRules.fitCount(height, cellHeight, gap)
        }

        private fun pageCount(media: PrintAttributes.MediaSize): Int {
            val (columns, rows) = grid(media)
            return (cells.size + columns * rows - 1) / (columns * rows)
        }

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            attributes = newAttributes
            val media = newAttributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
            val info = PrintDocumentInfo.Builder("$name.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount(media))
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            val chosen = attributes
            if (chosen == null) {
                callback.onWriteFailed(null)
                return
            }
            val pdf = PrintedPdfDocument(context, chosen)
            try {
                val media = chosen.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
                val (columns, rows) = grid(media)
                val hasName = labels.any { it.name.isNotBlank() }
                val border = Paint().apply {
                    color = Color.LTGRAY
                    style = Paint.Style.STROKE
                    strokeWidth = 0.5f
                }
                cells.chunked(columns * rows).forEachIndexed { number, onPage ->
                    val page = pdf.startPage(number)
                    val canvas = page.canvas
                    // Centred across the paper.
                    val left = (media.widthMils * 72f / 1000f - columns * cellWidth - (columns - 1) * gap) / 2f
                    onPage.forEachIndexed { i, label ->
                        val x = left + (i % columns) * (cellWidth + gap)
                        val y = margin + (i / columns) * (cellHeight + gap)
                        canvas.drawRect(x, y, x + cellWidth, y + cellHeight, border)
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.scale(scale, scale)
                        draw(canvas, label, type, hasName)
                        canvas.restore()
                    }
                    pdf.finishPage(page)
                }
                FileOutputStream(destination.fileDescriptor).use { pdf.writeTo(it) }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } finally {
                pdf.close()
            }
        }
    }
}
