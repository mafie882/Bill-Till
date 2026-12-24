package com.billtill.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.billtill.app.data.entity.Product
import kotlinx.coroutines.runBlocking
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
        tap("–") // the last item goes, and the discount with it
        back()
        val before = saleCount()
        addToCartAndOpenIt()
        tap(string(R.string.proceed_checkout))
        completeCashSale("100")
        rule.waitUntil(10_000) { saleCount() == before + 1 }
        assertEquals(0.0, lastSale().discountAmount, 0.001)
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
}
