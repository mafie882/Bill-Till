package com.billtill.app

import androidx.test.platform.app.InstrumentationRegistry
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.Product
import kotlinx.coroutines.runBlocking

/** Shared helpers for the bug-hunt tests. Test data only: never run on the shop's phone. */
object TestShop {
    val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val app get() = context.applicationContext as BillTillApp
    val repository get() = app.repository

    fun wipe() {
        SettingsPrefs.setRequireStaffPin(context, false)
        repository.rawDb().clearAllTables()
    }

    fun product(name: String, price: Double = 100.0, stock: Double = 10.0): Product = runBlocking {
        val id = repository.saveProduct(Product(name = name, sellPrice = price), stock)
        repository.getProduct(id)!!
    }

    fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
