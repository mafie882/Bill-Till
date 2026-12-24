package com.billtill.app.util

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
        val out = ByteArrayOutputStream()
        out.write(ESC); out.write('@'.code) // init
        out.raster(bitmap)
        out.feedAndCut()
        return out.toByteArray()
    }

    /**
     * Product labels, one after another with a single cut at the end. Each
     * picture is sent as many times as its count; they are taken one at a time,
     * so only one is in memory.
     */
    fun buildLabels(pictures: Sequence<Pair<Bitmap, Int>>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ESC); out.write('@'.code) // init
        for ((bitmap, copies) in pictures) {
            val bytes = ByteArrayOutputStream().also { it.raster(bitmap) }.toByteArray()
            bitmap.recycle()
            repeat(copies) { out.write(bytes) }
        }
        out.feedAndCut()
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.raster(bitmap: Bitmap) {
        val width = bitmap.width
        val rowBytes = (width + 7) / 8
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
            write(GS); write('v'.code); write('0'.code); write(0)
            write(rowBytes and 0xFF); write(rowBytes shr 8)
            write(rows and 0xFF); write(rows shr 8)
            write(band)
            top += rows
        }
    }

    private fun totalRow(label: String, value: String, lineWidth: Int): String =
        label + padStart(value, (lineWidth - label.length).coerceAtLeast(0))

    private fun padStart(value: String, totalPad: Int): String {
        val pad = totalPad - value.length
        return if (pad > 0) " ".repeat(pad) + value else value
    }
}
