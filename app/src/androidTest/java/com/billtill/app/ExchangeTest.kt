package com.billtill.app

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import com.billtill.app.data.AppDatabase
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.ReturnedLine
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.entity.Product
import com.billtill.app.data.outlets.CatalogOptions
import com.billtill.app.data.outlets.CatalogSync
import com.billtill.app.data.outlets.OutletDayBuilder
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.OutletStore
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.ui.outlets.OutletsViewModel
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Main shop and outlet as two databases on one emulator, passing real files:
 * a catalog one way, day files (imported as the Outlets screen does) the other.
 */
class ExchangeTest {
    private val context = TestShop.context
    private lateinit var mainDb: AppDatabase
    private lateinit var outDb: AppDatabase
    private lateinit var main: PosRepository
    private lateinit var out: PosRepository
    private val gson = Gson()
    private val problems = mutableListOf<String>()

    private fun reset() {
        SettingsPrefs.setShop(context, "SINGLE", "", "")
        SettingsPrefs.setStockShareFrom(context, null)
        SettingsPrefs.setCatalogImportedAt(context, 0L)
        OutletStore.root(context).deleteRecursively()
    }

    @Before fun setUp() {
        reset()
        mainDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        outDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        main = PosRepository(mainDb).also { it.invoicePrefix = { ShopIdentity.invoicePrefix(context) } }
        out = PosRepository(outDb).also { it.invoicePrefix = { ShopIdentity.invoicePrefix(context) } }
    }

    @After fun tearDown() {
        reset()
        mainDb.close()
        outDb.close()
    }

    private fun asMain() = ShopIdentity.save(context, ShopMode.MAIN, "MAIN", "Main shop")
    private fun asOutlet() = ShopIdentity.save(context, ShopMode.OUTLET, "OUT1", "Outlet one")

    private fun product(repository: PosRepository, name: String): Product =
        runBlocking { repository.allProducts().single { it.name == name } }

    private fun expect(step: String, repository: PosRepository, name: String, wanted: Double) {
        val got = product(repository, name).stockQty
        Log.i("BILLTEST", "Exchange: $step: $name = $got (expected $wanted)")
        if (got != wanted) problems += "$step: $name is $got, expected $wanted"
    }

    /** Main shop makes a catalog; the outlet reads it from a file and takes it. */
    private fun sendCatalog(label: String) = runBlocking {
        asMain()
        val catalog = CatalogSync.build(context, main, CatalogOptions(true, true, true, false))
        val file = File(context.cacheDir, "$label.json").apply { writeText(gson.toJson(catalog)) }
        SystemClock.sleep(20)
        asOutlet()
        val read = file.inputStream().use { CatalogSync.read(context, label, it) }
        assertTrue("Setup: catalog $label refused: ${read.error}", read.file != null)
        CatalogSync.apply(context, out, read.file!!)
        SystemClock.sleep(20)
    }

    private fun dayFile(label: String): File = runBlocking {
        asOutlet()
        val day = OutletDays.dayString(System.currentTimeMillis())
        val built = OutletDayBuilder.build(context, out, day)
        SystemClock.sleep(20)
        File(context.cacheDir, "$label.json").apply { writeText(gson.toJson(built)) }
    }

    /** Imports through the Outlets screen's own view model. */
    private fun import(file: File): OutletsViewModel {
        asMain()
        var made: OutletsViewModel? = null
        TestShop.onMain { made = OutletsViewModel(main, context) }
        val vm = made!!
        TestShop.onMain { vm.importFiles(listOf(Uri.fromFile(file)), true) }
        SystemClock.sleep(500)
        val end = SystemClock.uptimeMillis() + 30_000
        while ((vm.importing || vm.loading) && SystemClock.uptimeMillis() < end) SystemClock.sleep(100)
        Log.i("BILLTEST", "Exchange: import ${file.name}: ${vm.importLines}")
        return vm
    }

