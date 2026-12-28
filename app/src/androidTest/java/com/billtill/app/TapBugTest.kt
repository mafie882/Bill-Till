package com.billtill.app

import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.ui.cart.CartViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fast double tap on a save button must save once. Each test tries three gaps. */
class TapBugTest {
    private val repository get() = TestShop.repository
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun string(@StringRes id: Int, vararg args: Any) = TestShop.context.getString(id, *args)

    @After fun close() {
        scenario?.close()
        TestShop.wipe()
    }

    private fun start() {
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        SystemClock.sleep(1_500)
    }

    private fun cart(): CartViewModel {
        var found: CartViewModel? = null
        scenario!!.onActivity { found = ViewModelProvider(it)[CartViewModel::class.java] }
        return found!!
    }

    private fun eachGap(name: String, expected: Int, run: (Long) -> Pair<Int, String>) {
        val results = listOf(0L, 60L, 150L).map { gap ->
            TestShop.wipe()
            val (saved, extra) = run(gap)
            "gap ${gap}ms saved $saved$extra" to saved
        }
        val line = "$name: ${results.joinToString { it.first }}"
        Log.i("BILLTEST", line)
        assertTrue("BUG? $line", results.all { it.second == expected })
    }

    private fun openCart(quotation: Boolean) {
        val product = TestShop.product("Tap item")
        start()
        val vm = cart()
        TestShop.onMain {
            vm.isQuotationMode = quotation
            vm.addProduct(product, 1.0)
        }
        Finger.tap(string(if (quotation) R.string.items_in_quotation else R.string.items_in_cart, "1"))
    }

    private fun sellScreenLeft(gap: Long): String {
        Finger.shot("after_quote_$gap")
        return if (Finger.has("Bill Till")) "" else " (then no Sell title; on screen: ${Finger.seen()})"
    }

    @Test fun saveQuotation() = eachGap("Save quotation", 1) { gap ->
        openCart(quotation = true)
        Finger.doubleTap(string(R.string.save_quotation), gap)
        val count = runBlocking { repository.observeQuotations().first().size }
        count to sellScreenLeft(gap)
    }

    @Test fun hold() = eachGap("Hold", 1) { gap ->
        openCart(quotation = false)
        Finger.tap(string(R.string.hold))
        Finger.doubleTap(string(R.string.hold), gap)
        val count = runBlocking { repository.observeHeldOrders().first().size }
        count to ""
    }

    @Test fun finishReturn() = eachGap("Finish return (1 of 4)", 1) { gap ->
        val product = TestShop.product("Return item")
        val invoice = runBlocking {
            val id = repository.completeSale(
                listOf(PosRepository.CartLine(product, product.name, 4.0, 100.0, 0.0, 0.0, 0.0)),
                0.0, 400.0, "Cash", null, null
            )
            repository.rawDb().saleDao().getById(id)!!.invoiceNo
        }
        start()
        Finger.tap(string(R.string.more_options))
        Finger.tap(string(R.string.sales_history))
        Finger.tap(invoice, contains = true)
        Finger.scrollTo(string(R.string.return_refund_exchange))
        Finger.tap(string(R.string.return_refund_exchange))
        Finger.tap("+")
        Finger.scrollTo(string(R.string.finish_return))
        Finger.tap(string(R.string.finish_return))
        Finger.waitFor(string(R.string.finish_return_q))
        Finger.doubleTap(string(R.string.finish_return), gap)
        runBlocking { repository.rawDb().refundDao().getAll().size } to ""
    }

    @Test fun addOutsideItem() = eachGap("Add outside item", 1) { gap ->
        start()
        Finger.tap(string(R.string.money))
        Finger.tap(string(R.string.tab_borrow))
        Finger.tap(string(R.string.items_from_outside))
        Finger.tap(string(R.string.add_outside_item))
        Finger.type(0, "Rahim Store")
        Finger.type(1, "Elbow")
        Finger.doubleTap(string(R.string.save), gap)
        runBlocking { repository.rawDb().borrowedItemDao().getAll().size } to ""
    }

    @Test fun restock() = eachGap("Restock +5 on stock 10", 15) { gap ->
        val product = TestShop.product("Restock item")
        start()
        Finger.tap(string(R.string.nav_inventory))
        Finger.tap(string(R.string.restock))
        Finger.type(0, "5")
        Finger.doubleTap(string(R.string.add_stock), gap)
        runBlocking { repository.getProduct(product.id)!!.stockQty.toInt() } to ""
    }
}
