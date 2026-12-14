package com.openpos.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.openpos.app.i18n.Lang
import com.openpos.app.ui.navigation.OpenPosNavGraph
import com.openpos.app.ui.theme.OpenPosTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        Lang.refresh()
        // An override, not a wrapped context: printing needs the Activity's own base context.
        Lang.activityOverride()?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OpenPosTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    OpenPosNavGraph()
                }
            }
        }
    }
}
