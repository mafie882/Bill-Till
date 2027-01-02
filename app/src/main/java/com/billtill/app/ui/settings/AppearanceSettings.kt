package com.billtill.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.billtill.app.R
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.str
import com.billtill.app.ui.theme.AccentPreset
import com.billtill.app.ui.theme.CornerStyle
import com.billtill.app.ui.theme.NicknameSize
import com.billtill.app.ui.theme.TextSize
import com.billtill.app.ui.theme.ThemeMode
import com.billtill.app.ui.theme.ThemeState
import com.billtill.app.ui.theme.colorSchemeFor
import com.billtill.app.ui.theme.isAppDark

@Composable
fun AppearanceSettings() {
    val context = LocalContext.current
    val dark = isAppDark()

    Chips(ThemeMode.entries, ThemeState.mode, { it.label }) {
        ThemeState.mode = it
        SettingsPrefs.setThemeMode(context, it)
    }

    Heading(str(R.string.accent_color))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AccentPreset.entries.forEach { preset ->
            ThemeCard(
                label = preset.label.substringBefore(" ("),
                scheme = colorSchemeFor(context, preset, dark),
                selected = ThemeState.preset == preset
            ) {
                ThemeState.preset = preset
                SettingsPrefs.setAccentPreset(context, preset)
            }
        }
    }
    Spacer(Modifier.height(8.dp))

    SwitchRow(str(R.string.pure_black), str(R.string.pure_black_hint), ThemeState.pureBlack) {
        ThemeState.pureBlack = it
        SettingsPrefs.setPureBlack(context, it)
    }
    SwitchRow(str(R.string.high_contrast), str(R.string.high_contrast_hint), ThemeState.highContrast) {
        ThemeState.highContrast = it
        SettingsPrefs.setHighContrast(context, it)
    }

    Heading(str(R.string.text_size))
    Chips(TextSize.entries, ThemeState.textSize, { it.label }) {
        SettingsPrefs.setTextSize(context, it)
        // MainActivity restarts the screen when it sees the new size.
        ThemeState.textSize = it
    }

    Heading(str(R.string.nickname_size))
    Chips(NicknameSize.entries, ThemeState.nicknameSize, { it.label }) {
        ThemeState.nicknameSize = it
        SettingsPrefs.setNicknameSize(context, it)
    }

    Heading(str(R.string.corners))
    Chips(CornerStyle.entries, ThemeState.corners, { it.label }) {
        ThemeState.corners = it
        SettingsPrefs.setCornerStyle(context, it)
    }
}

@Composable
private fun Heading(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun <T> Chips(options: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            FilterChip(selected = option == current, onClick = { onPick(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(hint, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A tiny Sell screen drawn in a theme's own colours. */
@Composable
private fun ThemeCard(label: String, scheme: ColorScheme, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(84.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.background,
            border = BorderStroke(
                if (selected) 3.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(Modifier.fillMaxWidth().padding(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Bar(scheme.onBackground, Modifier.width(32.dp).height(5.dp))
                    Spacer(Modifier.weight(1f))
                    if (selected) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Spacer(Modifier.size(12.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(2) {
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(scheme.surfaceContainerHighest)
                                .padding(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Bar(scheme.onSurfaceVariant, Modifier.fillMaxWidth().height(4.dp))
                            Bar(scheme.primary, Modifier.width(16.dp).height(5.dp))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().background(scheme.surfaceContainer).padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Bar(scheme.secondaryContainer, Modifier.width(18.dp).height(8.dp))
                    Bar(scheme.tertiary, Modifier.size(8.dp))
                    Bar(scheme.outline, Modifier.size(8.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Bar(color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(color))
}
