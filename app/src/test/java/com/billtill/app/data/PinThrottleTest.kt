package com.billtill.app.data

import com.billtill.app.data.PinThrottle.State
import org.junit.Assert.assertEquals
import org.junit.Test

class PinThrottleTest {
    private fun failTimes(n: Int, at: Long = 1_000L): State {
        var s = State()
        repeat(n) { s = PinThrottle.failed(s, at) }
        return s
    }

    @Test fun firstFourWrongPinsDoNotWait() {
        assertEquals(0L, PinThrottle.remaining(failTimes(4), 1_000L))
    }

    @Test fun waitStartsAtFiveAndDoublesUpToFiveMinutes() {
        assertEquals(30_000L, PinThrottle.remaining(failTimes(5), 1_000L))
        assertEquals(60_000L, PinThrottle.remaining(failTimes(6), 1_000L))
        assertEquals(240_000L, PinThrottle.remaining(failTimes(8), 1_000L))
        assertEquals(PinThrottle.MAX_WAIT_MS, PinThrottle.remaining(failTimes(9), 1_000L))
        assertEquals(PinThrottle.MAX_WAIT_MS, PinThrottle.remaining(failTimes(200), 1_000L))
    }

    @Test fun waitRunsOut() {
        assertEquals(10_000L, PinThrottle.remaining(failTimes(5), 21_000L))
        assertEquals(0L, PinThrottle.remaining(failTimes(5), 31_000L))
    }

    @Test fun oldWrongPinsAreForgotten() {
        val later = 1_000L + PinThrottle.FORGET_AFTER_MS
        assertEquals(State(1, later), PinThrottle.failed(failTimes(9), later))
    }

    @Test fun restartingThePhoneStartsTheWaitAgain() {
        val before = failTimes(5, at = 900_000L)
        assertEquals(30_000L, PinThrottle.remaining(before, 5_000L))
    }
}
