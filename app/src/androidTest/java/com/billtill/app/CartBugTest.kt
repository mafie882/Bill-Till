package com.billtill.app

import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeType
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.ReturnedLine
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.ui.cart.CartViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Each test asserts the behaviour a shop would expect, so a failure is a confirmed bug. */
class CartBugTest {
    private val repository get() = TestShop.repository

    @Before fun clean() = TestShop.wipe()
    @After fun cleanAfter() = TestShop.wipe()

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "Timed out waiting for $what" }
            Thread.sleep(50)
        }
    }

    @Test fun resumingAHeldOrderDoesNotTakeTheExchangeCredit() {
        val product = TestShop.product("Returned item")
        val saleId = runBlocking {
            repository.completeSale(
                listOf(PosRepository.CartLine(product, product.name, 1.0, 100.0, 0.0, 0.0, 0.0)),
                0.0, 100.0, "Cash", "Customer A", null
            )
        }
        val sale = runBlocking { repository.getSale(saleId)!! }
        val item = runBlocking { repository.getSaleItems(saleId).single() }
        val vm = CartViewModel(repository)
        TestShop.onMain {
            vm.addProduct(product)
            vm.customerName = "Customer B"
            vm.holdCurrentOrder("B's order")
        }
        waitFor("the held order") { runBlocking { repository.observeHeldOrders().first().size == 1 } }
        val order = runBlocking { repository.observeHeldOrders().first().single() }
        val loaded = CountDownLatch(1)
        TestShop.onMain {
            vm.startExchange(ReturnRequest(saleId, listOf(ReturnedLine(item.id, 1.0))), sale, 100.0, 0.0)
            vm.resumeHeldOrder(order) { loaded.countDown() }
        }
        loaded.await(5, TimeUnit.SECONDS)
        assertTrue(
            "BUG: Customer B's held order is loaded while A's return credit is still attached",
            vm.exchange == null || vm.lines.value.isEmpty()
        )
    }

    @Test fun scanningAgainDoesNotAddToALineBorrowedFromAnotherShop() {
        val product = TestShop.product("Borrowed item")
        val vm = CartViewModel(repository)
        TestShop.onMain {
            vm.addProduct(product, 2.0)
            vm.setLineSourcedFrom(0, "Shop Y", 200.0)
            vm.addProduct(product)
        }
        assertEquals("BUG: our own item merged into the borrowed line", 2, vm.lines.value.size)
    }

    @Test fun extraChargesDoNotStayAfterTheLastLineIsRemoved() {
        val product = TestShop.product("Charged item")
        val vm = CartViewModel(repository)
        TestShop.onMain {
            vm.addProduct(product)
            vm.addExtraCharge(ChargeLine("Delivery", ChargeType.FIXED, 60.0))
            vm.removeLine(0)
            vm.addProduct(product)
        }
        assertEquals("BUG: the last customer's delivery charge is still on the cart", 100.0, vm.grandTotal, 0.001)
    }

    @Test fun dueSaleThenPaymentThenVoidKeepsStockAndMoneyStraight() = runBlocking {
        val product = TestShop.product("Due item")
        val saleId = repository.completeSale(
            listOf(PosRepository.CartLine(product, product.name, 3.0, 100.0, 0.0, 0.0, 0.0)),
            0.0, 100.0, "Cash", "Customer", null,
        )
        val sale = repository.getSale(saleId)!!
        assertEquals(200.0, sale.dueAmount, 0.001)
        repository.receiveDuePayment(saleId, 500.0, "Cash", null, null, null, null)
        assertEquals(0.0, repository.getSale(saleId)!!.dueAmount, 0.001)
        assertEquals(300.0, repository.getSale(saleId)!!.amountPaid, 0.001)
        repository.voidSale(saleId, "test", null)
        assertEquals(10.0, repository.getProduct(product.id)!!.stockQty, 0.001)
        assertTrue(repository.observeDuePayments().first().isEmpty())
    }

    @Test fun twoReturnsCannotGiveBackMoreThanWasSold() = runBlocking {
        val product = TestShop.product("Return item")
        val saleId = repository.completeSale(
            listOf(PosRepository.CartLine(product, product.name, 1.0, 100.0, 0.0, 0.0, 0.0)),
            0.0, 100.0, "Cash", null, null
        )
        val item = repository.getSaleItems(saleId).single()
        val request = ReturnRequest(saleId, listOf(ReturnedLine(item.id, 1.0)))
        assertTrue(repository.processReturn(request, "Cash", null, null))
        assertEquals(false, repository.processReturn(request, "Cash", null, null))
        assertEquals(10.0, repository.getProduct(product.id)!!.stockQty, 0.001)

    }
}
