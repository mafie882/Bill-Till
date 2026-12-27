package com.billtill.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.AppLanguage
import com.billtill.app.i18n.Lang
import com.billtill.app.i18n.str
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Opens every screen, turning the phone on each, in both languages: nothing may crash. */
class TourTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun clean() {
        TestShop.wipe()
        TestShop.product("Tour item")
    }

    @After fun cleanAfter() {
        SettingsPrefs.setAppLanguage(TestShop.context, AppLanguage.PHONE)
        Lang.refresh()
        TestShop.wipe()
    }

    private fun waitForText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(@StringRes id: Int) {
        waitForText(str(id))
        rule.onNodeWithText(str(id)).performClick()
        rule.waitForIdle()
    }

    private fun scrollTap(@StringRes id: Int) {
        waitForText(str(id))
        rule.onNodeWithText(str(id)).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun turn() {
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
    }

    private fun back() {
        rule.onNodeWithContentDescription(str(R.string.back)).performClick()
        rule.waitForIdle()
    }

    private fun tour() {
        for (entry in listOf(
            R.string.sales_history, R.string.saved_quotations, R.string.add_product,
            R.string.categories, R.string.print_labels, R.string.new_quotation
        )) {
            rule.onNodeWithContentDescription(str(R.string.more_options)).performClick()
            tap(entry)
            turn()
            // Every screen opened from the menu goes back with the system button.
            rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }
        for (tab in listOf(R.string.nav_inventory, R.string.money, R.string.nav_reports, R.string.nav_settings)) {
            tap(tab)
            turn()
        }
        scrollTap(R.string.manage_customers); turn(); back()
        scrollTap(R.string.manage_staff); turn(); back()
        scrollTap(R.string.open_bill_designer); turn()
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        // The bottom bar is last on screen: Settings has a heading with the same word in Bangla.
        rule.onAllNodesWithText(str(R.string.nav_sell)).onLast().performClick()
        rule.waitForIdle()
    }

    @Test fun everyScreenOpensInEnglish() = tour()

    @Test fun everyScreenOpensInBangla() {
        SettingsPrefs.setAppLanguage(TestShop.context, AppLanguage.BANGLA)
        Lang.refresh()
        turn()
        tour()
    }
}
