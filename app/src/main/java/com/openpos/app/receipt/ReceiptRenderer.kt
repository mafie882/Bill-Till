package com.openpos.app.receipt

import com.openpos.app.i18n.str
import com.openpos.app.i18n.docStr
import com.openpos.app.R
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The one place a bill is drawn: the designer preview, the thermal bitmap and
 * the PDF all go through [draw], so what you arrange is what prints.
 */
class ReceiptRenderer(private val data: BillData) {

    /** True when this block has nothing to show for this sale (empty field, toggled off, no logo). */
    fun isHidden(e: BillElement): Boolean = when (e.type) {
        ElementType.TEXT, ElementType.DYNAMIC_FIELD, ElementType.QR_CODE ->
            e.content.isNotBlank() && data.resolve(e.content).isBlank()
        ElementType.LOGO -> data.logo == null
        ElementType.ITEMS_TABLE, ElementType.DIVIDER -> false
    }

    /** The height this block needs for the current data. */
    fun heightFor(e: BillElement): Float = when (e.type) {
        ElementType.ITEMS_TABLE -> ceil(table(null, e) + 2 * padY(e))
        ElementType.TEXT, ElementType.DYNAMIC_FIELD ->
            max(e.height, ceil(textBlock(null, e, data.resolve(e.content)) + 2 * padY(e)))
        else -> e.height
    }

    /** Tidies the design itself: the table takes its real height and blocks under it follow. */
    fun normalize(template: ReceiptTemplate): ReceiptTemplate =
        template.withElements(BillLayout.flow(template.elements, ::heightFor))

    /** The design as it prints for this sale: hidden blocks removed, table expanded. */
    fun layout(template: ReceiptTemplate): ReceiptTemplate {
        val hidden = template.elements.filter(::isHidden).map { it.id }.toSet()
        return template.withElements(BillLayout.flow(BillLayout.collapse(template.elements, hidden), ::heightFor))
    }

    private fun ReceiptTemplate.withElements(elements: List<BillElement>) =
        copy(elements = elements, canvasHeightDp = BillLayout.height(elements))

