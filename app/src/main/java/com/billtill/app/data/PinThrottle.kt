package com.billtill.app.data

/**
 * How long to wait after wrong PINs. Plain Kotlin, so it is unit-tested;
 * [PinGuard] stores the state. Times are milliseconds since the phone started,
 * which changing the phone's clock doesn't move.
 *
 * The wait only ever delays: there is no way to be locked out for good.
 */
object PinThrottle {
    const val FREE_TRIES = 5
    private const val FIRST_WAIT_MS = 30_000L
    const val MAX_WAIT_MS = 5 * 60_000L
    /** Wrong tries are forgotten after this long without another one. */
    const val FORGET_AFTER_MS = 15 * 60_000L

    data class State(val fails: Int = 0, val lastFailAt: Long = 0L)

    /** [state] as it stands at [now]. */
    fun current(state: State, now: Long): State = when {
        state.fails <= 0 -> State()
        // The phone was restarted: start the wait again rather than guess.
        now < state.lastFailAt -> state.copy(lastFailAt = now)
        now - state.lastFailAt >= FORGET_AFTER_MS -> State()
        else -> state
    }

    fun failed(state: State, now: Long): State = State(current(state, now).fails + 1, now)

    /** How much longer before another PIN may be tried; 0 when it may be now. */
    fun remaining(state: State, now: Long): Long {
        val s = current(state, now)
        if (s.fails < FREE_TRIES) return 0L
        // 30 s, 1 min, 2 min, 4 min, then 5 min.
        val doublings = (s.fails - FREE_TRIES).coerceAtMost(10)
        val wait = (FIRST_WAIT_MS shl doublings).coerceAtMost(MAX_WAIT_MS)
        return (wait - (now - s.lastFailAt)).coerceAtLeast(0L)
    }
}
