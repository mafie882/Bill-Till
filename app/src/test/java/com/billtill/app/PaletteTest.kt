package com.billtill.app

import com.billtill.app.ui.theme.Hue
import com.billtill.app.ui.theme.Palette
import com.billtill.app.ui.theme.Style
import com.billtill.app.ui.theme.luminance
import com.billtill.app.ui.theme.onBlack
import com.billtill.app.ui.theme.palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    private fun ratio(a: Long, b: Long): Double {
        val x = luminance(a) + 0.05
        val y = luminance(b) + 0.05
        return maxOf(x, y) / minOf(x, y)
    }

    private fun check(name: String, p: Palette, text: Double) {
        val pairs = listOf(
            p.onSurface to p.surface, p.onSurface to p.surfaceContainerHighest,
            p.onPrimary to p.primary, p.onSecondary to p.secondary, p.onTertiary to p.tertiary,
            p.onPrimaryContainer to p.primaryContainer, p.onSecondaryContainer to p.secondaryContainer,
            p.onTertiaryContainer to p.tertiaryContainer, p.onErrorContainer to p.errorContainer,
            p.onSurfaceVariant to p.surfaceVariant, p.onError to p.error,
            // Prices are drawn in the accent colour on a product tile.
            p.primary to p.surfaceContainerLow, p.error to p.surfaceContainerLow
        )
        pairs.forEachIndexed { i, (front, back) ->
            assertTrue("$name pair $i: ${ratio(front, back)}", ratio(front, back) >= 4.5)
        }
        assertTrue("$name body text", ratio(p.onSurface, p.surface) >= text)
    }

    /** Every hue around the wheel, weak and strong, at the lightest accent a theme uses. */
    @Test fun everyHueStaysReadable() {
        for (hue in 0 until 360 step 15) for (saturation in listOf(0.05, 0.5, 1.0)) {
            val h = Hue(hue.toDouble(), saturation)
            val style = Style(h, h, h, Hue(hue.toDouble(), saturation * 0.35), 44.0)
            val name = "hue $hue saturation $saturation"
            check("$name light", palette(style, dark = false), 12.0)
            check("$name dark", palette(style, dark = true), 10.0)
            check("$name black", palette(style, dark = true).onBlack(), 12.0)
            check("$name light contrast", palette(style, dark = false, contrast = true), 18.0)
            check("$name dark contrast", palette(style, dark = true, contrast = true), 18.0)
        }
    }

    @Test fun blackModeHasATrueBlackPage() {
        val h = Hue(200.0, 0.8)
        val p = palette(Style(h, h, h, h), dark = true).onBlack()
        assertEquals(0xFF000000L, p.background)
        assertEquals(0xFF000000L, p.surface)
    }
}
