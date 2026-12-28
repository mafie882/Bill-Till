package com.billtill.app

import android.os.SystemClock
import android.util.Log
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.outlets.OutletDayBuilder
import com.billtill.app.data.outlets.OutletDays
import com.billtill.app.data.outlets.OutletStore
import com.billtill.app.data.outlets.StockSync
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.ui.outlets.OutletPeriod
import com.billtill.app.ui.outlets.OutletsViewModel
import com.billtill.app.util.DateFmt
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Big outlet day files on the main shop. A crash here ends the whole test run,
 * so each method is started on its own (see emulator.yml).
 */
class BigDayFileTest {
    private val context = TestShop.context
    private val repository get() = TestShop.repository

    @Before fun setUp() {
        TestShop.wipe()
        OutletStore.root(context).deleteRecursively()
    }

    @After fun tearDown() {
        OutletStore.root(context).deleteRecursively()
        TestShop.wipe()
    }

    /** Writes [days] files for shop BIG1, newest today, built from a real one. Returns one file's size. */
    private fun write(days: Int, bills: Int, stockLines: Int): Long = runBlocking {
        val product = TestShop.product("Ordinary pipe fitting one inch", stock = 100000.0)
        repeat(1) {
            repository.completeSale(
                List(3) { PosRepository.CartLine(product, product.name, 1.0, 100.0, 0.0, 0.0, 0.0) },
                0.0, 100.0, "Cash", "A regular customer", null
            )
        }
        val gson = Gson()
        val real = OutletDayBuilder.build(context, repository, OutletDays.dayString(System.currentTimeMillis()))
        val sale = gson.toJson(real.sales.orEmpty().first())
        val stock = gson.toJson(real.stock.orEmpty().first())
        val folder = File(OutletStore.root(context), "BIG1").apply { mkdirs() }
        var size = 0L
        for (i in 0 until days) {
            val day = OutletDays.dayString(DateFmt.daysAgo(i) + 12L * 60 * 60 * 1000)
            val head = gson.toJsonTree(real).asJsonObject
            head.remove("sales")
            head.remove("stock")
            head.remove("dues")
            head.addProperty("shopCode", "BIG1")
            head.addProperty("day", day)
            val file = File(folder, "$day.json")
            file.bufferedWriter().use { w ->
                w.write(head.toString().dropLast(1))
                w.write(",\"sales\":[")
                for (n in 0 until bills) {
                    if (n > 0) w.write(",")
                    w.write(sale)
                }
                w.write("],\"stock\":[")
                for (n in 0 until stockLines) {
                    if (n > 0) w.write(",")
                    w.write(stock)
                }
                w.write("]}")
            }
            size = file.length()
        }
        size
    }

    private fun open(period: OutletPeriod, what: String) {
        val heap = Runtime.getRuntime().maxMemory() / 1024 / 1024
        Log.i("BILLTEST", "Big files: $what; app heap limit ${heap}MB; opening Outlets for $period")
        var made: OutletsViewModel? = null
        TestShop.onMain { made = OutletsViewModel(repository, context) }
        val vm = made!!
        fun settle() {
            SystemClock.sleep(500)
            val end = SystemClock.uptimeMillis() + 600_000
            while (vm.loading && SystemClock.uptimeMillis() < end) SystemClock.sleep(200)
        }
        settle()
        Log.i("BILLTEST", "Big files: Today view loaded, error=${vm.loadError}")
        val started = SystemClock.uptimeMillis()
        TestShop.onMain { vm.selectPeriod(period) }
        settle()
        val line = "Big files: $what: $period loaded in ${SystemClock.uptimeMillis() - started}ms, " +
            "shops ${vm.outlets.size}, error=${vm.loadError}"
        Log.i("BILLTEST", line)
        assertTrue(line, vm.loadError == null && vm.outlets.size == 1)
    }

    @Test fun aBusyMonthOpens() {
        val size = write(days = 30, bills = 300, stockLines = 1500)
        open(OutletPeriod.MONTH, "30 files of ${size / 1024}KB")
    }

    /** A heavy but believable outlet: 1,000 three-line bills a day. */
    @Test fun aVeryBusyMonthOpens() {
        val size = write(days = 30, bills = 1000, stockLines = 1500)
        open(OutletPeriod.MONTH, "30 files of ${size / 1024}KB, 1000 bills each")
    }

    /** How many bills make a day file just under the 25MB import limit. */
    private fun billsNearTheLimit(): Int {
        val trial = write(days = 1, bills = 100, stockLines = 1)
        OutletStore.root(context).deleteRecursively()
        TestShop.wipe()
        return (100L * 23 * 1024 * 1024 / trial).toInt()
    }

    /** Importing with shared stock, and sending a catalog, both go through every stored file. */
    @Test fun veryLargeDayFilesDoNotCrashTheSharedStock() {
        val size = write(days = 7, bills = billsNearTheLimit(), stockLines = 1)
        val from = OutletDays.dayString(DateFmt.daysAgo(30))
        val result = runCatching { runBlocking { StockSync.applyStored(context, repository, from) } }
        val line = "Big files: shared stock over 7 files of ${size / 1024 / 1024}MB: " +
            (result.exceptionOrNull()?.toString() ?: "${result.getOrNull()?.applied?.size} files applied")
        Log.i("BILLTEST", line)
        assertTrue(line, result.getOrNull()?.applied?.size == 7)
    }

    @Test fun veryLargeDayFilesDoNotCrashTheScreen() {
        // Just under the 25MB import limit each.
        val bills = billsNearTheLimit()
        val size = write(days = 7, bills = bills, stockLines = 1)
        val first = File(OutletStore.root(context), "BIG1").listFiles()!!.first()
        val copy = File(context.cacheDir, "big.json")
        first.copyTo(copy, overwrite = true)
        val result = copy.inputStream().use { OutletStore.importFrom(context, "big.json", it, "MAIN") }
        Log.i("BILLTEST", "Big files: importing one of ${size / 1024 / 1024}MB: ${result.ok} ${result.message}")
        copy.delete()
        SettingsPrefs.setShop(context, "SINGLE", "", "")
        open(OutletPeriod.WEEK, "7 files of ${size / 1024 / 1024}MB, $bills bills each")
    }
}
