package com.billtill.app

import android.net.Uri
import androidx.room.testing.MigrationTestHelper
import androidx.room.migration.Migration
import androidx.test.platform.app.InstrumentationRegistry
import com.billtill.app.data.AppDatabase
import com.billtill.app.data.BackupManager
import com.billtill.app.data.LabelCode
import com.billtill.app.data.entity.Customer
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.receipt.BillOutput
import com.billtill.app.receipt.DocData
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.PreviewScenario
import com.billtill.app.receipt.ReceiptPreset
import com.billtill.app.receipt.ReceiptPresets
import com.billtill.app.receipt.ReceiptRenderer
import com.billtill.app.receipt.TemplateStore
import com.billtill.app.util.LabelPrint
import com.billtill.app.util.ProductLabel
import com.billtill.app.util.ReportCell
import com.billtill.app.util.ReportExport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import com.billtill.app.data.entity.Offer
import com.billtill.app.ui.cart.CartViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.io.File
import java.lang.reflect.Modifier

/** Printing, export, backup and database upgrades on a real Android system. */
class DeviceTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val context get() = TestShop.context
    private val repository get() = TestShop.repository

    @Before fun clean() = TestShop.wipe()
    @After fun cleanAfter() = TestShop.wipe()

    @Test fun everyLayoutSampleAndPaperCanBeDrawnForThermalAndPdf() {
        val file = File(context.cacheDir, "t.pdf")
        for (width in listOf(58, 80)) {
            for (scenario in PreviewScenario.entries) {
                val renderer = ReceiptRenderer(ReceiptPresets.previewData(context, scenario, null))
                for (preset in ReceiptPreset.entries) {
                    val template = renderer.normalize(ReceiptPresets.build(context, preset, width))
                    assertTrue(BillOutput.thermalBytes(renderer, template).size > 100)
                    BillOutput.writePdf(renderer, template, file)
                    assertTrue(file.length() > 100)
                    renderer.plainText(template)
                }
            }
            for (kind in DocKind.entries) {
                val renderer = ReceiptRenderer(DocData.sample(context, kind, PreviewScenario.SAMPLE, null))
                val template = TemplateStore.default(context, width, kind)
                assertTrue(BillOutput.thermalBytes(renderer, template).size > 100)
                BillOutput.writePdf(renderer, template, file)
            }
        }
    }

    @Test fun labelsAndReportFilesCanBeBuilt() {
        val labels = listOf(
            ProductLabel("P00000001", "A very long product name ".repeat(5), "৳ 100", 3),
            ProductLabel("বাংলা-কোড", "পণ্য", "৳ 5", 1)
        )
        for (type in LabelCode.entries) for (width in listOf(58, 80)) {
            LabelPrint.thermalBytes(labels, type, width)
        }
        val rows = listOf(listOf(ReportCell("Total <&\"> বাংলা"), ReportCell("1,234.50", 1234.5)))
        assertTrue(ReportExport.buildXlsx("Sales", rows).size > 100)
        assertTrue(ReportExport.buildDocx("Sales", rows).size > 100)
        val zip = File(context.cacheDir, "r.zip")
        ReportExport.writePasswordProtectedZip(zip, "r.xlsx", byteArrayOf(1, 2, 3), "secret1")
        assertTrue(zip.length() > 0)
    }

    private fun roundTrip(password: String?) = runBlocking {
        val product = TestShop.product("Backed up item")
        repository.saveCustomer(Customer(name = "Karim", phone = "01700000000"))
        val saleId = repository.completeSale(
            listOf(PosRepository.CartLine(product, product.name, 2.0, 100.0, 0.0, 0.0, 0.0)),
            0.0, 50.0, "Cash", "Karim", "note"
        )
        repository.receiveDuePayment(saleId, 25.0, "Cash", null, null, null, null)
        repository.saveOffer(Offer(name = "Week", productUid = product.uid, categoryId = null, isPercent = true, value = 10.0, startAt = 0, endAt = 1, isActive = true))
        repository.saveOffer(Offer(name = "Three", productUid = product.uid, categoryId = null, isPercent = false, value = 0.0, startAt = 0, endAt = 1, isActive = true, buyQty = 3.0, bundlePrice = 250.0))
        val offers = repository.observeOffers().first()
        val products = repository.allProducts()
        val sales = repository.allSales()
        val manager: BackupManager = TestShop.app.backupManager
        val file = File(context.cacheDir, "backup-test.zip")
        manager.exportTo(context, Uri.fromFile(file), BackupManager.BackupPart.entries.toSet(), password)
        repository.rawDb().clearAllTables()
        manager.restoreFrom(context, Uri.fromFile(file), password)
        assertEquals(products, repository.allProducts())
        assertEquals(sales, repository.allSales())
        assertEquals(offers, repository.observeOffers().first())
        assertEquals(1, repository.duePaymentsForSale(saleId).size)
        assertEquals(1, repository.getSaleItems(saleId).size)
    }

    @Test fun aPlainBackupRestoresTheSameData() { roundTrip(null) }
    @Test fun aPasswordBackupRestoresTheSameData() { roundTrip("secret123") }

    @Test fun anOfferComesOffTheCartAndTheSavedBill() = runBlocking {
        val product = TestShop.product("Offered item")
        repository.saveOffer(
            Offer(name = "Ten off", productUid = product.uid, categoryId = null, isPercent = true, value = 10.0,
                startAt = 0, endAt = Long.MAX_VALUE, isActive = true)
        )
        val main = InstrumentationRegistry.getInstrumentation()
        lateinit var cart: CartViewModel
        main.runOnMainSync {
            cart = CartViewModel(repository)
            cart.refreshOffers(true)
            cart.addProduct(product, 2.0)
        }
        // The offers arrive from the database a moment later.
        withTimeout(5000) { while (cart.offerTotal == 0.0) delay(50) }
        assertEquals(2.0 * product.sellPrice * 0.9, cart.grandTotal, 0.001)
        main.runOnMainSync { cart.checkout(cart.grandTotal, "Cash") }
        withTimeout(5000) { while (cart.lastCompletedSaleId == null) delay(50) }
        val saleId = cart.lastCompletedSaleId!!
        val sale = repository.allSales().single { it.id == saleId }
        assertEquals(2.0 * product.sellPrice * 0.9, sale.total, 0.001)
        assertEquals(0.0, sale.discountAmount, 0.001)
        assertEquals(2.0 * product.sellPrice * 0.1, repository.getSaleItems(saleId).single().lineDiscount, 0.001)
    }

    @Test fun aBillOfferIsSavedOnceEvenThroughAHeldOrder() = runBlocking {
        val product = TestShop.product("Big basket item")
        repository.saveOffer(
            Offer(name = "Spend 150", productUid = null, categoryId = null, isPercent = false, value = 20.0,
                startAt = 0, endAt = Long.MAX_VALUE, isActive = true, minBill = 150.0)
        )
        val main = InstrumentationRegistry.getInstrumentation()
        lateinit var cart: CartViewModel
        main.runOnMainSync {
            cart = CartViewModel(repository)
            cart.refreshOffers(true)
            cart.addProduct(product, 2.0)
            cart.orderDiscount = 5.0
        }
        withTimeout(5000) { while (cart.billOffer == 0.0) delay(50) }
        assertEquals(175.0, cart.grandTotal, 0.001)
        main.runOnMainSync { cart.holdCurrentOrder("Basket") }
        withTimeout(5000) { while (cart.lines.value.isNotEmpty()) delay(50) }
        val held = repository.observeHeldOrders().first().single()
        assertEquals(5.0, held.orderDiscount, 0.001)
        assertEquals(20.0, held.billOffer!!, 0.001)
        main.runOnMainSync { cart.resumeHeldOrder(held) }
        withTimeout(5000) { while (cart.lines.value.isEmpty()) delay(50) }
        assertEquals(175.0, cart.grandTotal, 0.001)
        main.runOnMainSync { cart.checkout(cart.grandTotal, "Cash") }
        withTimeout(5000) { while (cart.lastCompletedSaleId == null) delay(50) }
        val sale = repository.allSales().single { it.id == cart.lastCompletedSaleId }
        assertEquals(175.0, sale.total, 0.001)
        assertEquals(25.0, sale.discountAmount, 0.001)
    }

    @Test fun everyOlderDatabaseUpgradesToTheNewest() {
        val migrations = AppDatabase::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && Migration::class.java.isAssignableFrom(it.type) }
            .map { it.isAccessible = true; it.get(null) as Migration }
            .toTypedArray()
        assertEquals(18, migrations.size)
        for (from in 14..22) {
            val name = "upgrade-$from.db"
            context.deleteDatabase(name)
            helper.createDatabase(name, from).close()
            helper.runMigrationsAndValidate(name, 23, true, *migrations).close()
        }
    }
}
