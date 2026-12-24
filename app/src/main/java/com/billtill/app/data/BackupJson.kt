package com.billtill.app.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.data.entity.StaffUser

/**
 * The Gson that writes and reads backup files.
 *
 * Gson builds a Kotlin class that has a required constructor parameter without
 * running the constructor, so every field a file lacks comes out as 0, false
 * or null instead of its Kotlin default. For a column added later as a
 * non-null field with a default, that broke restoring older backups: a sale
 * came back unpaid, and a null unit or permissions made the database refuse
 * the row (and with it the whole restore). These creators hand Gson an
 * instance with the defaults already in place, so a field the file lacks keeps
 * its default and a field it has is overwritten as before.
 *
 * Only the four fields that were added to an existing table with a non-null
 * default need this (Product.unit, SaleItem.unit, Sale.isPaid and
 * StaffUser.permissions). New columns stay nullable instead, see CLAUDE.md.
 * The values below are placeholders for the required parameters: a file
 * always has those.
 */
object BackupJson {
    fun create(): Gson = GsonBuilder()
        .setPrettyPrinting()
        .registerTypeAdapter(Product::class.java, InstanceCreator<Product> {
            Product(name = "", sellPrice = 0.0)
        })
        .registerTypeAdapter(Sale::class.java, InstanceCreator<Sale> {
            Sale(invoiceNo = "", createdAt = 0L, subTotal = 0.0, total = 0.0, amountPaid = 0.0)
        })
        .registerTypeAdapter(SaleItem::class.java, InstanceCreator<SaleItem> {
            SaleItem(saleId = 0L, productId = null, productName = "", quantity = 0.0, unitPrice = 0.0)
        })
        .registerTypeAdapter(StaffUser::class.java, InstanceCreator<StaffUser> {
            StaffUser(name = "", pin = "")
        })
        .create()
}
