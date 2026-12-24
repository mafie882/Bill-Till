package com.billtill.app.ui.theme

import androidx.annotation.StringRes
import com.billtill.app.i18n.str
import com.billtill.app.R
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode(@StringRes private val labelRes: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark);

    val label: String get() = str(labelRes)
}

enum class AccentPreset(@StringRes private val labelRes: Int, val swatch: Color) {
    DYNAMIC(R.string.accent_dynamic, Color(0xFF1565C0)),
    BLUE(R.string.accent_blue, Color(0xFF1565C0)),
    GREEN(R.string.accent_green, Color(0xFF2E7D32)),
    PURPLE(R.string.accent_purple, Color(0xFF6A1B9A)),
    ORANGE(R.string.accent_orange, Color(0xFFE65100)),
    RED(R.string.accent_red, Color(0xFFC62828)),
    TEAL(R.string.accent_teal, Color(0xFF00695C));

    val label: String get() = str(labelRes)
}

/**
 * Live, in-memory theme selection — read by [BillTillTheme] everywhere in
 * the app. Changing these two properties recomposes the whole app
 * immediately; SettingsScreen is responsible for also persisting them via
 * SettingsPrefs so the choice survives a restart (see BillTillApp.onCreate,
 * which loads the saved values into this object at launch).
 */
object ThemeState {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    var preset by mutableStateOf(AccentPreset.BLUE)
}

private val Red40 = Color(0xFFC62828)
private val Red80 = Color(0xFFEF9A9A)

private data class SchemePair(val light: ColorScheme, val dark: ColorScheme)

private fun schemeFor(primaryLight: Color, primaryDark: Color, secondary: Color, tertiary: Color): SchemePair =
    SchemePair(
        light = lightColorScheme(primary = primaryLight, secondary = secondary, tertiary = tertiary, error = Red40),
        dark = darkColorScheme(primary = primaryDark, secondary = secondary, tertiary = tertiary, error = Red80)
    )

private val presetSchemes: Map<AccentPreset, SchemePair> = mapOf(
    AccentPreset.BLUE to schemeFor(Color(0xFF1565C0), Color(0xFF90CAF9), Color(0xFF2E7D32), Color(0xFFF9A825)),
    AccentPreset.GREEN to schemeFor(Color(0xFF2E7D32), Color(0xFF81C995), Color(0xFF1565C0), Color(0xFFF9A825)),
    AccentPreset.PURPLE to schemeFor(Color(0xFF6A1B9A), Color(0xFFCE93D8), Color(0xFF00897B), Color(0xFFF9A825)),
    AccentPreset.ORANGE to schemeFor(Color(0xFFE65100), Color(0xFFFFB74D), Color(0xFF00695C), Color(0xFF5E35B1)),
    AccentPreset.RED to schemeFor(Color(0xFFC62828), Color(0xFFEF9A9A), Color(0xFF00695C), Color(0xFFF9A825)),
    AccentPreset.TEAL to schemeFor(Color(0xFF00695C), Color(0xFF80CBC4), Color(0xFF5E35B1), Color(0xFFF9A825))
)

@Composable
fun BillTillTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (ThemeState.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        ThemeState.preset == AccentPreset.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        ThemeState.preset == AccentPreset.DYNAMIC ->
            // Dynamic color needs Android 12+; fall back to the blue preset on older phones.
            presetSchemes.getValue(AccentPreset.BLUE).let { if (darkTheme) it.dark else it.light }
        else ->
            presetSchemes.getValue(ThemeState.preset).let { if (darkTheme) it.dark else it.light }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
