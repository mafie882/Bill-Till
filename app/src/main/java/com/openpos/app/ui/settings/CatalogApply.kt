package com.openpos.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.openpos.app.OpenPosApp
import com.openpos.app.data.outlets.CatalogFile
import com.openpos.app.data.outlets.CatalogSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Taking a catalog, run on the app's own scope and remembered here: turning the
 * phone or leaving Settings must not cancel it, and its outcome is still shown
 * afterwards. The outcome is kept unworded, so it follows the app's language.
 */
object CatalogApply {
    var busy by mutableStateOf(false)
        private set
    var done by mutableStateOf<CatalogSync.Report?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun start(app: OpenPosApp, file: CatalogFile) {
        if (busy) return
        clear()
        busy = true
        app.appScope.launch {
            try {
                done = CatalogSync.apply(app, app.repository, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun clear() {
        done = null
        error = null
    }
}