    /** Off-screen black-and-white image for a thermal printer: 384 or 576 pixels wide. */
    fun bitmap(template: ReceiptTemplate): Bitmap {
        val laid = layout(template)
        val height = ceil(laid.canvasHeightDp).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(laid.widthDp.toInt(), height, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        laid.elements.forEach { draw(canvas, it, mono = true) }
        return bitmap
    }

    /** Draws a laid-out block. [mono] dithers the logo for 1-bit printing. */
    fun draw(canvas: Canvas, e: BillElement, mono: Boolean = false) {
        drawShape(canvas, e)
        val content = data.resolve(e.content)
        when (e.type) {
            ElementType.TEXT, ElementType.DYNAMIC_FIELD -> drawText(canvas, e, content)
            ElementType.ITEMS_TABLE -> {
                canvas.save()
                canvas.translate(e.x + padX(e), e.y + padY(e))
                table(canvas, e)
                canvas.restore()
            }
            ElementType.DIVIDER -> {
                val y = e.y + e.height / 2
                rule(canvas, e.x, e.x + e.width, y, e.borderWidth, ink(e), e.shape == ElementShape.DASHED_BOX)
            }
            ElementType.LOGO -> drawLogo(canvas, e, mono)
            ElementType.QR_CODE -> drawQr(canvas, e, content)
        }
    }

    /** A block with nothing to show, as the designer displays it: its raw placeholders, faded. */
    fun drawFaded(canvas: Canvas, e: BillElement) {
        canvas.saveLayerAlpha(RectF(e.x, e.y, e.x + e.width, e.y + e.height), 80)
        drawShape(canvas, e)
        if (e.type == ElementType.LOGO) {
            rule(canvas, e.x, e.x + e.width, e.y + 1, 2f, Color.BLACK, true)
            rule(canvas, e.x, e.x + e.width, e.y + e.height - 1, 2f, Color.BLACK, true)
            drawText(canvas, e.copy(textAlign = BillAlign.CENTER), str(R.string.logo))
        } else {
            drawText(canvas, e, e.content)
        }
        canvas.restore()
    }

    private fun ink(e: BillElement) = if (e.invertedColors) Color.WHITE else Color.BLACK

    private fun paint(e: BillElement, size: Float = e.fontSize, bold: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = ink(e)
            val style = when (e.fontStyle) {
                BillFontStyle.BOLD -> Typeface.BOLD
                BillFontStyle.ITALIC -> if (bold) Typeface.BOLD_ITALIC else Typeface.ITALIC
                BillFontStyle.BOLD_ITALIC -> Typeface.BOLD_ITALIC
                else -> if (bold) Typeface.BOLD else Typeface.NORMAL
            }
            typeface = Typeface.create(
                if (e.fontStyle == BillFontStyle.MONOSPACE) Typeface.MONOSPACE else Typeface.DEFAULT, style
            )
        }

    private fun padX(e: BillElement) = when (e.shape) {
        ElementShape.NONE -> PAD
        ElementShape.CIRCLE -> e.width * 0.15f
        else -> 10f
    }

    private fun padY(e: BillElement) = if (e.shape == ElementShape.NONE) PAD else 4f

    private fun drawText(canvas: Canvas, e: BillElement, text: String) {
        if (text.isBlank()) return
        val height = textBlock(null, e, text)
        canvas.save()
        canvas.translate(e.x + padX(e), e.y + max(padY(e), (e.height - height) / 2))
        textBlock(canvas, e, text)
        canvas.restore()
    }

    /** Lays out [text] line by line (drawing it if [canvas] is set) and returns its height. */
    private fun textBlock(canvas: Canvas?, e: BillElement, text: String): Float {
        val paint = paint(e)
        val width = e.width - 2 * padX(e)
        var y = 0f
        text.split('\n').forEach { y += line(canvas, it, paint, e.textAlign, width, y) }
        return y
    }

    /** One line: plain, or "left||right" pushed to both edges. Returns its height. */
    private fun line(canvas: Canvas?, text: String, paint: TextPaint, align: BillAlign, width: Float, y: Float): Float {
        val cut = text.indexOf("||")
        if (cut < 0) {
            val alignment = when (align) {
                BillAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
                BillAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                BillAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }
            return place(canvas, text, paint, alignment, width, 0f, y)
        }
        val left = text.substring(0, cut).trimEnd()
        val right = text.substring(cut + 2).trimStart()
        val rightWidth = min(ceil(paint.measureText(right)) + 1, width * 0.65f)
        val leftHeight = place(canvas, left, paint, Layout.Alignment.ALIGN_NORMAL, width - rightWidth - 6, 0f, y)
        val rightHeight = place(canvas, right, paint, Layout.Alignment.ALIGN_OPPOSITE, rightWidth, width - rightWidth, y)
        return max(leftHeight, rightHeight)
    }

    private fun place(
        canvas: Canvas?, text: String, paint: TextPaint, alignment: Layout.Alignment, width: Float, x: Float, y: Float
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setIncludePad(false)
            .build()
        if (canvas != null) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }
        return layout.height.toFloat()
    }

    /** Items then the totals above the grand total. Returns the height used. */
    private fun table(canvas: Canvas?, e: BillElement): Float {
        val body = paint(e)
        val heading = paint(e, bold = true)
        val note = paint(e, size = e.fontSize * 0.85f)
        val width = e.width - 2 * padX(e)
        var y = 0f
        fun text(value: String, p: TextPaint) { y += line(canvas, value, p, BillAlign.LEFT, width, y) }
        fun separator() {
            if (canvas != null) rule(canvas, 0f, width, y + 5, 2f, ink(e), true)
            y += 10
        }
        // Part of the table, like the note below, so every saved design prints it.
        if (data.voided) {
            y += line(canvas, docStr(R.string.doc_void), heading, BillAlign.CENTER, width, y)
            separator()
        }
        text(docStr(R.string.doc_item) + "||" + docStr(R.string.doc_amount), heading)
        separator()
        data.items.forEach { item ->
            text(item.name, body)
            text("  ${item.detail}||${item.total}", body)
            item.note?.let { text("  $it", note) }
        }
        // Part of the table, so a bill design saved before notes existed prints it too.
        data.note?.let {
            separator()
            text(docStr(R.string.mr_note_line, it), body)
        }
        separator()
        data.summary.forEach { (label, value) -> text("$label||$value", body) }
        return y
    }

