package com.billtill.app.ui.common

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.billtill.app.data.IdleLock
import kotlinx.coroutines.delay

/** When the phone was last used, for [IdleLock]. */
object AdminIdle {
    // Variables only so the emulator tests needn't wait minutes.
    var adminMs = IdleLock.ADMIN_MS
    var pinMs = IdleLock.PIN_UNLOCK_MS

    /** Counts the time the phone is asleep too. */
    var lastUse = SystemClock.elapsedRealtime()
        private set

    fun touch() {
        lastUse = SystemClock.elapsedRealtime()
    }
}

/**
 * Notes every touch and key press, without taking it from what was touched. A
 * dialog or bottom sheet is a window of its own, so each one needs this too.
 * The phone's keyboard is not seen: text fields call [AdminIdle.touch].
 */
fun Modifier.countsAsUse(): Modifier = this
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                AdminIdle.touch()
            }
        }
    }
    .onPreviewKeyEvent {
        AdminIdle.touch()
        false
    }

/**
 * Calls [onExpired] once nothing has been used for [limit] milliseconds. Only
 * looks while the app is in front, so a file picker still gets its answer back;
 * the time spent away counts when the app returns. [busy] holds it off.
 */
@Composable
fun AdminIdleWatcher(limit: Long?, busy: () -> Boolean, onExpired: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val expired by rememberUpdatedState(onExpired)
    LaunchedEffect(limit, owner) {
        if (limit == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (busy()) {
                    AdminIdle.touch()
                } else if (SystemClock.elapsedRealtime() - AdminIdle.lastUse >= limit) {
                    AdminIdle.touch()
                    expired()
                }
                delay(500)
            }
        }
    }
}
