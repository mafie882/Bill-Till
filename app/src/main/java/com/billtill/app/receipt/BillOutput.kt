package com.billtill.app.receipt

import com.billtill.app.data.entity.Refund
import com.billtill.app.i18n.str
import com.billtill.app.R
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import androidx.core.content.FileProvider
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.util.EscPos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** A saved sale through the bill design, out to the thermal printer or a PDF. Call from the main thread. */
object BillOutput {

    suspend fun thermal(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>, refunds: List<Refund>): ByteArray {
        val renderer = ReceiptRenderer(BillData.of(context, sale, items, duePayments, refunds = refunds))
        val template = TemplateStore.load(context)
        return withContext(Dispatchers.Default) { thermalBytes(renderer, template) }
    }

    /** The bill as plain text for the share sheet, laid out as the bill design lists it. Call from the main thread. */
    fun plainText(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>, refunds: List<Refund>): String =
        ReceiptRenderer(BillData.of(context, sale, items, duePayments, refunds = refunds)).plainText(TemplateStore.load(context))

    /**
     * Prints the bill design on a full page through Android's print dialog (any printer, or
     * "Save as PDF"). The design is drawn bigger than on a till roll, centred under the top margin.
     * Call from the main thread.
     */
    fun printA4(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>, refunds: List<Refund>) =
        printDesign(
            context, sale.invoiceNo, ReceiptRenderer(BillData.of(context, sale, items, duePayments, refunds = refunds)),
            TemplateStore.load(context)
        )

    /** Any paper's [template], filled in by [renderer], through the print dialog. Call from the main thread. */
    fun printDesign(context: Context, name: String, renderer: ReceiptRenderer, template: ReceiptTemplate) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val laid = renderer.layout(template)
        val attributes = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
        manager.print(name, DesignPrintAdapter(context.applicationContext, name, renderer, laid), attributes)
    }

    /** The design as ESC/POS bytes for a thermal printer: a picture, so any font and language prints. */
    fun thermalBytes(renderer: ReceiptRenderer, template: ReceiptTemplate): ByteArray =
        EscPos.buildRaster(renderer.bitmap(template))

    /** Writes the bill as a PDF and opens the share sheet (save, send or print from there). */
    suspend fun sharePdf(context: Context, sale: Sale, items: List<SaleItem>, duePayments: List<DuePayment>, refunds: List<Refund>) =
        shareDesignPdf(
            context, sale.invoiceNo, ReceiptRenderer(BillData.of(context, sale, items, duePayments, refunds = refunds)),
            TemplateStore.load(context)
        )

    /** Any paper's design as a PDF, to the share sheet. */
    suspend fun shareDesignPdf(context: Context, name: String, renderer: ReceiptRenderer, template: ReceiptTemplate) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "bills").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".pdf")
                .also { writePdf(renderer, template, it) }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            clipData = ClipData.newRawUri(name, uri)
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

    /** Width, in millimetres, the design is printed at on a full page (it shrinks only if the bill is too tall). */
    private const val A4_BILL_MM = 100f

    /** One A4 page holding the laid-out design, drawn as vectors through the print framework. */
    private class DesignPrintAdapter(
        private val context: Context,
        private val name: String,
        private val renderer: ReceiptRenderer,
        private val laid: ReceiptTemplate
    ) : PrintDocumentAdapter() {
        private var document: PrintedPdfDocument? = null

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            // Layout runs again when the owner changes paper or options: close the last page set first.
            document?.close()
            document = PrintedPdfDocument(context, newAttributes)
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            val pdf = document
            if (pdf == null) {
                callback.onWriteFailed(null)
                return
            }
            try {
                val page = pdf.startPage(0)
                val area = page.info.contentRect
                // 8 printer dots to the millimetre at true size; here the bill is A4_BILL_MM wide.
                val pointsPerMm = 72f / 25.4f
                val widthScale = A4_BILL_MM * pointsPerMm / laid.widthDp
                val fit = area.height() / laid.canvasHeightDp.coerceAtLeast(1f)
                val scale = min(widthScale, fit)
                val canvas = page.canvas
                canvas.save()
                canvas.translate(area.left + (area.width() - laid.widthDp * scale) / 2f, area.top.toFloat())
                canvas.scale(scale, scale)
                renderer.drawFrame(canvas, laid)
                laid.elements.forEach { renderer.draw(canvas, it) }
                canvas.restore()
                pdf.finishPage(page)
                FileOutputStream(destination.fileDescriptor).use { pdf.writeTo(it) }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } finally {
                pdf.close()
                document = null
            }
        }

        override fun onFinish() {
            document?.close()
            document = null
        }
    }
}
