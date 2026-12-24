package com.billtill.app.util

import android.content.Context
import android.widget.Toast
import com.billtill.app.BillTillApp
import com.billtill.app.R
import com.billtill.app.i18n.str
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Draws a paper and sends it to the thermal printer on the app's own scope, so
 * that leaving or turning the screen can't cut it off half-way. One at a time:
 * the printer takes a single connection.
 */
object ThermalPrint {
    private val mutex = Mutex()

    /** [draw] is given the app's context; it must not hold on to a screen. */
    fun send(
        context: Context,
        address: String,
        drawFailed: Int = R.string.couldnt_draw_bill,
        draw: suspend (Context) -> ByteArray
    ) {
        val app = context.applicationContext as BillTillApp
        Toast.makeText(app, str(R.string.printing), Toast.LENGTH_SHORT).show()
        app.appScope.launch {
            val message = mutex.withLock {
                val bytes = runCatching { draw(app) }.getOrNull()
                when {
                    bytes == null -> str(drawFailed)
                    BtPrinter.print(app, address, bytes).isSuccess -> str(R.string.sent_to_printer)
                    else -> str(R.string.printer_unreachable)
                }
            }
            Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
        }
    }
}
