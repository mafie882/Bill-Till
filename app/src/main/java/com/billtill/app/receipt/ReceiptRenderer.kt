package com.billtill.app.receipt

import com.billtill.app.i18n.str
import com.billtill.app.i18n.docStr
import com.billtill.app.R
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
import com.google.zxing.oned.Code128Writer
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

    /** [content] with this bill's values filled in, as it prints (the text editor previews with it). */
    fun resolve(content: String): String = data.resolve(content)

    /**
     * True when this block has nothing to show for this sale: its "show only
     * when" condition isn't met, a field is empty or switched off, or there is no logo.
     */
    fun isHidden(e: BillElement): Boolean = !data.shows(e.showWhen) || hasNothingToShow(e)

    /** True when the block's own content is empty for this sale (apart from any "print only when" condition). */
    private fun hasNothingToShow(e: BillElement): Boolean = when (e.type) {
        ElementType.TEXT, ElementType.DYNAMIC_FIELD, ElementType.QR_CODE, ElementType.BARCODE ->
            e.content.isNotBlank() && data.resolve(e.content).isBlank()
        ElementType.LOGO -> data.logo == null
        ElementType.ITEMS_TABLE, ElementType.DIVIDER, ElementType.SPACER -> false
    }

    /** The height this block needs for the current data. */
    fun heightFor(e: BillElement): Float = when (e.type) {
        ElementType.ITEMS_TABLE -> ceil(table(null, e) + 2 * padY(e))
        ElementType.TEXT, ElementType.DYNAMIC_FIELD ->
            max(e.height, ceil(textBlock(null, e, data.resolve(e.content)) + 2 * padY(e)))
        else -> e.height
    }

    /** Tidies the design itself: the table takes its real height and blocks under it follow. */
    fun normalize(template: ReceiptTemplate): ReceiptTemplate {
        val design = withNote(template)
        return design.withElements(BillLayout.flow(design.elements, ::heightFor))
    }

    /** Every design is printed with its additional information in a block of its own. */
    private fun withNote(template: ReceiptTemplate): ReceiptTemplate =
        template.withNoteBlock(docStr(R.string.mr_note_line, "{{note}}"))

    /**
     * A voided paper must say so whatever its design holds. The items table draws the mark;
     * a design without one (or a money receipt) gets a block of its own at the top. Only for
     * what is printed, never [normalize]: that result can be saved as the design.
     */
    private fun withVoidMark(design: ReceiptTemplate): ReceiptTemplate {
        if (!data.voided) return design
        if (design.elements.any { it.type == ElementType.ITEMS_TABLE && !isHidden(it) }) return design
        val mark = BillElement(
            type = ElementType.TEXT, content = docStr(R.string.doc_void),
            x = 0f, y = 0f, width = design.widthDp, height = VOID_HEIGHT,
            fontSize = 34f, fontStyle = BillFontStyle.BOLD, textAlign = BillAlign.CENTER
        )
        return design.copy(
            elements = listOf(mark) + design.elements.map { it.copy(y = it.y + VOID_HEIGHT) },
            canvasHeightDp = design.canvasHeightDp + VOID_HEIGHT
        )
    }

    /** The design as it prints for this sale: hidden blocks removed, table expanded. */
    fun layout(template: ReceiptTemplate): ReceiptTemplate {
        val design = withVoidMark(withNote(template))
        val hidden = design.elements.filter(::isHidden).map { it.id }.toSet()
        return design.withElements(BillLayout.flow(BillLayout.collapse(design.elements, hidden), ::heightFor))
    }

    /**
     * The design as plain text, for the share sheet: the blocks that print, top to bottom, with
     * this bill's values. The logo, QR code, barcode and spacers have no text and are left out.
     */
    fun plainText(template: ReceiptTemplate): String {
        val lines = mutableListOf<String>()
        withVoidMark(withNote(template)).elements.filterNot(::isHidden).sortedWith(compareBy({ it.y }, { it.x })).forEach { e ->
            when (e.type) {
                ElementType.TEXT, ElementType.DYNAMIC_FIELD ->
                    TextTools.applyCase(data.resolve(e.content), e.textCase).split('\n').forEach {
                        // "||" pushes the rest of a line to the right edge; in text it is a gap.
                        lines += it.replace("||", "  ").trimEnd()
                    }
                ElementType.ITEMS_TABLE -> {
                    if (data.voided) lines += "*** ${docStr(R.string.doc_void)} ***"
                    data.items.forEachIndexed { index, item ->
                        lines += TextTools.applyCase((if (e.serialNumbers) "${index + 1}. " else "") + item.name, e.textCase)
                        lines += "  ${item.detail}  ${item.total}"
                        item.note?.let { lines += "  $it" }
                    }
                    data.summary.forEach { (label, value) -> lines += "$label: $value" }
                }
                ElementType.DIVIDER -> lines += "------------------------------"
                ElementType.LOGO, ElementType.QR_CODE, ElementType.BARCODE, ElementType.SPACER -> Unit
            }
        }
        return lines.filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun ReceiptTemplate.withElements(elements: List<BillElement>) =
        copy(elements = elements, canvasHeightDp = BillLayout.height(elements))

    /** Off-screen black-and-white image for a thermal printer: 384 or 576 pixels wide. */
    fun bitmap(template: ReceiptTemplate): Bitmap {
        val laid = layout(template)
        val height = ceil(laid.printHeightDp).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(laid.widthDp.toInt(), height, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        drawFrame(canvas, laid)
        laid.elements.forEach { draw(canvas, it, mono = true) }
        return bitmap
    }

    /** The border around the whole bill, if the design has one. Draw it before the blocks. */
    fun drawFrame(canvas: Canvas, laid: ReceiptTemplate) {
        if (!laid.pageFrame) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = FRAME
        }
        canvas.drawRect(FRAME / 2, FRAME / 2, laid.widthDp - FRAME / 2, laid.canvasHeightDp - FRAME / 2, paint)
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
            ElementType.DIVIDER -> drawDivider(canvas, e)
            ElementType.LOGO -> drawLogo(canvas, e, mono)
            ElementType.QR_CODE -> drawQr(canvas, e, content)
            ElementType.BARCODE -> drawBarcode(canvas, e, content)
            ElementType.SPACER -> Unit
        }
    }

    /**
     * A block with nothing to show, as the designer displays it: faded. A field
     * shows its raw placeholders; a block that only waits for a condition shows as it would print.
     */
    fun drawFaded(canvas: Canvas, e: BillElement) {
        canvas.saveLayerAlpha(RectF(e.x, e.y, e.x + e.width, e.y + e.height), 80)
        // Only waiting for its condition: the block would print, so it is drawn as it would print.
        val waitingOnly = !data.shows(e.showWhen) && !hasNothingToShow(e)
        when {
            waitingOnly -> draw(canvas, e)
            e.type == ElementType.LOGO && data.logo == null -> {
                drawShape(canvas, e)
                rule(canvas, e.x, e.x + e.width, e.y + 1, 2f, Color.BLACK, true)
                rule(canvas, e.x, e.x + e.width, e.y + e.height - 1, 2f, Color.BLACK, true)
                drawText(canvas, e.copy(textAlign = BillAlign.CENTER), str(R.string.logo))
            }
            e.isText || e.type == ElementType.QR_CODE || e.type == ElementType.BARCODE -> {
                drawShape(canvas, e)
                // Raw placeholders, so the letter case is left as typed.
                drawText(canvas, e.copy(textCase = TextCase.AS_TYPED), e.content)
            }
            else -> draw(canvas, e)
        }
        canvas.restore()
    }

    private fun ink(e: BillElement) = if (e.invertedColors) Color.WHITE else Color.BLACK

    private fun paint(e: BillElement, size: Float = e.fontSize, bold: Boolean = false) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = ink(e)
            isUnderlineText = e.underline
            isStrikeThruText = e.strikethrough
            letterSpacing = e.letterSpacing
            typeface = billTypeface(e, bold)
            textScaleX = when (e.letterWidth) {
                LetterWidth.NARROW -> 0.8f
                LetterWidth.NORMAL -> 1f
                LetterWidth.WIDE -> 1.25f
            }
            if (e.extraDark) {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = size * 0.035f
            }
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
        val top = when (e.verticalAlign) {
            BillVAlign.TOP -> padY(e)
            BillVAlign.MIDDLE -> max(padY(e), (e.height - height) / 2)
            BillVAlign.BOTTOM -> max(padY(e), e.height - height - padY(e))
        }
        canvas.save()
        canvas.translate(e.x + padX(e), e.y + top)
        textBlock(canvas, e, text)
        canvas.restore()
    }

    /** Lays out [text] line by line (drawing it if [canvas] is set) and returns its height. */
    private fun textBlock(canvas: Canvas?, e: BillElement, text: String): Float {
        val paint = paint(e)
        val width = e.width - 2 * padX(e)
        var y = 0f
        TextTools.applyCase(text, e.textCase).split('\n').forEach {
            y += line(canvas, it, paint, e.textAlign, width, y, e.lineSpacing, joinWhenAligned = true)
        }
        return y
    }

    /**
     * One line: plain, or "left||right" pushed to both edges. Returns its height.
     * With [joinWhenAligned] (text blocks, not the items table), Center or Right
     * brings the two parts together and aligns them as one.
     */
    private fun line(
        canvas: Canvas?, text: String, paint: TextPaint, align: BillAlign, width: Float, y: Float, spacing: Float = 1f,
        joinWhenAligned: Boolean = false
    ): Float {
        val cut = text.indexOf("||")
        val join = cut >= 0 && joinWhenAligned && align != BillAlign.LEFT
        if (cut < 0 || join) {
            val whole = if (join) {
                listOf(text.substring(0, cut).trimEnd(), text.substring(cut + 2).trimStart())
                    .filter { it.isNotEmpty() }.joinToString("  ")
            } else text
            val alignment = when (align) {
                BillAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
                BillAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                BillAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }
            return place(canvas, whole, paint, alignment, width, 0f, y, spacing)
        }
        val left = text.substring(0, cut).trimEnd()
        val right = text.substring(cut + 2).trimStart()
        var used = paint
        val rightNeeds = ceil(paint.measureText(right)) + 1
        var rightWidth = min(rightNeeds, width * 0.65f)
        var fullHeight = 0f
        // A wrapped amount reads as two numbers: give it the room the label leaves free,
        // and only if that is not enough print this one line smaller.
        if (rightNeeds > rightWidth && right.length <= 24 && right.any { it.isDigit() }) {
            val leftNeeds = if (left.isEmpty()) 0f else ceil(paint.measureText(left)) + 1
            rightWidth = max(rightWidth, min(rightNeeds, width - 6 - leftNeeds))
            if (rightNeeds > rightWidth) {
                val scale = max(0.6f, (width - 8) / (leftNeeds + rightNeeds))
                used = TextPaint(paint).apply {
                    textSize = paint.textSize * scale
                    strokeWidth = paint.strokeWidth * scale
                }
                rightWidth = ceil(used.measureText(right)) + 1
                fullHeight = place(null, "0", paint, Layout.Alignment.ALIGN_NORMAL, width, 0f, y, spacing)
            }
        }
        val leftHeight = place(canvas, left, used, Layout.Alignment.ALIGN_NORMAL, width - rightWidth - 6, 0f, y, spacing)
        val rightHeight = place(canvas, right, used, Layout.Alignment.ALIGN_OPPOSITE, rightWidth, width - rightWidth, y, spacing)
        return max(fullHeight, max(leftHeight, rightHeight))
    }

    private fun place(
        canvas: Canvas?, text: String, paint: TextPaint, alignment: Layout.Alignment, width: Float, x: Float, y: Float,
        spacing: Float = 1f
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(alignment)
            .setIncludePad(false)
            .setLineSpacing(0f, spacing)
            .build()
        if (canvas != null) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }
        return layout.height.toFloat()
    }

    /**
     * Widths of the items table's columns, when it is laid out as columns and they fit, with the
     * paints for the figures: smaller than the names' when large amounts need the room.
     */
    private class Columns(
        val serial: Float, val name: Float, val qty: Float, val price: Float, val amount: Float,
        val figures: TextPaint, val figureHeading: TextPaint
    )

    private fun columns(e: BillElement, body: TextPaint, heading: TextPaint, width: Float): Columns? {
        if (e.tableLayout != TableLayout.COLUMNS) return null
        fun widest(header: String, values: List<String>, rows: TextPaint, head: TextPaint): Float {
            val title = if (e.tableHeader) head.measureText(TextTools.applyCase(header, e.textCase)) else 0f
            val longest = values.maxOfOrNull { rows.measureText(TextTools.applyCase(it, e.textCase)) } ?: 0f
            return max(title, longest)
        }
        fun figureWidths(rows: TextPaint, head: TextPaint) = listOf(
            widest(docStr(R.string.doc_qty), data.items.map { it.qty }, rows, head),
            widest(docStr(R.string.doc_price), data.items.map { it.price }, rows, head),
            widest(docStr(R.string.doc_amount), data.items.map { it.total }, rows, head)
        )
        val serial = if (e.serialNumbers) {
            ceil(max(body.measureText("${data.items.size}."), heading.measureText("#"))) + 1f
        } else 0f
        val gaps = COLUMN_GAP * (if (e.serialNumbers) 4 else 3)
        // Large amounts make the figures smaller, so one bill doesn't print as a list and the next in columns.
        val scale = ColumnFit.figureScale(width, serial + gaps, figureWidths(body, heading).sum()) ?: return null
        fun scaled(p: TextPaint) = if (scale == 1f) p else TextPaint(p).apply {
            textSize = p.textSize * scale
            strokeWidth = p.strokeWidth * scale
        }
        val figures = scaled(body)
        val figureHeading = scaled(heading)
        val (qty, price, amount) = figureWidths(figures, figureHeading).map { ceil(it) + 1f }
        val name = width - serial - qty - price - amount - gaps
        return Columns(serial, name, qty, price, amount, figures, figureHeading)
    }

    /**
     * One row of the column layout, drawn from [y]; returns its height. The item name follows
     * the block's alignment; the figures stay against their columns' right edges.
     */
    private fun columnRow(
        canvas: Canvas?, c: Columns, y: Float,
        serial: String, name: String, qty: String, price: String, amount: String,
        paint: TextPaint, figures: TextPaint, nameAlignment: Layout.Alignment, spacing: Float
    ): Float {
        val nameX = if (c.serial > 0f) c.serial + COLUMN_GAP else 0f
        val qtyX = nameX + c.name + COLUMN_GAP
        val priceX = qtyX + c.qty + COLUMN_GAP
        val amountX = priceX + c.price + COLUMN_GAP
        var height = place(canvas, name, paint, nameAlignment, c.name, nameX, y, spacing)
        if (c.serial > 0f && serial.isNotEmpty()) {
            height = max(height, place(canvas, serial, paint, Layout.Alignment.ALIGN_NORMAL, c.serial, 0f, y, spacing))
        }
        // Smaller figures still sit on the same line as the name.
        val drop = figures.ascent() - paint.ascent()
        fun figure(value: String, columnWidth: Float, x: Float) =
            drop + place(canvas, value, figures, Layout.Alignment.ALIGN_OPPOSITE, columnWidth, x, y + drop, spacing)
        height = max(height, figure(qty, c.qty, qtyX))
        height = max(height, figure(price, c.price, priceX))
        height = max(height, figure(amount, c.amount, amountX))
        return height
    }

    /**
     * Items then the totals above the grand total. Returns the height used. Like a text block,
     * the table follows the block's letter case, line spacing and alignment (item names; a
     * line pushed to both edges with "||" always keeps its two ends).
     */
    private fun table(canvas: Canvas?, e: BillElement): Float {
        val body = paint(e)
        val heading = paint(e, bold = true)
        val note = paint(e, size = e.fontSize * 0.85f)
        val width = e.width - 2 * padX(e)
        val cols = columns(e, body, heading, width)
        val spacing = e.lineSpacing
        val nameAlignment = when (e.textAlign) {
            BillAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            BillAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            BillAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        fun cased(value: String) = TextTools.applyCase(value, e.textCase)
        var y = 0f
        fun text(value: String, p: TextPaint) { y += line(canvas, cased(value), p, e.textAlign, width, y, spacing) }
        fun separator() {
            if (canvas != null) rule(canvas, 0f, width, y + 5, 2f, ink(e), true)
            y += 10
        }
        // Part of the table, so every saved design prints it.
        if (data.voided) {
            y += line(canvas, cased(docStr(R.string.doc_void)), heading, BillAlign.CENTER, width, y, spacing)
            separator()
        }
        if (e.tableHeader) {
            if (cols != null) {
                y += columnRow(
                    canvas, cols, y, if (e.serialNumbers) "#" else "", cased(docStr(R.string.doc_item)),
                    cased(docStr(R.string.doc_qty)), cased(docStr(R.string.doc_price)), cased(docStr(R.string.doc_amount)),
                    heading, cols.figureHeading, nameAlignment, spacing
                )
            } else {
                text(docStr(R.string.doc_item) + "||" + docStr(R.string.doc_amount), heading)
            }
            separator()
        }
        data.items.forEachIndexed { index, item ->
            if (cols != null) {
                y += columnRow(
                    canvas, cols, y, if (e.serialNumbers) "${index + 1}." else "", cased(item.name),
                    cased(item.qty), cased(item.price), cased(item.total), body, cols.figures, nameAlignment, spacing
                )
            } else {
                text((if (e.serialNumbers) "${index + 1}. " else "") + item.name, body)
                text("  ${item.detail}||${item.total}", body)
            }
            item.note?.let { text("  $it", note) }
        }
        separator()
        data.summary.forEach { (label, value) -> text("$label||$value", body) }
        return y
    }

    private fun rule(canvas: Canvas, from: Float, to: Float, y: Float, thickness: Float, color: Int, dashed: Boolean) =
        stroke(canvas, from, to, y, thickness, color, if (dashed) floatArrayOf(8f, 6f) else null)

    /** A horizontal line, solid or with the dash pattern [intervals] (on, off, on, off, ...). */
    private fun stroke(canvas: Canvas, from: Float, to: Float, y: Float, thickness: Float, color: Int, intervals: FloatArray?) {
        val paint = Paint().apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = thickness.coerceAtLeast(1f)
            if (intervals != null) pathEffect = DashPathEffect(intervals, 0f)
        }
        // A path, not drawLine: hardware canvases before API 28 ignore dashes on lines.
        canvas.drawPath(Path().apply { moveTo(from, y); lineTo(to, y) }, paint)
    }

    private fun drawDivider(canvas: Canvas, e: BillElement) {
        val y = e.y + e.height / 2
        val t = e.borderWidth.coerceAtLeast(1f)
        val from = e.x
        val to = e.x + e.width
        val colour = ink(e)
        when (e.lineKind) {
            LineStyle.SOLID -> stroke(canvas, from, to, y, t, colour, null)
            LineStyle.DASHED -> rule(canvas, from, to, y, t, colour, true)
            LineStyle.DOTTED -> stroke(canvas, from, to, y, t, colour, floatArrayOf(t, 2f * t + 1f))
            LineStyle.DOUBLE -> {
                val offset = t + 1f
                stroke(canvas, from, to, y - offset, t, colour, null)
                stroke(canvas, from, to, y + offset, t, colour, null)
            }
            LineStyle.CUT -> {
                // A pair of scissors at the left end of a dashed line, if this phone's font has them.
                val glyph = "\u2702"
                val scissors = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 16f
                    color = colour
                }
                if (scissors.hasGlyph(glyph)) {
                    val baseline = y - (scissors.ascent() + scissors.descent()) / 2f
                    canvas.drawText(glyph, from + 6f, baseline, scissors)
                    rule(canvas, from + scissors.measureText(glyph) + 14f, to, y, t, colour, true)
                } else {
                    rule(canvas, from, to, y, t, colour, true)
                }
            }
        }
    }

    private fun drawShape(canvas: Canvas, e: BillElement) {
        if (e.type == ElementType.DIVIDER || e.type == ElementType.SPACER) return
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

    /** A Code 128 barcode of [text], with the text under the bars unless switched off. */
    private fun drawBarcode(canvas: Canvas, e: BillElement, text: String) {
        if (text.isBlank()) return
        // Code 128 holds plain ASCII only; anything else draws nothing rather than failing the bill.
        val matrix = runCatching {
            Code128Writer().encode(text, BarcodeFormat.CODE_128, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
        }.getOrNull() ?: return
        val pad = 4f
        val captionHeight = if (e.caption) ceil(e.fontSize * 1.3f) else 0f
        val barsHeight = (e.height - captionHeight - 2 * pad).coerceAtLeast(8f)
        // Whole dots per bar keep the code sharp on paper; one too long for the block is cut at its edges.
        val module = ((e.width - 2 * pad) / matrix.width).toInt().coerceAtLeast(1)
        val full = (module * matrix.width).toFloat()
        val left = (e.x + (e.width - full) / 2).toInt().toFloat()
        val top = e.y + pad
        canvas.save()
        canvas.clipRect(e.x, e.y, e.x + e.width, e.y + e.height)
        val paint = Paint()
        // Always dark on white, with a quiet zone, so scanners can read it.
        if (e.invertedColors) {
            paint.color = Color.WHITE
            canvas.drawRect(left - 8, top - pad, left + full + 8, top + barsHeight + pad, paint)
        }
        paint.color = Color.BLACK
        for (x in 0 until matrix.width) {
            if (matrix[x, 0]) {
                canvas.drawRect(left + x * module, top, left + (x + 1) * module, top + barsHeight, paint)
            }
        }
        if (e.caption) {
            place(
                canvas, text, paint(e), Layout.Alignment.ALIGN_CENTER, e.width - 2 * pad, e.x + pad,
                top + barsHeight + pad
            )
        }
        canvas.restore()
    }

    private companion object {
        const val PAD = 2f
        const val FRAME = 2f
        const val VOID_HEIGHT = 44f
        const val COLUMN_GAP = 8f
    }
}

/** The typeface a text block prints in. The Style sheet's sample line uses it too. */
internal fun billTypeface(e: BillElement, bold: Boolean = false): Typeface {
    val style = when (e.fontStyle) {
        BillFontStyle.BOLD -> Typeface.BOLD
        BillFontStyle.ITALIC -> if (bold) Typeface.BOLD_ITALIC else Typeface.ITALIC
        BillFontStyle.BOLD_ITALIC -> Typeface.BOLD_ITALIC
        else -> if (bold) Typeface.BOLD else Typeface.NORMAL
    }
    if (e.fontStyle == BillFontStyle.MONOSPACE) return Typeface.create(Typeface.MONOSPACE, style)
    // Names of fonts Android ships with; a phone without one falls back to its standard font.
    val family = when (e.fontFamily) {
        BillFontFamily.DEFAULT -> return Typeface.create(Typeface.DEFAULT, style)
        BillFontFamily.SERIF -> "serif"
        BillFontFamily.CONDENSED -> "sans-serif-condensed"
        BillFontFamily.CURSIVE -> "cursive"
        BillFontFamily.CASUAL -> "casual"
        BillFontFamily.TYPEWRITER -> "serif-monospace"
        BillFontFamily.SMALL_CAPS -> "sans-serif-smallcaps"
        BillFontFamily.HEAVY -> "sans-serif-black"
    }
    return Typeface.create(family, style)
}
