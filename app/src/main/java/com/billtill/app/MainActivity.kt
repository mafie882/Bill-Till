package com.billtill.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.billtill.app.i18n.Lang
import com.billtill.app.ui.navigation.BillTillNavGraph
import com.billtill.app.ui.theme.BillTillTheme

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
            BillTillTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BillTillNavGraph()
                }
            }
        }
    }
}
