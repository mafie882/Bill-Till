package com.billtill.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.billtill.app.data.ChargeType
import com.billtill.app.data.PaymentCharge
import com.billtill.app.data.paymentParts
import com.billtill.app.data.PaymentRate
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Product
import com.billtill.app.ui.theme.AccentPreset
import com.billtill.app.ui.theme.ThemeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Runs the real app on an emulator (see .github/workflows/emulator.yml).
 * It writes into the app's own database, so never run it on the shop's phone.
 */
class SmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val repository get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as BillTillApp).repository

    // Tests share one database, so each makes its own product.
    private val productName = "Test item ${System.nanoTime()}"
    private var productId = 0L

    @Before fun addProduct() = runBlocking {
        productId = repository.saveProduct(Product(name = productName, sellPrice = 100.0), 10.0)
    }

    // Left behind, products pile up and push a later test's tile off the screen.
    @After fun removeProducts() = runBlocking {
        repository.observeAllProducts().first().forEach { repository.deleteProduct(it) }
    }

    private fun string(@StringRes id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun waitForText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) {
        waitForText(text)
        rule.onNodeWithText(text).performClick()
    }

    private fun back() = rule.onNodeWithContentDescription(string(R.string.back)).performClick()

    private fun addToCartAndOpenIt() {
        tap(productName)
        tap(string(R.string.items_in_cart, "1"))
    }

    private fun removeFromCart() {
        rule.onNodeWithContentDescription(string(R.string.remove)).performClick()
        rule.waitForIdle()
    }

    private fun completeCashSale(amount: String) {
        rule.onNodeWithText(string(R.string.amount_received)).performScrollTo().performTextInput(amount)
        rule.onNodeWithText(string(R.string.complete_sale)).performScrollTo().performClick()
    }

    private fun lastSale() = runBlocking { repository.allSales().maxByOrNull { it.id }!! }

    private fun saleCount() = runBlocking { repository.allSales().size }

    @Test fun blankSkuAndBarcodeAreFilledIn() = runBlocking {
        val saved = repository.getProduct(productId)!!
        assertEquals(10, saved.barcode?.length)
        assertEquals(productId, repository.getProductByBarcode(saved.barcode!!)?.id)
        assertEquals(true, saved.sku?.startsWith("P-"))
    }

    @Test fun cashSaleIsSavedAndTakesStock() {
        val before = saleCount()
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        completeCashSale("100")
        rule.waitUntil(10_000) { saleCount() == before + 1 }
        assertEquals(100.0, lastSale().total, 0.001)
        assertEquals(9.0, runBlocking { repository.getProduct(productId)!!.stockQty }, 0.001)
    }

    @Test fun aBankChargeGoesOnTheBankPartOnly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val rate = PaymentRate("Bank transfer", ChargeType.PERCENT, 2.0)
        SettingsPrefs.setPaymentRates(context, PaymentCharge.encode(listOf(rate)))
        try {
            val before = saleCount()
            addToCartAndOpenIt()
            tap(string(R.string.proceed_checkout))
            rule.onNodeWithTag("split_switch").performScrollTo().performClick()
            rule.onNodeWithText(string(R.string.amount_by, string(R.string.pay_cash))).performScrollTo().performTextInput("40")
            rule.onNodeWithText(string(R.string.complete_sale)).performScrollTo().performClick()
            rule.waitUntil(10_000) { saleCount() == before + 1 }
            val sale = lastSale()
            assertEquals(101.2, sale.total, 0.001)
            assertEquals(101.2, sale.amountPaid, 0.001)
            assertEquals(61.2, sale.splitAmount!!, 0.001)
            assertEquals(0.0, sale.changeDue, 0.001)
        } finally {
            SettingsPrefs.setPaymentRates(context, PaymentCharge.encode(emptyList()))
        }
    }

    @Test fun oneBillCanBePaidThreeWays() {
        val before = saleCount()
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        rule.onNodeWithTag("split_switch").performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.amount_by, string(R.string.pay_cash))).performScrollTo().performTextInput("40")
        rule.onNodeWithText(string(R.string.amount_by, string(R.string.pay_bank))).performScrollTo().performTextInput("35")
        rule.onNodeWithText(string(R.string.add_payment)).performScrollTo().performClick()
        // The third box is left empty, so it takes the rest.
        rule.onNodeWithText(string(R.string.complete_sale)).performScrollTo().performClick()
        rule.waitUntil(10_000) { saleCount() == before + 1 }
        val sale = lastSale()
        assertEquals(listOf(40.0, 35.0, 25.0), sale.paymentParts(sale.amountPaid).map { it.amount })
        assertEquals(listOf("Cash", "Bank transfer", "Card"), sale.paymentParts(sale.amountPaid).map { it.method })
    }

    @Test fun discountBiggerThanTheBillIsRefused() {
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        val before = saleCount()
        rule.onNodeWithText(string(R.string.order_discount)).performTextInput("1000")
        completeCashSale("100")
        rule.waitUntil(10_000) { saleCount() == before + 1 }
        assertEquals(0.0, lastSale().discountAmount, 0.001)
        assertEquals(100.0, lastSale().total, 0.001)
    }

    @Test fun discountDoesNotStayForTheNextCustomer() {
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        rule.onNodeWithText(string(R.string.order_discount)).performTextInput("50")
        rule.waitForIdle()
        back()
        removeFromCart() // the last item goes, and the discount with it
        back()
        val before = saleCount()
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        completeCashSale("100")
        rule.waitUntil(10_000) { saleCount() == before + 1 }
        assertEquals(0.0, lastSale().discountAmount, 0.001)
    }

    @Test fun aQuantityCanBeTypedAndTypedAgain() {
        val weighed = "Weighed ${System.nanoTime()}"
        runBlocking { repository.saveProduct(Product(name = weighed, sellPrice = 100.0, unit = "kg"), 50.0) }
        fun box() = rule.onNodeWithTag("cart_quantity")
        fun type(quantity: String) {
            box().performClick() // empties the box
            rule.waitForIdle()
            box().performTextInput(quantity)
            rule.waitForIdle()
        }
        fun done() {
            box().performImeAction()
            rule.waitForIdle()
        }
        fun shows(quantity: String) = box().assertTextContains(quantity)
        // Sold by weight: the Sell screen asks how much.
        fun buy(quantity: String) {
            tap(weighed)
            waitForText(string(R.string.add))
            rule.onNodeWithText(string(R.string.quantity_unit, "kg")).performTextInput(quantity)
            tap(string(R.string.add))
            rule.waitForIdle()
        }
        buy("1")
        tap(string(R.string.items_in_cart, "1"))
        type("2.5")
        done()
        shows("2.5")
        type("40")
        done()
        shows("40")
        // Leaving the box empty keeps the quantity.
        box().performClick()
        done()
        shows("40")
        type("7")
        done()
        back()
        buy("1") // adds to what is in the cart
        tap(string(R.string.items_in_cart, "8"))
        shows("8")
        // A comma as the decimal point is refused out loud, and holds up the sale.
        type("2,5")
        waitForText(string(R.string.field_needs_number, string(R.string.quantity)))
        rule.onNodeWithText(string(R.string.proceed_checkout)).assertIsNotEnabled()
        box().performTextClearance()
        box().performTextInput("2.5")
        done()
        shows("2.5")
        rule.onNodeWithText(string(R.string.proceed_checkout)).assertIsEnabled()
        removeFromCart() // empties the cart for the other tests
    }

    @Test fun askingTheQuantityCanBeSwitchedOff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val weighed = "Loose ${System.nanoTime()}"
        runBlocking { repository.saveProduct(Product(name = weighed, sellPrice = 100.0, unit = "kg"), 50.0) }
        SettingsPrefs.setAskQuantity(context, false)
        try {
            tap(weighed)
            tap(string(R.string.items_in_cart, "1")) // added at once, no box
            removeFromCart() // empties the cart for the other tests
        } finally {
            SettingsPrefs.setAskQuantity(context, true)
        }
    }

    @Test fun typedExpenseSurvivesARestartedScreen() {
        tap(string(R.string.money))
        tap(string(R.string.tab_expenses))
        rule.onNodeWithContentDescription(string(R.string.add_expense)).performClick()
        waitForText(string(R.string.amount_required))
        rule.onNodeWithText(string(R.string.amount_required)).performTextInput("250")
        rule.onNodeWithText(string(R.string.note)).performTextInput("Electricity")
        rule.activityRule.scenario.recreate() // what turning the phone does
        waitForText(string(R.string.new_expense))
        rule.onNodeWithText(string(R.string.amount_required)).assertTextContains("250")
        rule.onNodeWithText(string(R.string.note)).assertTextContains("Electricity")
    }

    @Test fun everyLookOptionCanBeUsed() {
        fun pick(text: String) {
            waitForText(text)
            rule.onNodeWithText(text).performScrollTo().performClick()
            rule.waitForIdle()
        }
        tap(string(R.string.nav_settings))
        pick(string(R.string.theme_dark))
        pick(string(R.string.pure_black))
        pick(string(R.string.high_contrast))
        AccentPreset.entries.forEach { preset ->
            pick(preset.label.substringBefore(" ("))
            assertEquals(preset, ThemeState.preset)
        }
        pick(string(R.string.corners_square))
        pick(string(R.string.text_size_larger)) // restarts the screen
        val phone = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.fontScale
        rule.waitUntil(10_000) { rule.activity.resources.configuration.fontScale > phone * 1.2f }

        // Put everything back: the other tests share these settings.
        pick(string(R.string.text_size_normal))
        rule.waitUntil(10_000) { rule.activity.resources.configuration.fontScale < phone * 1.1f }
        pick(string(R.string.corners_rounded))
        pick(AccentPreset.BLUE.label)
        pick(string(R.string.high_contrast))
        pick(string(R.string.pure_black))
        pick(string(R.string.theme_system))
    }
}
