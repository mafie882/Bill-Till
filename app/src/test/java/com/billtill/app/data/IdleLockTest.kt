package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class IdleLockTest {
    private fun limit(
        lockOn: Boolean = true,
        isAdmin: Boolean = false,
        onSettings: Boolean = false,
        onAdminScreen: Boolean = false,
        pinUnlocked: Boolean = false
    ) = IdleLock.limit(lockOn, isAdmin, onSettings, onAdminScreen, pinUnlocked)

    @Test fun anAdminsLoginGetsFiveMinutesOnAdminScreens() {
        assertEquals(300_000L, limit(isAdmin = true, onSettings = true))
        assertEquals(300_000L, limit(isAdmin = true, onAdminScreen = true))
    }

    @Test fun anAdminsPinOnAStaffLoginGetsOneMinute() {
        assertEquals(60_000L, limit(onSettings = true, pinUnlocked = true))
        assertEquals(60_000L, limit(onAdminScreen = true))
    }

    @Test fun nothingElseIsTimed() {
        assertEquals(null, limit(onSettings = true))
        assertEquals(null, limit(isAdmin = true))
        assertEquals(null, limit(pinUnlocked = true))
        assertEquals(null, limit(lockOn = false, isAdmin = true, onSettings = true))
    }
}
