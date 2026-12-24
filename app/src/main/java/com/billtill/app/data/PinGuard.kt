package com.billtill.app.data

import android.content.Context
import android.os.SystemClock

/**
 * The count of wrong PINs, shared by every place that asks for one. Saved, so
 * closing the app doesn't reset it; in its own prefs file, so a backup neither
 * carries nor replaces it.
 */
object PinGuard {
    private fun prefs(context: Context) =
        context.getSharedPreferences("billtill_pin_guard", Context.MODE_PRIVATE)

    private fun load(context: Context, now: Long): PinThrottle.State {
        val p = prefs(context)
        val saved = PinThrottle.State(p.getInt("fails", 0), p.getLong("last_fail_at", 0L))
        val state = PinThrottle.current(saved, now)
        if (state != saved) save(context, state)
        return state
    }

    private fun save(context: Context, state: PinThrottle.State) {
        prefs(context).edit()
            .putInt("fails", state.fails)
            .putLong("last_fail_at", state.lastFailAt)
            .apply()
    }

    fun remainingMs(context: Context): Long {
        val now = SystemClock.elapsedRealtime()
        return PinThrottle.remaining(load(context, now), now)
    }

    /** Counts a wrong PIN and returns how long to wait now. */
    fun recordFailure(context: Context): Long {
        val now = SystemClock.elapsedRealtime()
        val state = PinThrottle.failed(load(context, now), now)
        save(context, state)
        return PinThrottle.remaining(state, now)
    }

    /** Only for an admin getting in: a cashier's own PIN must not reset the count. */
    fun clear(context: Context) = save(context, PinThrottle.State())
}
