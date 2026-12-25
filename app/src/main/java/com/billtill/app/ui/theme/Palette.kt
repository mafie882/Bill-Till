package com.billtill.app.ui.theme

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.pow

/*
 * Every theme's colours, worked out from a few hues. Plain Kotlin (ARGB longs,
 * no Compose) so that readability can be unit tested: see PaletteTest.
 *
 * A "tone" is perceived lightness from 0 (black) to 100 (white). Two colours
 * far enough apart in tone stay readable whatever their hue.
 */

/** A hue (0-360) and how strong it is (0-1). */
data class Hue(val hue: Double, val saturation: Double)

/** What makes one named style: its three accents, the tint of its greys, and how light the accent is. */
data class Style(
    val primary: Hue,
    val secondary: Hue,
    val tertiary: Hue,
    val neutral: Hue,
    val lightTone: Double = 40.0
)

data class Palette(
    val primary: Long, val onPrimary: Long, val primaryContainer: Long, val onPrimaryContainer: Long,
    val inversePrimary: Long,
    val secondary: Long, val onSecondary: Long, val secondaryContainer: Long, val onSecondaryContainer: Long,
    val tertiary: Long, val onTertiary: Long, val tertiaryContainer: Long, val onTertiaryContainer: Long,
    val error: Long, val onError: Long, val errorContainer: Long, val onErrorContainer: Long,
    val background: Long, val onBackground: Long, val surface: Long, val onSurface: Long,
    val surfaceVariant: Long, val onSurfaceVariant: Long,
    val inverseSurface: Long, val inverseOnSurface: Long,
    val outline: Long, val outlineVariant: Long,
    val surfaceDim: Long, val surfaceBright: Long,
    val surfaceContainerLowest: Long, val surfaceContainerLow: Long, val surfaceContainer: Long,
    val surfaceContainerHigh: Long, val surfaceContainerHighest: Long
)

private fun channel(value: Double): Double =
    if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)

/** WCAG relative luminance of an ARGB colour. */
fun luminance(argb: Long): Double =
    0.2126 * channel((argb shr 16 and 0xFF) / 255.0) +
        0.7152 * channel((argb shr 8 and 0xFF) / 255.0) +
        0.0722 * channel((argb and 0xFF) / 255.0)

private fun hsl(hue: Double, saturation: Double, lightness: Double): Long {
    val chroma = (1 - abs(2 * lightness - 1)) * saturation
    fun part(n: Int): Long {
        val k = (n + hue / 30) % 12
        val value = lightness - chroma / 2 * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0))
        return Math.round(value.coerceIn(0.0, 1.0) * 255)
    }
    return 0xFF000000L or (part(0) shl 16) or (part(8) shl 8) or part(4)
}

/** The colour of this hue with the given tone. */
fun tone(hue: Hue, tone: Double): Long {
    var low = 0.0
    var high = 1.0
    repeat(20) {
        val middle = (low + high) / 2
        val y = luminance(hsl(hue.hue, hue.saturation, middle))
        val reached = if (y > 0.008856) 116 * cbrt(y) - 16 else 903.3 * y
        if (reached < tone) low = middle else high = middle
    }
    return hsl(hue.hue, hue.saturation, (low + high) / 2)
}

private val ERROR = Hue(2.0, 0.75)

/** [contrast] is the "bright shop" mode: darker (or whiter) text, plain backgrounds, visible lines. */
fun palette(style: Style, dark: Boolean, contrast: Boolean = false): Palette {
    fun pick(light: Int, darkTone: Int, strongLight: Int = light, strongDark: Int = darkTone): Double =
        (if (dark) { if (contrast) strongDark else darkTone } else { if (contrast) strongLight else light }).toDouble()

    val accentTone = when {
        dark -> if (contrast) 90.0 else 80.0
        contrast -> 25.0
        else -> style.lightTone
    }
    fun accent(h: Hue) = tone(h, accentTone)
    fun onAccent(h: Hue) = tone(h, pick(100, 20, 100, 5))
    fun container(h: Hue) = tone(h, pick(90, 30, 84, 35))
    fun onContainer(h: Hue) = tone(h, pick(10, 90, 0, 100))
    val n = style.neutral
    // Lines and the variant surface carry a little more of the tint than the page does.
    val v = Hue(n.hue, minOf(1.0, n.saturation * 1.3))

    val page = tone(n, pick(98, 6, 100, 3))
    val text = tone(n, pick(10, 90, 0, 100))
    return Palette(
        primary = accent(style.primary), onPrimary = onAccent(style.primary),
        primaryContainer = container(style.primary), onPrimaryContainer = onContainer(style.primary),
        inversePrimary = tone(style.primary, pick(80, 40)),
        secondary = accent(style.secondary), onSecondary = onAccent(style.secondary),
        secondaryContainer = container(style.secondary), onSecondaryContainer = onContainer(style.secondary),
        tertiary = accent(style.tertiary), onTertiary = onAccent(style.tertiary),
        tertiaryContainer = container(style.tertiary), onTertiaryContainer = onContainer(style.tertiary),
        error = accent(ERROR), onError = onAccent(ERROR),
        errorContainer = container(ERROR), onErrorContainer = onContainer(ERROR),
        background = page, onBackground = text, surface = page, onSurface = text,
        surfaceVariant = tone(v, pick(90, 30, 92, 22)),
        onSurfaceVariant = tone(v, pick(30, 80, 10, 95)),
        inverseSurface = tone(n, pick(20, 90)), inverseOnSurface = tone(n, pick(95, 20)),
        outline = tone(v, pick(50, 60, 20, 85)),
        outlineVariant = tone(v, pick(80, 30, 45, 60)),
        surfaceDim = tone(n, pick(87, 6, 85, 3)),
        surfaceBright = tone(n, pick(98, 24, 100, 24)),
        surfaceContainerLowest = tone(n, pick(100, 4, 100, 0)),
        surfaceContainerLow = tone(n, pick(96, 10, 98, 8)),
        surfaceContainer = tone(n, pick(94, 12, 95, 10)),
        surfaceContainerHigh = tone(n, pick(92, 17, 93, 14)),
        surfaceContainerHighest = tone(n, pick(90, 22, 91, 18))
    )
}

private const val BLACK = 0xFF000000L

/** A dark palette on a true black page; cards stay just visible above it. */
fun Palette.onBlack(): Palette {
    val grey = Hue(0.0, 0.0)
    return copy(
        background = BLACK, surface = BLACK, surfaceDim = BLACK, surfaceContainerLowest = BLACK,
        surfaceContainerLow = tone(grey, 7.0),
        surfaceContainer = tone(grey, 9.0),
        surfaceContainerHigh = tone(grey, 12.0),
        surfaceContainerHighest = tone(grey, 15.0)
    )
}
