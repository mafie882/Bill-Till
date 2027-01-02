package com.billtill.app.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.i18n.str

enum class ThemeMode(@StringRes private val labelRes: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark);

    val label: String get() = str(labelRes)
}

/** The colour themes. The names are stored in settings and backups, so don't rename them. */
enum class AccentPreset(@StringRes private val labelRes: Int, val style: Style) {
    // DYNAMIC takes its colours from the wallpaper; its style is only for phones older than Android 12.
    DYNAMIC(R.string.accent_dynamic, BLUE_STYLE),
    BLUE(R.string.accent_blue, BLUE_STYLE),
    GREEN(R.string.accent_green, Style(Hue(123.0, 0.50), Hue(212.0, 0.45), Hue(42.0, 0.85), Hue(123.0, 0.10))),
    PURPLE(R.string.accent_purple, Style(Hue(280.0, 0.65), Hue(250.0, 0.30), Hue(330.0, 0.55), Hue(280.0, 0.12))),
    ORANGE(R.string.accent_orange, Style(Hue(22.0, 1.00), Hue(30.0, 0.45), Hue(175.0, 0.60), Hue(28.0, 0.22), 44.0)),
    RED(R.string.accent_red, Style(Hue(0.0, 0.68), Hue(10.0, 0.30), Hue(40.0, 0.80), Hue(0.0, 0.12))),
    TEAL(R.string.accent_teal, Style(Hue(170.0, 1.00), Hue(175.0, 0.30), Hue(260.0, 0.45), Hue(170.0, 0.10))),
    OCEAN(R.string.accent_ocean, Style(Hue(198.0, 0.95), Hue(220.0, 0.50), Hue(12.0, 0.75), Hue(205.0, 0.30))),
    FOREST(R.string.accent_forest, Style(Hue(95.0, 0.45), Hue(30.0, 0.40), Hue(175.0, 0.40), Hue(55.0, 0.20))),
    SUNSET(R.string.accent_sunset, Style(Hue(12.0, 0.80), Hue(335.0, 0.55), Hue(265.0, 0.50), Hue(20.0, 0.35), 44.0)),
    ROSE(R.string.accent_rose, Style(Hue(338.0, 0.70), Hue(350.0, 0.30), Hue(25.0, 0.65), Hue(340.0, 0.25))),
    GRAPHITE(R.string.accent_graphite, Style(Hue(215.0, 0.14), Hue(215.0, 0.08), Hue(40.0, 0.85), Hue(215.0, 0.05), 32.0));

    val label: String get() = str(labelRes)
}

private val BLUE_STYLE: Style
    get() = Style(Hue(212.0, 0.80), Hue(212.0, 0.35), Hue(42.0, 0.85), Hue(212.0, 0.14))

/** How much bigger than the phone's own text size the app draws its text. */
enum class TextSize(@StringRes private val labelRes: Int, val factor: Float) {
    NORMAL(R.string.text_size_normal, 1f),
    LARGE(R.string.text_size_large, 1.15f),
    LARGER(R.string.text_size_larger, 1.3f);

    val label: String get() = str(labelRes)
}

/** How big a product's nickname is on the Sell screen. */
enum class NicknameSize(@StringRes private val labelRes: Int) {
    SMALL(R.string.nickname_small), MEDIUM(R.string.nickname_medium), LARGE(R.string.text_size_large);

    val label: String get() = str(labelRes)
}

enum class CornerStyle(@StringRes private val labelRes: Int) {
    ROUNDED(R.string.corners_rounded), SQUARE(R.string.corners_square);

    val label: String get() = str(labelRes)
}

/**
 * Live, in-memory theme selection — read by [BillTillTheme] everywhere in
 * the app. Changing these properties recomposes the whole app immediately
 * (text size restarts the screen, see MainActivity). The settings screen
 * also persists them via SettingsPrefs, and SettingsPrefs.loadTheme reads
 * them back at launch and after a restore.
 */
object ThemeState {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    var preset by mutableStateOf(AccentPreset.BLUE)
    var pureBlack by mutableStateOf(false)
    var highContrast by mutableStateOf(false)
    var textSize by mutableStateOf(TextSize.NORMAL)
    var corners by mutableStateOf(CornerStyle.ROUNDED)
    var nicknameSize by mutableStateOf(NicknameSize.MEDIUM)
}

@Composable
fun isAppDark(): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (ThemeState.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

private fun Palette.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        error = Color(error), onError = Color(onError),
        errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
        outline = Color(outline), outlineVariant = Color(outlineVariant),
        surfaceDim = Color(surfaceDim), surfaceBright = Color(surfaceBright),
        surfaceContainerLowest = Color(surfaceContainerLowest),
        surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainer = Color(surfaceContainer),
        surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest)
    )
}

/** Working a palette out takes thousands of sums, so each one is done once. Main thread only. */
private val paletteCache = HashMap<Triple<Style, Boolean, Boolean>, Palette>()

/** The colours [preset] gives with the current black and contrast switches. */
fun colorSchemeFor(context: Context, preset: AccentPreset, dark: Boolean): ColorScheme {
    val black = dark && ThemeState.pureBlack
    val contrast = ThemeState.highContrast
    if (preset == AccentPreset.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        var scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (contrast) {
            val page = if (dark) Color.Black else Color.White
            val text = if (dark) Color.White else Color.Black
            scheme = scheme.copy(
                background = page, surface = page, onBackground = text, onSurface = text,
                onSurfaceVariant = text, outline = text
            )
        }
        if (black) {
            scheme = scheme.copy(
                background = Color.Black, surface = Color.Black,
                surfaceDim = Color.Black, surfaceContainerLowest = Color.Black
            )
        }
        return scheme
    }
    val style = preset.style
    val colors = paletteCache.getOrPut(Triple(style, dark, contrast)) { palette(style, dark, contrast) }
    return (if (black) colors.onBlack() else colors).toColorScheme(dark)
}

private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(2.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp)
)

@Composable
fun BillTillTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = colorSchemeFor(context, ThemeState.preset, isAppDark()),
        typography = Typography,
        shapes = if (ThemeState.corners == CornerStyle.SQUARE) SquareShapes else Shapes(),
        content = content
    )
}