    private fun rule(canvas: Canvas, from: Float, to: Float, y: Float, thickness: Float, color: Int, dashed: Boolean) {
        val paint = Paint().apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = thickness.coerceAtLeast(1f)
            if (dashed) pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        // A path, not drawLine: hardware canvases before API 28 ignore dashes on lines.
        canvas.drawPath(Path().apply { moveTo(from, y); lineTo(to, y) }, paint)
    }

    private fun drawShape(canvas: Canvas, e: BillElement) {
        if (e.type == ElementType.DIVIDER) return
        fun shape(box: RectF, paint: Paint) = when (e.shape) {
            ElementShape.ROUNDED_RECT -> canvas.drawRoundRect(box, 12f, 12f, paint)
            ElementShape.PILL -> canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, paint)
            ElementShape.CIRCLE -> canvas.drawOval(box, paint)
            else -> canvas.drawRect(box, paint)
        }
        val box = RectF(e.x, e.y, e.x + e.width, e.y + e.height)
        if (e.invertedColors) {
            shape(box, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        }
        if (e.shape == ElementShape.NONE || e.borderWidth <= 0f) return
        box.inset(e.borderWidth / 2, e.borderWidth / 2)
        shape(box, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = e.borderWidth
            if (e.shape == ElementShape.DASHED_BOX) pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
        })
    }

    private fun drawLogo(canvas: Canvas, e: BillElement, mono: Boolean) {
        val logo = data.logo ?: return
        val scale = min(e.width / logo.width, e.height / logo.height)
        val width = (logo.width * scale).toInt().coerceAtLeast(1)
        val height = (logo.height * scale).toInt().coerceAtLeast(1)
        val left = e.x + (e.width - width) / 2
        val top = e.y + (e.height - height) / 2
        val box = RectF(left, top, left + width, top + height)
        val image = if (mono) dithered(logo, width, height) else logo
        canvas.drawBitmap(image, null, box, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** Floyd–Steinberg, so a colour logo keeps its shading on a black-or-white printer. */
    private fun dithered(source: Bitmap, width: Int, height: Int): Bitmap {
        val scaled = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(scaled).apply {
            drawColor(Color.WHITE) // transparent areas print as paper
            drawBitmap(source, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        val grey = FloatArray(pixels.size) {
            val p = pixels[it]
            0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
        }
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val out = if (grey[i] < 128f) 0f else 255f
            val error = grey[i] - out
            pixels[i] = if (out == 0f) Color.BLACK else Color.WHITE
            if (x + 1 < width) grey[i + 1] += error * 7 / 16
            if (y + 1 < height) {
                if (x > 0) grey[i + width - 1] += error * 3 / 16
                grey[i + width] += error * 5 / 16
                if (x + 1 < width) grey[i + width + 1] += error / 16
            }
        }
        scaled.setPixels(pixels, 0, width, 0, 0, width, height)
        return scaled
    }

    private fun drawQr(canvas: Canvas, e: BillElement, text: String) {
        if (text.isBlank()) return
        val hints = buildMap<EncodeHintType, Any> {
            put(EncodeHintType.MARGIN, 0)
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
            if (text.any { it.code > 127 }) put(EncodeHintType.CHARACTER_SET, "UTF-8")
        }
        // Text too long for a QR code draws nothing rather than failing the bill.
        val matrix = runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints) }
            .getOrNull() ?: return
        val inset = when {
            // A square code must sit inside a round outline; a square-sized pill is a circle too.
            e.shape == ElementShape.CIRCLE || e.shape == ElementShape.PILL -> min(e.width, e.height) * 0.15f
            e.shape == ElementShape.NONE && !e.invertedColors -> 0f
            else -> 8f
        }
        val side = min(e.width, e.height) - 2 * inset
        // Whole dots per module keep the code sharp on paper.
        val module = (side / matrix.width).toInt().coerceAtLeast(1).toFloat()
        val size = module * matrix.width
        val left = (e.x + (e.width - size) / 2).toInt().toFloat()
        val top = (e.y + (e.height - size) / 2).toInt().toFloat()
        val paint = Paint()
        // Always dark on white, with a quiet zone, so scanners can read it.
        paint.color = Color.WHITE
        if (e.invertedColors) canvas.drawRect(left - 8, top - 8, left + size + 8, top + size + 8, paint)
        paint.color = Color.BLACK
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) {
                canvas.drawRect(left + x * module, top + y * module, left + (x + 1) * module, top + (y + 1) * module, paint)
            }
        }
    }

    private companion object {
        const val PAD = 2f
    }
}
