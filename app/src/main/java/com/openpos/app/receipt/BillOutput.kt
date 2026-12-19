package com.openpos.app.receipt

import com.openpos.app.i18n.str
import com.openpos.app.R
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import com.openpos.app.util.EscPos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A saved sale through the bill design, out to the thermal printer or a PDF. Call from the main thread. */
object BillOutput {

    suspend fun thermal(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>): ByteArray {
        val renderer = ReceiptRenderer(BillData.of(context, sale, items, duePayments))
        val template = TemplateStore.load(context)
        return withContext(Dispatchers.Default) { EscPos.buildRaster(renderer.bitmap(template)) }
    }

    /** Writes the bill as a PDF and opens the share sheet (save, send or print from there). */
    suspend fun sharePdf(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>) {
        val renderer = ReceiptRenderer(BillData.of(context, sale, items, duePayments))
        val template = TemplateStore.load(context)
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "bills").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, sale.invoiceNo.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".pdf")
                .also { writePdf(renderer, template, it) }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, sale.invoiceNo)
            clipData = ClipData.newRawUri(sale.invoiceNo, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, str(R.string.share_bill)))
    }

    /** One vector page the size of the receipt: paper width wide, printed area at its true size. */
    fun writePdf(renderer: ReceiptRenderer, template: ReceiptTemplate, file: File) {
        val laid = renderer.layout(template)
        val pointsPerMm = 72f / 25.4f
        val pageWidth = (laid.paperWidthMm * pointsPerMm).roundToInt()
        // 8 printer dots per millimetre: 384 units are 48 mm, 576 are 72 mm.
        val scale = pointsPerMm / 8f
        val margin = (pageWidth - laid.widthDp * scale) / 2
        val pageHeight = ceil(laid.canvasHeightDp * scale + 2 * margin).toInt()
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            page.canvas.translate(margin, margin)
            page.canvas.scale(scale, scale)
            renderer.drawFrame(page.canvas, laid)
            laid.elements.forEach { renderer.draw(page.canvas, it) }
            document.finishPage(page)
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }
}
