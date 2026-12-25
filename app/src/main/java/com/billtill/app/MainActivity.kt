package com.billtill.app

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.billtill.app.i18n.Lang
import com.billtill.app.ui.navigation.BillTillNavGraph
import com.billtill.app.ui.theme.BillTillTheme
import com.billtill.app.ui.theme.TextSize
import com.billtill.app.ui.theme.ThemeState
import com.billtill.app.ui.theme.isAppDark

class MainActivity : ComponentActivity() {
    /** The text size this screen was built with; a different one needs a restart. */
    private var textSize = TextSize.NORMAL

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        Lang.refresh()
        // An override, not a wrapped context: printing needs the Activity's own base context.
        textSize = ThemeState.textSize
        val language = Lang.activityOverride()
        if (language != null || textSize != TextSize.NORMAL) {
            // fontScale 0 means "not set". This reaches dialogs and menus too,
            // which a Compose-only override would miss.
            val override = language ?: Configuration().apply { fontScale = 0f }
            if (textSize != TextSize.NORMAL) {
                override.fontScale = newBase.resources.configuration.fontScale * textSize.factor
            }
            applyOverrideConfiguration(override)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // The status and navigation bar icons follow the app's theme, not the phone's.
            val dark = isAppDark()
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.argb(0xE6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1B, 0x1B, 0x1B)
                    ) { dark }
                )
                onDispose {}
            }
            // A restore can change the text size; wait for it to finish first.
            val busy by (application as BillTillApp).backupManager.busy.collectAsState()
            LaunchedEffect(ThemeState.textSize, busy) {
                if (busy == null && ThemeState.textSize != textSize) recreate()
            }
            BillTillTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BillTillNavGraph()
                }
            }
        }
    }
}
