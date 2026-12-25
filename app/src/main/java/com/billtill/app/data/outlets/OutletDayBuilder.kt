package com.billtill.app.data.outlets

import com.billtill.app.data.nonTillCredit
import com.billtill.app.util.ShareCache
import android.content.Context
import androidx.room.withTransaction
import com.google.gson.Gson
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.util.Money
import java.io.File

/** Makes the end-of-day file an outlet sends to the main shop. */
object OutletDayBuilder {
    private val gson = Gson()
    private const val OWED_EPSILON = 0.009

    /**
     * Collects everything for [day] (yyyy-MM-dd) from this phone's database.
     * Read in one transaction, so a bill can't be caught without its items.
     */
    suspend fun build(context: Context, repository: PosRepository, day: String): OutletDayFile {
        val from = OutletDays.startOf(day) ?: throw IllegalArgumentException("Not a valid day: $day")
        val to = OutletDays.endOf(day) ?: throw IllegalArgumentException("Not a valid day: $day")
        val db = repository.rawDb()
        // Taken before anything is read: a stock movement made up to this
        // moment is in the file, and the main shop counts exactly those as
        // covered (SharedStock.pendingByProduct).
        val madeAt = System.currentTimeMillis()

        return db.withTransaction {
            val customers = db.customerDao().getAll()
            val customerById = customers.associateBy { it.id }
            val allSales = db.saleDao().getAll()
            val saleById = allSales.associateBy { it.id }
            val allDuePayments = db.duePaymentDao().getCounted()
            val paidLaterBySale = allDuePayments.groupBy { it.saleId }
                .mapValues { (_, list) -> list.sumOf { it.amount } }

            val sales = db.saleDao().getBetween(from, to).map { sale ->
                OutletSale(
                    sale = sale,
                    items = db.saleItemDao().getForSale(sale.id),
                    paidLater = (paidLaterBySale[sale.id] ?: 0.0) + sale.nonTillCredit()
                )
            }
            val refunds = db.refundDao().getAll()
                .filter { it.createdAt in from..to }
                .let { ShopFigures.shopReturns(repository, it) }
                .map {
                    OutletRefund(
                        invoiceNo = saleById[it.refund.saleId]?.invoiceNo,
                        refund = it.refund,
                        items = it.items,
                        vatBack = it.vatBack,
                        chargesBack = it.chargesBack
                    )
                }
            val duePayments = allDuePayments
                .filter { it.createdAt in from..to }
                .map { payment ->
                    val sale = saleById[payment.saleId]
                    OutletDuePayment(
                        invoiceNo = sale?.invoiceNo,
                        customerName = sale?.customerName,
                        payment = payment
                    )
                }
            val owed = allSales
                .filter { !it.isVoided && it.dueAmount > OWED_EPSILON }
                .sortedBy { it.createdAt }
                .map { sale ->
                    OutletDue(
                        invoiceNo = sale.invoiceNo,
                        customerName = sale.customerName ?: sale.customerId?.let { customerById[it]?.name },
                        customerPhone = sale.customerId?.let { customerById[it]?.phone },
                        createdAt = sale.createdAt,
                        total = sale.total,
                        dueAmount = sale.dueAmount
                    )
                }
            val products = db.productDao().getAll()
            val stock = products
                .filter { it.isActive && it.trackStock }
                .map {
                    OutletStockLine(
                        uid = it.uid,
                        name = it.name,
                        sku = it.sku,
                        barcode = it.barcode,
                        qty = it.stockQty,
                        unit = it.unit,
                        lowAt = it.lowStockThreshold
                    )
                }

            val productById = products.associateBy { it.id }
            val dayMoves = db.stockMovementDao().getAll()
                .filter { SharedStock.inDayFile(it.createdAt, it.reason, from, to, madeAt) }
            val movements = SharedStock.netByProduct(
                dayMoves.map { SharedStock.Move(it.productId, it.createdAt, it.changeQty, it.reason) }
            ).map { (productId, net) ->
                val product = productById[productId]
                OutletMovement(
                    uid = product?.uid,
                    name = product?.name ?: dayMoves.firstOrNull { it.productId == productId }?.productName,
                    sku = product?.sku,
                    barcode = product?.barcode,
                    net = net
                )
            }

            OutletDayFile(
                kind = OutletDays.KIND,
                formatVersion = OutletDays.FORMAT_VERSION,
                shopCode = ShopIdentity.code(context),
                shopName = ShopIdentity.displayName(context),
                day = day,
                exportedAt = madeAt,
                currency = Money.symbol,
                sales = sales,
                refunds = refunds,
                duePayments = duePayments,
                expenses = db.expenseDao().getBetween(from, to),
                newCustomers = customers
                    .filter { it.createdAt in from..to }
                    .map { OutletCustomerLine(name = it.name, phone = it.phone) },
                dues = owed,
                stock = stock,
                movements = movements
            )
        }
    }

    /** Writes [file] where the app's file provider can share it, and returns it. */
    fun writeToCache(context: Context, file: OutletDayFile): File {
        val dir = ShareCache.freshDir(context.cacheDir)
        val out = File(dir, "BillTill-${file.shopCode}-${file.day}.json")
        out.writeText(gson.toJson(file), Charsets.UTF_8)
        return out
    }
}
