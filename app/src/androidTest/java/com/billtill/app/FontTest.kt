package com.billtill.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.platform.app.InstrumentationRegistry
import com.billtill.app.receipt.BillData
import com.billtill.app.receipt.BillElement
import com.billtill.app.receipt.BillFontFamily
import com.billtill.app.receipt.ElementType
import com.billtill.app.receipt.LetterWidth
import com.billtill.app.receipt.ReceiptRenderer
import org.junit.Assert.assertFalse
import org.junit.Test

/** Each typeface of the bill designer must really draw differently on Android. */
class FontTest {
    @Test fun everyTypefaceDrawsItsOwnLetters() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val renderer = ReceiptRenderer(BillData.sample(context, null))
        val drawn = BillFontFamily.entries.associateWith { family ->
            val block = BillElement(
                type = ElementType.TEXT, content = "Grand Total 1234567890",
                x = 0f, y = 0f, width = 384f, height = 60f, fontSize = 30f, fontFamily = family
            )
            Bitmap.createBitmap(384, 60, Bitmap.Config.ARGB_8888).also { renderer.draw(Canvas(it), block) }
        }
        for ((a, first) in drawn) for ((b, second) in drawn) {
            if (a < b) assertFalse("$a and $b look the same", first.sameAs(second))
        }
    }

    @Test fun letterWidthAndExtraDarkChangeBanglaToo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val renderer = ReceiptRenderer(BillData.sample(context, null))
        val plain = BillElement(
            type = ElementType.TEXT, content = "মোট টাকা",
            x = 0f, y = 0f, width = 384f, height = 60f, fontSize = 30f
        )
        fun draw(e: BillElement) =
            Bitmap.createBitmap(384, 60, Bitmap.Config.ARGB_8888).also { renderer.draw(Canvas(it), e) }
        val before = draw(plain)
        assertFalse("narrow", before.sameAs(draw(plain.copy(letterWidth = LetterWidth.NARROW))))
        assertFalse("wide", before.sameAs(draw(plain.copy(letterWidth = LetterWidth.WIDE))))
        assertFalse("extra dark", before.sameAs(draw(plain.copy(extraDark = true))))
    }
}
