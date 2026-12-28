package com.billtill.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.MoneyIn
import com.billtill.app.data.entity.StaffUser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test

/** Each test asserts the behaviour a shop would expect, so a failure is a confirmed bug. */
class ScreenBugTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val repository get() = TestShop.repository

    @Before fun clean() = TestShop.wipe()
    @After fun cleanAfter() = TestShop.wipe()

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)
    private fun count(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun waitForText(text: String) = rule.waitUntil(10_000) { count(text) > 0 }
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

    @Test fun aCashierNeverLandsOnTheStaffScreenAfterAnAdminDeletesThemselves() {
        runBlocking {
            repository.saveStaff(StaffUser(name = "Admin A", pin = "1111", role = "ADMIN"))
            repository.saveStaff(StaffUser(name = "Admin B", pin = "2222", role = "ADMIN"))
            repository.saveStaff(StaffUser(name = "Cashier C", pin = "3333"))
        }
        SettingsPrefs.setRequireStaffPin(TestShop.context, true)
        enterPin("1111")
        tap(string(R.string.nav_settings))
        scrollTap(string(R.string.manage_staff))
        waitForText(string(R.string.name_you, "Admin A"))
        // Admin A is first in the list (sorted by name).
        rule.onAllNodesWithContentDescription(string(R.string.delete)).onFirst().performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(string(R.string.delete)).onLast().performClick()
        enterPin("3333")
        rule.waitUntil(10_000) { count(string(R.string.forgot_admin_pin)) == 0 }
        rule.waitForIdle()
        assertTrue(
            "BUG: the cashier is on the Staff screen and can edit accounts",
            rule.onAllNodesWithContentDescription(string(R.string.add_staff)).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test fun aCashierDoesNotGetTheScreenSavedBeforeAndroidClosedTheApp() {
        runBlocking {
            repository.saveStaff(StaffUser(name = "Admin", pin = "1111", role = "ADMIN"))
            repository.saveStaff(StaffUser(name = "Cashier", pin = "3333"))
        }
        SettingsPrefs.setRequireStaffPin(TestShop.context, true)
        enterPin("1111")
        tap(string(R.string.nav_settings))
        scrollTap(string(R.string.manage_staff))
        waitForText(string(R.string.name_you, "Admin"))
        // What Android closing the app in the background leaves behind: the saved
        // screens, but none of the view models (so nobody is logged in).
        rule.activityRule.scenario.onActivity { it.viewModelStore.clear() }
        rule.activityRule.scenario.recreate()
        enterPin("3333")
        rule.waitUntil(10_000) { count(string(R.string.forgot_admin_pin)) == 0 }
        rule.waitForIdle()
        assertTrue(
            "BUG: the cashier is on the Staff screen the admin left open",
            rule.onAllNodesWithContentDescription(string(R.string.add_staff)).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test fun aCashierCannotDeleteAMoneyInRecord() {
        runBlocking {
            repository.saveStaff(StaffUser(name = "Admin", pin = "1111", role = "ADMIN"))
            repository.saveStaff(StaffUser(name = "Cashier", pin = "3333", permissions = com.billtill.app.data.Permission.MANAGE_CREDIT_DUE))
            repository.saveMoneyIn(MoneyIn(amount = 500.0, receivedFrom = "Rahim", createdAt = System.currentTimeMillis()))
        }
        SettingsPrefs.setRequireStaffPin(TestShop.context, true)
        enterPin("3333")
        tap(string(R.string.money))
        tap(string(R.string.tab_money_in))
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Rahim", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Rahim", substring = true).onFirst().performClick()
        rule.waitForIdle()
        assertTrue("BUG: a cashier is offered Delete record", count(string(R.string.delete_record)) == 0)
    }

    @Test fun aCashierCannotEditACustomer() {
        runBlocking {
            repository.saveStaff(StaffUser(name = "Admin", pin = "1111", role = "ADMIN"))
            repository.saveStaff(StaffUser(name = "Cashier", pin = "3333"))
            repository.saveCustomer(com.billtill.app.data.entity.Customer(name = "Karim"))
        }
        SettingsPrefs.setRequireStaffPin(TestShop.context, true)
        enterPin("3333")
        tap(string(R.string.nav_settings))
        scrollTap(string(R.string.manage_customers))
        rule.waitUntil(10_000) { count("Karim") > 0 }
        tap("Karim")
        rule.waitUntil(10_000) { count(string(R.string.no_sales_for_customer)) > 0 }
        assertTrue(
            "a cashier is offered Edit on a customer",
            rule.onAllNodesWithContentDescription(string(R.string.edit)).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test fun aHalfTypedCustomerSurvivesARotation() {
        tap(string(R.string.nav_settings))
        scrollTap(string(R.string.manage_customers))
        rule.onNodeWithContentDescription(string(R.string.add_customer)).performClick()
        waitForText(string(R.string.name_required))
        rule.onNodeWithText(string(R.string.name_required)).performTextInput("Karim")
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertTrue("BUG: the new customer dialog and its text are gone", count("Karim") > 0)
    }

    @Test fun aHalfTypedCategorySurvivesARotation() {
        rule.onNodeWithContentDescription(string(R.string.more_options)).performClick()
        tap(string(R.string.categories))
        waitForText(string(R.string.new_category_name))
        rule.onNodeWithText(string(R.string.new_category_name)).performTextInput("Pipes")
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertTrue("BUG: the typed category name is gone", count("Pipes") > 0)
    }

    @Test fun theReceivePaymentDialogSurvivesARotation() {
        val product = TestShop.product("Due item")
        runBlocking {
            repository.completeSale(
                listOf(com.billtill.app.data.repository.PosRepository.CartLine(product, product.name, 1.0, 100.0, 0.0, 0.0, 0.0)),
                0.0, 0.0, "Cash", "Karim", null
            )
        }
        tap(string(R.string.money))
        val receive = string(R.string.receive_payment)
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription(receive).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription(receive).performClick()
        rule.waitForIdle()
        val before = count(string(R.string.cancel))
        assertTrue("Setup: the dialog did not open", before > 0)
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertTrue("BUG: the receive-payment dialog closes when the phone is turned", count(string(R.string.cancel)) > 0)
    }
}