    private fun sell(repository: PosRepository, name: String, quantity: Double): Long = runBlocking {
        val p = repository.allProducts().single { it.name == name }
        repository.completeSale(
            listOf(PosRepository.CartLine(p, name, quantity, p.sellPrice, 0.0, 0.0, 0.0)),
            0.0, quantity * p.sellPrice, "Cash", null, null
        )
    }

    @Test fun stockStaysRightThroughTheWholeExchange() {
        asMain()
        runBlocking {
            main.saveProduct(Product(name = "Pipe", sellPrice = 100.0, barcode = "111"), 100.0)
            main.saveProduct(Product(name = "Tap", sellPrice = 50.0, barcode = "222"), 50.0)
        }
        SystemClock.sleep(20)

        sendCatalog("catalog1")
        expect("first catalog", out, "Pipe", 100.0)
        expect("first catalog", out, "Tap", 50.0)

        asOutlet()
        val first = sell(out, "Pipe", 3.0)
        val day1 = dayFile("day1")
        import(day1)
        expect("outlet sold 3", main, "Pipe", 97.0)
        import(day1)
        expect("same file imported again", main, "Pipe", 97.0)

        asMain()
        sell(main, "Pipe", 10.0)
        asOutlet()
        val second = sell(out, "Pipe", 2.0)
        SystemClock.sleep(20)
        sendCatalog("catalog2")
        expect("catalog while 2 outlet sales are unsent", out, "Pipe", 85.0)

        import(dayFile("day2"))
        expect("those 2 sent", main, "Pipe", 85.0)
        sendCatalog("catalog3")
        expect("catalog after that", out, "Pipe", 85.0)

        asOutlet()
        runBlocking { out.voidSale(first, "test", null) }
        import(dayFile("day3"))
        expect("outlet voided the 3", main, "Pipe", 88.0)

        asOutlet()
        runBlocking {
            out.restock(product(out, "Pipe"), 20.0, null)
            out.adjustStock(product(out, "Tap"), 45.0, "Damaged")
        }
        import(dayFile("day4"))
        expect("outlet restocked 20", main, "Pipe", 108.0)
        expect("outlet counted 45", main, "Tap", 45.0)

        asOutlet()
        runBlocking {
            val line = out.getSaleItems(second).single()
            out.processReturn(ReturnRequest(second, listOf(ReturnedLine(line.id, 1.0))), "Cash", null, null)
        }
        val day5 = dayFile("day5")
        val vm = import(day5)
        expect("outlet took 1 back", main, "Pipe", 109.0)
        val outlet = vm.outlets.single()
        val money = "outlet sales ${outlet.figures.totalSales}, returns ${outlet.figures.returns}, bills ${outlet.figures.saleCount}"
        Log.i("BILLTEST", "Exchange: $money")
        if (outlet.figures.totalSales != 200.0 || outlet.figures.returns != 100.0) problems += "figures: $money"

        import(day1)
        expect("an older copy imported", main, "Pipe", 109.0)

        sendCatalog("catalog4")
        expect("last catalog", out, "Pipe", 109.0)
        expect("last catalog", out, "Tap", 45.0)

        assertTrue(problems.joinToString("; "), problems.isEmpty())
    }

    /** A product made at the outlet, unknown to the main shop, keeps its own count. */
    @Test fun anOutletsOwnProductIsLeftAlone() {
        asMain()
        runBlocking { main.saveProduct(Product(name = "Pipe", sellPrice = 100.0), 10.0) }
        sendCatalog("own1")
        asOutlet()
        runBlocking { out.saveProduct(Product(name = "Local broom", sellPrice = 20.0), 7.0) }
        sell(out, "Local broom", 2.0)
        val vm = import(dayFile("ownday"))
        sendCatalog("own2")
        expect("own product after a catalog", out, "Local broom", 5.0)
        assertTrue(problems.joinToString("; "), problems.isEmpty())
        assertTrue("The import did not mention the line it could not place: ${vm.importLines}", vm.importLines.size >= 2)
    }
}
