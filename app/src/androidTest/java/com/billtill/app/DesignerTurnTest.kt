package com.billtill.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.i18n.str
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Turning the phone in the bill designer keeps the unsaved design and an open question. */
class DesignerTurnTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Before fun clean() {
        TestShop.wipe()
        SettingsPrefs.setReceiptTemplate(TestShop.context, null)
    }

    @After fun cleanAfter() {
        TestShop.wipe()
        SettingsPrefs.setReceiptTemplate(TestShop.context, null)
    }

    private fun waitForText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun turn() {
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
    }

    @Test fun anUnsavedLayoutAndTheResetQuestionSurviveATurn() {
        waitForText(str(R.string.nav_settings))
        rule.onNodeWithText(str(R.string.nav_settings)).performClick()
        waitForText(str(R.string.open_bill_designer))
        rule.onNodeWithText(str(R.string.open_bill_designer)).performScrollTo().performClick()
        waitForText(str(R.string.ready_layouts))
        rule.onNodeWithText(str(R.string.ready_layouts)).performClick()
        waitForText(str(R.string.layout_compact))
        rule.onNodeWithText(str(R.string.layout_compact)).performClick()
        rule.waitForIdle()
        turn()
        rule.onNodeWithText(str(R.string.save)).assertIsEnabled()
        rule.onNodeWithContentDescription(str(R.string.reset_to_default)).performClick()
        turn()
        rule.onNodeWithText(str(R.string.reset_to_default_q)).assertIsDisplayed()
    }
}
