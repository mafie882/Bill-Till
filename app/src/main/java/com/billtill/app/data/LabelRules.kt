package com.billtill.app.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.oned.Code128Writer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.random.Random

/** What kind of code a product label carries. */
enum class LabelCode { BARCODE, QR }

/** The rules behind product labels, in plain Kotlin so they can be unit-tested. */
object LabelRules {
    /** Most labels sent in one go, so a slip of the finger can't empty the roll. */
    const val MAX_LABELS = 200

    /** A label is 48 mm wide: the printable width of 58 mm paper, at 8 dots to the millimetre. */
    const val LABEL_WIDTH = 384

    /** Blank dots kept on each side of a barcode, so a scanner can find where it starts. */
    const val QUIET_ZONE = 20

    /** Narrowest bar, in printer dots, that scans reliably. */
    private const val MIN_BAR_DOTS = 2

    /**
     * Which of [ids] "Select all" gives one label each: those with none yet,
     * in order, only as far as [MAX_LABELS] allows. Counts already set stay.
     */
    fun toSelect(ids: List<Long>, copies: Map<Long, Int>): List<Long> {
        val room = (MAX_LABELS - copies.values.sum()).coerceAtLeast(0)
        return ids.filter { (copies[it] ?: 0) == 0 }.take(room)
    }

    /** The bars of [text] as Code 128, or null if it can't be printed so that it scans. */
    fun barcodeBars(text: String): BooleanArray? {
        // Printable ASCII only: that is what Code 128 and the scanner agree on.
        if (text.isBlank() || text.any { it.code !in 32..126 }) return null
        val matrix = runCatching {
            Code128Writer().encode(text, BarcodeFormat.CODE_128, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
        }.getOrNull() ?: return null
        if (matrix.width * MIN_BAR_DOTS > LABEL_WIDTH - 2 * QUIET_ZONE) return null
        return BooleanArray(matrix.width) { matrix[it, 0] }
    }

    /** [text] as a QR code, one cell per module, or null if it is blank or too long. */
    fun qrCells(text: String): Array<BooleanArray>? {
        if (text.isBlank()) return null
        val hints = buildMap<EncodeHintType, Any> {
            put(EncodeHintType.MARGIN, 0)
            put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
            if (text.any { it.code > 127 }) put(EncodeHintType.CHARACTER_SET, "UTF-8")
        }
        val matrix = runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints) }
            .getOrNull() ?: return null
        return Array(matrix.height) { y -> BooleanArray(matrix.width) { x -> matrix[x, y] } }
    }

    fun canPrint(code: String, type: LabelCode): Boolean = when (type) {
        LabelCode.BARCODE -> barcodeBars(code) != null
        LabelCode.QR -> qrCells(code) != null
    }

    /**
     * A new barcode for a product that has none: "2" (the prefix shops use for
     * their own codes) and 9 random digits. Random rather than counted, so two
     * shops making codes on their own phones are very unlikely to pick the same.
     */
    fun newCode(random: Random = Random.Default): String =
        "2" + random.nextInt(1_000_000_000).toString().padStart(9, '0')

    /** How many whole cells of [size], [gap] apart, fit in [space]; never less than one. */
    fun fitCount(space: Float, size: Float, gap: Float): Int =
        ((space + gap) / (size + gap)).toInt().coerceAtLeast(1)
}
