package com.openpos.app.util

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

/**
 * Builds a plain ESC/POS byte stream for a 58mm/80mm thermal receipt
 * printer. No vendor SDK, no network — just the standard escape codes
 * almost every cheap Bluetooth receipt printer understands.
 */
object EscPos {
    private const val ESC = 0x1B
    private const val GS = 0x1D

    /** Characters per line at normal font size — the standard figures for each common paper width. */
    fun lineWidthFor(paperWidthMm: Int): Int = if (paperWidthMm >= 80) 48 else 32

    private fun ByteArrayOutputStream.text(s: String) {
        write(s.toByteArray(Charsets.UTF_8))
    }

    private fun ByteArrayOutputStream.line(s: String = "") {
        text(s)
        write('\n'.code)
    }

    private fun ByteArrayOutputStream.align(center: Boolean) {
        write(ESC); write('a'.code); write(if (center) 1 else 0)
    }

    private fun ByteArrayOutputStream.bold(on: Boolean) {
        write(ESC); write('E'.code); write(if (on) 1 else 0)
    }

    /** GS ! n — double-height + double-width text when [big] is true, normal size otherwise. */
    private fun ByteArrayOutputStream.bigText(big: Boolean) {
        write(GS); write('!'.code); write(if (big) 0x11 else 0x00)
    }

    private fun ByteArrayOutputStream.feedAndCut() {
        write('\n'.code); write('\n'.code); write('\n'.code)
        write(GS); write('V'.code); write(1) // partial cut; ignored harmlessly if unsupported
    }

    /**
     * A picture as 1-bit ESC/POS raster bands (GS v 0). Bills from the designer
     * print this way, so the logo, ৳ and Bangla text come out as drawn.
     */
    fun buildRaster(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val rowBytes = (width + 7) / 8
        val out = ByteArrayOutputStream()
        out.write(ESC); out.write('@'.code) // init
        var top = 0
        while (top < bitmap.height) {
            // Short bands, so printers with small buffers keep up.
            val rows = minOf(128, bitmap.height - top)
            val pixels = IntArray(width * rows)
            bitmap.getPixels(pixels, 0, width, 0, top, width, rows)
            val band = ByteArray(rowBytes * rows)
            for (y in 0 until rows) for (x in 0 until width) {
                val p = pixels[y * width + x]
                val luminance = (299 * (p shr 16 and 0xFF) + 587 * (p shr 8 and 0xFF) + 114 * (p and 0xFF)) / 1000
                if (luminance < 160) {
                    val i = y * rowBytes + x / 8
                    band[i] = (band[i].toInt() or (0x80 shr (x % 8))).toByte()
                }
            }
            out.write(GS); out.write('v'.code); out.write('0'.code); out.write(0)
            out.write(rowBytes and 0xFF); out.write(rowBytes shr 8)
            out.write(rows and 0xFF); out.write(rows shr 8)
            out.write(band)
            top += rows
        }
        out.feedAndCut()
        return out.toByteArray()
    }

    /**
     * A money receipt (advance deposit, due payment) as text — see [MoneyReceipt].
     * Null if anything on it isn't plain ASCII (৳, Bangla, é, a curly apostrophe, …):
     * a printer reads those bytes in its own code page and prints junk, so that
     * receipt has to be sent as a picture instead.
     */
    fun buildMoneyReceipt(
        storeName: String,
        receipt: MoneyReceipt,
        businessAddress: String? = null,
        businessPhone: String? = null,
        paperWidthMm: Int = 58,
        footerMessage: String = "Thank you!",
        showStaffName: Boolean = true,
        showAmountInWords: Boolean = true,
        showCustomerName: Boolean = true,
        showBusinessAddress: Boolean = true,
        showBusinessPhone: Boolean = true,
        fontSize: String = "MEDIUM",
        fieldOrder: List<String> = com.openpos.app.data.SettingsPrefs.defaultBillFieldOrder
    ): ByteArray? {
        val lineWidth = lineWidthFor(paperWidthMm)
        val out = ByteArrayOutputStream()
        out.write(ESC); out.write('@'.code) // init

        out.align(true)
        out.bold(true)
        if (fontSize == "LARGE") out.bigText(true)
        out.line(storeName)
        if (fontSize == "LARGE") out.bigText(false)
        out.bold(false)
        fieldOrder.forEach { key ->
            when (key) {
                "ADDRESS" -> if (showBusinessAddress && !businessAddress.isNullOrBlank()) out.line(businessAddress)
                "PHONE" -> if (showBusinessPhone && !businessPhone.isNullOrBlank()) out.line(businessPhone)
            }
        }
        out.line()
        out.bold(true)
        out.line(receipt.title)
        out.bold(false)
        out.line(receipt.number)
        out.line(DateFmt.billFull(receipt.createdAt))
        out.align(false)
        fieldOrder.forEach { key ->
            when (key) {
                "CUSTOMER" -> if (showCustomerName && !receipt.customerName.isNullOrBlank()) out.line("Customer: ${receipt.customerName}")
                "STAFF" -> if (showStaffName && !receipt.staffName.isNullOrBlank()) out.line("Received by: ${receipt.staffName}")
            }
        }
        receipt.details.forEach { (label, value) -> out.line("$label: $value") }
        out.line("-".repeat(lineWidth))
        receipt.lines.forEach { line ->
            if (line.bold) out.bold(true)
            out.line(totalRow(line.label, Money.format(line.amount), lineWidth))
            if (line.bold) out.bold(false)
        }
        out.line("-".repeat(lineWidth))
        if (showAmountInWords) out.line("(${NumberToWords.amountInWords(receipt.amountReceived, onBill = true)})")
        receipt.status?.let {
            out.bold(true)
            out.line(if (receipt.statusIsDue) it else "** $it **")
            out.bold(false)
        }
        if (!receipt.note.isNullOrBlank()) out.line("Note: ${receipt.note}")

        out.line()
        out.line()
        out.line("Received by: " + "_".repeat((lineWidth - 13).coerceAtLeast(4)))
        out.align(true)
        out.line()
        out.line(footerMessage)
        out.feedAndCut()
        // The printer commands are all below 0x80, so a higher byte is non-ASCII text.
        return out.toByteArray().takeIf { bytes -> bytes.none { it < 0 } }
    }

    private fun totalRow(label: String, value: String, lineWidth: Int): String =
        label + padStart(value, (lineWidth - label.length).coerceAtLeast(0))

    private fun padStart(value: String, totalPad: Int): String {
        val pad = totalPad - value.length
        return if (pad > 0) " ".repeat(pad) + value else value
    }
}
