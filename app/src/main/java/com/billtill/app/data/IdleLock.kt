package com.billtill.app.data

/**
 * How long the admin's screens stay open with nobody touching the phone, while
 * the PIN lock is on (owner's rule, 29 Dec).
 */
object IdleLock {
    /** An admin's own login. When it runs out the app goes to the PIN screen. */
    const val ADMIN_MS = 5 * 60_000L

    /** An admin's PIN typed in Settings on someone else's login. When it runs out Settings locks again. */
    const val PIN_UNLOCK_MS = 60_000L

    /**
     * The limit that applies now, or null for none.
     *
     * @param onSettings the Settings screen is showing
     * @param onAdminScreen Staff or the bill designer is showing: only an admin,
     *   or an admin's PIN, leads there
     * @param pinUnlocked an admin's PIN has opened the admin part of Settings
     */
    fun limit(
        lockOn: Boolean,
        isAdmin: Boolean,
        onSettings: Boolean,
        onAdminScreen: Boolean,
        pinUnlocked: Boolean,
        adminMs: Long = ADMIN_MS,
        pinMs: Long = PIN_UNLOCK_MS
    ): Long? = when {
        !lockOn || !(onSettings || onAdminScreen) -> null
        isAdmin -> adminMs
        onAdminScreen || pinUnlocked -> pinMs
        else -> null
    }
}
