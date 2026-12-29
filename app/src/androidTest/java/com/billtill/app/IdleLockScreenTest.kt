package com.billtill.app

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.billtill.app.data.IdleLock
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.ui.common.AdminIdle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The admin screens locking themselves, with the minutes cut to seconds. */
class IdleLockScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun setUp() {
        TestShop.wipe()
        AdminIdle.pinMs = 4_000
        AdminIdle.adminMs = 8_000
        runBlocking {
            TestShop.repository.saveStaff(StaffUser(name = "Admin", pin = "1111", role = "ADMIN"))
            TestShop.repository.saveStaff(StaffUser(name = "Cashier", pin = "3333"))
        }
        SettingsPrefs.setRequireStaffPin(TestShop.context, true)
    }

    @After fun tearDown() {
        AdminIdle.pinMs = IdleLock.PIN_UNLOCK_MS
        AdminIdle.adminMs = IdleLock.ADMIN_MS
        TestShop.wipe()
    }

    private fun string(@StringRes id: Int) = rule.activity.getString(id)
    private fun count(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun waitForText(text: String) = rule.waitUntil(20_000) { count(text) > 0 }
    private fun tap(text: String) {
        waitForText(text)
        rule.onNodeWithText(text).performClick()
    }
    private fun scrollTap(text: String) {
        waitForText(text)
        rule.onNodeWithText(text).performScrollTo().performClick()
    }
    private fun enterPin(pin: String) {
        waitForText(string(R.string.forgot_admin_pin))
        pin.forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.onNodeWithText(string(R.string.ok)).performClick()
    }
    private fun onStaffScreen() =
        rule.onAllNodesWithContentDescription(string(R.string.add_staff)).fetchSemanticsNodes().isNotEmpty()

    private fun cashierOpensStaffWithTheAdminPin() {
        enterPin("3333")
        tap(string(R.string.nav_settings))
        scrollTap(string(R.string.unlock_with_admin_pin))
        waitForText(string(R.string.admin_pin))
        rule.onNodeWithText(string(R.string.admin_pin)).performTextInput("1111")
        tap(string(R.string.unlock))
        scrollTap(string(R.string.manage_staff))
        rule.waitUntil(10_000) { onStaffScreen() }
    }

    @Test fun anUnlockedStaffScreenAndItsDialogCloseWhenLeftAlone() {
        cashierOpensStaffWithTheAdminPin()
        rule.onNodeWithContentDescription(string(R.string.add_staff)).performClick()
        waitForText(string(R.string.new_staff))
        rule.waitUntil(20_000) { count(string(R.string.admin_locked)) > 0 }
        assertTrue("the dialog is still open", count(string(R.string.new_staff)) == 0)
    }

    @Test fun usingTheScreenKeepsItOpen() {
        cashierOpensStaffWithTheAdminPin()
        repeat(8) {
            SystemClock.sleep(1_000)
            rule.onNodeWithText(string(R.string.staff_title)).performClick()
            rule.waitForIdle()
        }
        assertTrue("locked although it was being used", onStaffScreen())
    }

    @Test fun anAdminsSettingsGoToThePinScreenWhenLeftAlone() {
        enterPin("1111")
        tap(string(R.string.nav_settings))
        rule.waitUntil(30_000) { count(string(R.string.forgot_admin_pin)) > 0 }
    }
}
