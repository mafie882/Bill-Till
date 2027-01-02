package com.billtill.app.data.repository

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.util.qtyText
import com.billtill.app.data.PayPart
import com.billtill.app.data.SplitPayment
import com.billtill.app.data.AdvanceMath
import androidx.room.withTransaction
import com.billtill.app.data.AppDatabase
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.CheckoutCustomer
import com.billtill.app.data.CreditSplit
import com.billtill.app.data.DocumentNumbers
import com.billtill.app.data.LabelRules
import com.billtill.app.data.ProductCodes
import com.billtill.app.data.ResolvedCharge
import com.billtill.app.data.ReturnMath
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.ReturnedLine
import com.billtill.app.data.SaleTotal
import com.billtill.app.data.chargesBackToDateOf
import com.billtill.app.data.money
import com.billtill.app.data.soldUnitCost
import com.billtill.app.data.returnValueOf
import com.billtill.app.data.entity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import com.billtill.app.data.outlets.SharedStock
import com.billtill.app.data.outlets.CustomerMerge
import kotlin.math.abs
import kotlin.random.Random

/** Most copies one "Duplicate product" action may create. */
const val MAX_PRODUCT_COPIES = 50

/** [StockMovement.reason] for a stock-count correction (see PosRepository.adjustStock). */
const val STOCK_REASON_ADJUSTMENT = "Adjustment"

/** [StockMovement.note] for a count changed on the product's edit screen. */
const val STOCK_NOTE_PRODUCT_EDIT = "Product edit"

/** A new permanent product id (see Product.uid): 32 hex characters, same shape as the migration's. */
fun newProductUid(): String = java.util.UUID.randomUUID().toString().replace("-", "")

/** A trailing "(copy)" / "(copy 3)" on a name, stripped so copying a copy doesn't pile up suffixes. */
private val COPY_SUFFIX = Regex("""\s*\(copy(?: \d+)?\)\s*$""", RegexOption.IGNORE_CASE)

/**
 * Single access point for all local data. No network calls anywhere
 * in this class on purpose — everything reads/writes the local Room DB.
 */
class PosRepository(private val db: AppDatabase) {

    /**
     * What new invoice numbers start with: "INV" for a single shop, or this
     * shop's code (see ShopIdentity). A function, so a change in Settings
     * applies to the very next sale.
     */
    var invoicePrefix: () -> String = { "INV" }

    // ---- Categories ----
    fun observeCategories(): Flow<List<Category>> = db.categoryDao().observeAll()
    suspend fun saveCategory(category: Category) =
        if (category.id == 0L) db.categoryDao().insert(category) else {
            db.categoryDao().update(category); category.id
        }
    suspend fun deleteCategory(category: Category) = db.categoryDao().delete(category)

    // ---- Offers ----
    fun observeOffers(): Flow<List<Offer>> = db.offerDao().observeAll()
    suspend fun saveOffer(offer: Offer) { db.offerDao().insert(offer) }
    suspend fun deleteOffer(offer: Offer) = db.offerDao().delete(offer)

    // ---- Products ----
    fun observeAllProducts(): Flow<List<Product>> = db.productDao().observeAll()
    fun observeLowStock(): Flow<List<Product>> = db.productDao().observeLowStock()
    suspend fun allProducts() = db.productDao().getAll()
    suspend fun getProduct(id: Long) = db.productDao().getById(id)
    suspend fun getProductByBarcode(barcode: String) = db.productDao().getByBarcode(barcode)
    /** A product other than [exceptId] that already has [barcode], or null if it's free. */
    suspend fun otherProductWithBarcode(barcode: String, exceptId: Long) =
        db.productDao().getOtherByBarcode(barcode, exceptId)

    /**
     * Saves a product from the edit screen. A saved product's stock count only
     * changes through [newStock] (null leaves it as it is now, so a sale made
     * while the screen was open stands), and the change goes into the stock
     * history like any other correction. A blank SKU or barcode is filled in.
     */
    suspend fun saveProduct(product: Product, newStock: Double?): Long = db.withTransaction {
        if (product.id == 0L) {
            val added = fillCodes(product.copy(stockQty = newStock ?: 0.0, uid = product.uid ?: newProductUid()))
            val id = db.productDao().insert(added)
            logOpeningStock(added.copy(id = id))
            id
        } else {
            val current = db.productDao().getById(product.id) ?: return@withTransaction product.id
            // The edit screen doesn't know the permanent id or the star: keep the saved ones.
            db.productDao().update(
                fillCodes(
                    product.copy(
                        stockQty = current.stockQty,
                        uid = current.uid ?: newProductUid(),
                        isFavorite = current.isFavorite
                    )
                )
            )
            if (newStock != null) adjustStock(product, newStock, STOCK_NOTE_PRODUCT_EDIT)
            product.id
        }
    }

    /**
     * Stars or un-stars a product for the Sell screen. A targeted UPDATE of
     * this one column, so it can't undo a price, stock or photo change made
     * at the same moment (and saving the edit screen keeps the star, see
     * [saveProduct]).
     */
    suspend fun setFavorite(productId: Long, favorite: Boolean) =
        db.productDao().setFavorite(productId, favorite)

    /** Gives each of [productIds] that has no barcode a new one of its own, for printing labels. */
    suspend fun assignBarcodes(productIds: List<Long>) = db.withTransaction {
        val dao = db.productDao()
        for (id in productIds) {
            val product = dao.getById(id) ?: continue
            if (!product.barcode.isNullOrBlank()) continue
            dao.setBarcodeIfBlank(id, unusedBarcode())
        }
    }

    /** [product] with a new SKU and barcode wherever it has none. Call inside a transaction. */
    private suspend fun fillCodes(product: Product): Product = product.copy(
        sku = product.sku?.takeIf { it.isNotBlank() } ?: suggestedSku(),
        barcode = product.barcode?.takeIf { it.isNotBlank() } ?: unusedBarcode()
    )

    /** The SKU a product saved now with a blank one would get. */
    suspend fun suggestedSku(): String =
        ProductCodes.nextSku(db.productDao().allSkus(), ProductCodes.skuPrefix(invoicePrefix()))

    /** Gives every saved product that lacks a SKU or barcode one. What is there stays. */
    suspend fun fillMissingCodes() = db.withTransaction {
        db.productDao().getAll()
            .filter { it.sku.isNullOrBlank() || it.barcode.isNullOrBlank() }
            .sortedBy { it.id }
            .forEach { db.productDao().update(fillCodes(it)) }
    }

    suspend fun unusedBarcode(): String {
        var code = LabelRules.newCode()
        while (db.productDao().countWithBarcode(code) > 0) code = LabelRules.newCode()
        return code
    }

    suspend fun deleteProduct(product: Product) = db.productDao().delete(product)

    /**
     * Makes [copies] new products from [source] — same price, cost, tax,
     * unit, category and so on — so the same details don't have to be typed
     * again. Returns the new ids in order.
     *
     * - Names are "<name> (copy)", "<name> (copy 2)", … skipping any already
     *   in use, so copies are easy to tell apart and to search for.
     * - Each copy gets its own new SKU and barcode: they identify ONE product,
     *   and two products with the same barcode would make scanning ambiguous.
     * - Stock starts at 0 unless [copyStock], so copying never silently
     *   inflates what the shop thinks it has.
     * - [copyImage] gives each copy its own photo file (see ImageStore.duplicate),
     *   so changing or removing one photo can't blank another product's.
     */
    suspend fun duplicateProduct(
        source: Product,
        copies: Int,
        copyStock: Boolean,
        copyImage: (String?) -> String?
    ): List<Long> = withContext(Dispatchers.IO) {
        val takenNames = db.productDao().getAll().map { it.name.trim().lowercase() }.toMutableSet()
        val baseName = source.name.replace(COPY_SUFFIX, "").trim().ifBlank { source.name }
        val ids = mutableListOf<Long>()
        db.withTransaction {
            repeat(copies.coerceIn(1, MAX_PRODUCT_COPIES)) {
                val name = nextCopyName(baseName, takenNames)
                takenNames.add(name.lowercase())
                val copy = fillCodes(source.copy(
                    id = 0,
                    name = name,
                    sku = null,
                    // A copy is usually another size, which is called something else.
                    nickname = null,
                    barcode = null,
                    stockQty = if (copyStock) source.stockQty else 0.0,
                    imageUri = copyImage(source.imageUri),
                    // A copy is a different product: it must not share the id,
                    // and it starts un-starred.
                    uid = newProductUid(),
                    isFavorite = null
                ))
                val id = db.productDao().insert(copy)
                logOpeningStock(copy.copy(id = id))
                ids += id
            }
        }
        ids
    }

    /** Records a new product's starting count in the stock history. Call inside its transaction. */
    private suspend fun logOpeningStock(product: Product) {
        if (!product.trackStock || product.stockQty == 0.0) return
        db.stockMovementDao().insert(
            StockMovement(
                productId = product.id,
                productName = product.name,
                changeQty = product.stockQty,
                reason = SharedStock.REASON_OPENING,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private fun nextCopyName(baseName: String, takenLowercase: Set<String>): String {
        var n = 1
        var candidate = "$baseName (copy)"
        while (candidate.lowercase() in takenLowercase) {
            n++
            candidate = "$baseName (copy $n)"
        }
        return candidate
    }

    /**
     * Adds [addQty] to [product]'s stock and logs a "Restock" movement. The new
     * count and the history row are written in one transaction, so one can't
     * be saved without the other.
     */
    suspend fun restock(product: Product, addQty: Double, note: String?) {
        db.withTransaction {
            db.productDao().adjustStock(product.id, addQty)
            db.stockMovementDao().insert(
                StockMovement(
                    productId = product.id,
                    productName = product.name,
                    changeQty = addQty,
                    reason = "Restock",
                    note = note,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Sets [product]'s stock to [newQty] — after a physical count, or for
     * damaged, lost or expired stock — and logs the difference as an
     * "Adjustment" stock movement. The current stock is read fresh inside the
     * transaction, so a sale made while the count dialog was open can't make
     * the logged difference wrong. Returns the change applied (0.0 = the count
     * already matched, so nothing was written).
     */
    suspend fun adjustStock(product: Product, newQty: Double, note: String?): Double = db.withTransaction {
        val current = db.productDao().getById(product.id) ?: return@withTransaction 0.0
        val delta = newQty - current.stockQty
        if (abs(delta) < 0.0005) return@withTransaction 0.0
        db.productDao().adjustStock(current.id, delta)
        db.stockMovementDao().insert(
            StockMovement(
                productId = current.id,
                productName = current.name,
                changeQty = delta,
                reason = STOCK_REASON_ADJUSTMENT,
                note = note,
                createdAt = System.currentTimeMillis()
            )
        )
        delta
    }

    fun observeRecentStockMovements(): Flow<List<StockMovement>> = db.stockMovementDao().observeRecent()

    // ---- Sales (checkout) ----
    data class CartLine(
        val product: Product?,
        val name: String,
        val quantity: Double,
        val unitPrice: Double,
        val unitCost: Double,
        val taxPercent: Double,
        val lineDiscount: Double,
        val unit: String = "pcs",
        val note: String? = null,
        val sourcedFromShop: String? = null,
        /** What we owe that shop for it; only used with [sourcedFromShop]. */
        val sourcedCost: Double? = null,
        /** The product's price, when the rate was changed in the cart. */
        val listPrice: Double? = null
    ) {
        val lineSubtotal get() = money(quantity * unitPrice)
        val lineTax get() = money((lineSubtotal - lineDiscount) * (taxPercent / 100.0))
        val lineTotal get() = lineSubtotal - lineDiscount + lineTax
    }

    /** What a new bill for [lines] comes to. */
    fun saleTotal(
        lines: List<CartLine>,
        discountAmount: Double,
        extraCharges: List<ResolvedCharge>,
        roundOffAdjustment: Double
    ): Double = SaleTotal.of(lines, discountAmount, extraCharges, roundOffAdjustment)

    suspend fun completeSale(
        lines: List<CartLine>,
        discountAmount: Double,
        amountPaid: Double,
        paymentMethod: String,
        customerName: String?,
        note: String?,
        customerId: Long? = null,
        staffId: Long? = null,
        staffName: String? = null,
        extraCharges: List<ResolvedCharge> = emptyList(),
        roundOffAdjustment: Double = 0.0,
        bankName: String? = null,
        /** The part of [amountPaid] that is returned goods (an exchange). */
        exchangeCredit: Double? = null,
        exchangeForInvoice: String? = null,
        /** The part of [amountPaid] that is an advance already held; see [completeAdvanceSale]. */
        advanceCredit: Double? = null,
        advanceOrderNo: String? = null,
        /** The customer is leaving the goods to collect later. */
        pickupLater: Boolean = false,
        /** The other payments of a split bill, already counted in [amountPaid]. */
        split: List<PayPart> = emptyList(),
        /** Typed at checkout for a customer who wasn't picked from the saved list. */
        customerPhone: String? = null
    ): Long = db.withTransaction {
        // A typed customer is saved with the bill, so a sale that fails saves nobody.
        val linkedCustomerId = customerId ?: rememberCustomer(customerName, customerPhone)
        val subTotal = money(lines.sumOf { it.lineSubtotal })
        val taxAmount = money(lines.sumOf { it.lineTax })
        val total = saleTotal(lines, discountAmount, extraCharges, roundOffAdjustment)
        val invoiceNo = generateInvoiceNo()
        // Paying less than the total is allowed on purpose — that's a
        // credit/due sale, not an error. amountPaid is clamped so a typo
        // can never create a *negative* due amount.
        val unpaid = money(total - amountPaid)
        val dueAmount = if (unpaid <= 0.009) 0.0 else unpaid

        val sale = Sale(
            invoiceNo = invoiceNo,
            createdAt = System.currentTimeMillis(),
            subTotal = subTotal,
            // Never more than the goods come to, or reports would overstate discounts.
            discountAmount = SaleTotal.discount(discountAmount, subTotal - lines.sumOf { it.lineDiscount }),
            taxAmount = taxAmount,
            total = total,
            amountPaid = amountPaid,
            changeDue = money(amountPaid - total).coerceAtLeast(0.0),
            paymentMethod = paymentMethod,
            customerName = customerName,
            note = note,
            customerId = linkedCustomerId,
            staffId = staffId,
            staffName = staffName,
            extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encode(extraCharges),
            roundOffAdjustment = roundOffAdjustment,
            bankName = bankName,
            splitMethod = split.firstOrNull()?.method,
            splitBankName = split.firstOrNull()?.bankName,
            splitAmount = split.firstOrNull()?.amount,
            moreSplits = SplitPayment.encodeMore(split.drop(1)),
            dueAmount = dueAmount,
            isPaid = dueAmount <= 0.009,
            exchangeCredit = exchangeCredit,
            exchangeForInvoice = exchangeForInvoice,
            advanceCredit = advanceCredit,
            advanceOrderNo = advanceOrderNo,
            pickupPending = if (pickupLater) true else null
        )
        val saleId = db.saleDao().insert(sale)

        for (line in lines) {
            db.saleItemDao().insert(
                SaleItem(
                    saleId = saleId,
                    productId = line.product?.id,
                    productName = line.name,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    unitCost = soldUnitCost(line.sourcedFromShop, line.sourcedCost, line.quantity, line.unitCost),
                    taxPercent = line.taxPercent,
                    lineDiscount = line.lineDiscount,
                    unit = line.unit,
                    note = line.note,
                    sourcedFromShop = line.sourcedFromShop,
                    listPrice = line.listPrice
                )
            )
            // Taken from another shop: it goes on the list of what we owe them.
            val shop = line.sourcedFromShop?.trim()
            if (!shop.isNullOrBlank()) {
                db.borrowedItemDao().insert(
                    BorrowedItem(
                        shopName = shop,
                        itemName = line.name,
                        quantity = line.quantity,
                        unit = line.unit,
                        amountOwed = line.sourcedCost?.coerceAtLeast(0.0) ?: 0.0,
                        invoiceNo = invoiceNo,
                        createdAt = sale.createdAt
                    )
                )
            }
            val product = line.product
            // A product deleted after it went into the cart is still sold, but
            // has no stock left to change.
            if (product != null && product.trackStock && db.productDao().getById(product.id) != null) {
                db.productDao().adjustStock(product.id, -line.quantity)
                db.stockMovementDao().insert(
                    StockMovement(
                        productId = product.id,
                        productName = product.name,
                        changeQty = -line.quantity,
                        reason = "Sale",
                        note = "Invoice $invoiceNo",
                        createdAt = sale.createdAt
                    )
                )
            }
        }
        saleId
    }

    /**
     * The bill that fulfils an advance order: the advance held on it counts as
     * already paid and [moneyReceived] is what the customer hands over now.
     * Returns the new bill's id, or null if the advance is no longer what the
     * cashier was shown, or the money doesn't cover the rest.
     */
    suspend fun completeAdvanceSale(
        advanceOrderId: Long,
        expectedApplied: Double,
        lines: List<CartLine>,
        discountAmount: Double,
        moneyReceived: Double,
        allowDue: Boolean,
        paymentMethod: String,
        bankName: String?,
        customerName: String?,
        note: String?,
        customerId: Long?,
        staffId: Long?,
        staffName: String?,
        extraCharges: List<ResolvedCharge>,
        roundOffAdjustment: Double,
        pickupLater: Boolean = false,
        split: List<PayPart> = emptyList(),
        customerPhone: String? = null
    ): Long? = db.withTransaction {
        val order = db.advanceOrderDao().getById(advanceOrderId) ?: return@withTransaction null
        val held = AdvanceMath.held(order, db.saleDao().getUsingAdvance())
        if (!AdvanceMath.canApply(order, held)) return@withTransaction null
        val total = saleTotal(lines, discountAmount, extraCharges, roundOffAdjustment)
        val applied = AdvanceMath.applied(held, total)
        if (applied <= 0.0 || abs(applied - expectedApplied) > 0.005) return@withTransaction null
        val toPay = money(total - applied)
        val received = if (toPay > 0.0) moneyReceived else 0.0
        if (!allowDue && received < toPay - 0.005) return@withTransaction null
        val saleId = completeSale(
            lines = lines,
            discountAmount = discountAmount,
            amountPaid = money(applied + received),
            paymentMethod = if (toPay > 0.0) paymentMethod else "Advance",
            customerName = customerName,
            note = note,
            customerId = customerId,
            staffId = staffId,
            staffName = staffName,
            extraCharges = extraCharges,
            roundOffAdjustment = roundOffAdjustment,
            bankName = if (toPay > 0.0) bankName else null,
            advanceCredit = applied,
            advanceOrderNo = order.orderNo,
            pickupLater = pickupLater,
            split = if (toPay > 0.0) split else emptyList(),
            customerPhone = customerPhone
        )
        db.advanceOrderDao().update(order.copy(status = "FULFILLED"))
        saleId
    }

    /** The saved customer a typed name and number belong to, adding one if new. Call inside the sale's transaction. */
    private suspend fun rememberCustomer(name: String?, phone: String?): Long? {
        if (name.isNullOrBlank()) return null
        val saved = db.customerDao().getAll()
        val known = saved.map { CustomerMerge.Known(it.id, it.name, it.phone, it.email, it.note) }
        return when (val match = CheckoutCustomer.resolve(name, phone, known)) {
            is CheckoutCustomer.Result.New -> db.customerDao().insert(Customer(name = match.name, phone = match.phone))
            is CheckoutCustomer.Result.Saved -> {
                if (match.fillPhone != null) {
                    saved.firstOrNull { it.id == match.id }?.let { db.customerDao().update(it.copy(phone = match.fillPhone)) }
                }
                match.id
            }
            CheckoutCustomer.Result.Unlinked -> null
        }
    }

    /** Call inside the transaction that saves the bill. */
    private suspend fun generateInvoiceNo(): String = DocumentNumbers.nextInvoiceNo(
        prefix = invoicePrefix(),
        billCount = db.saleDao().count(),
        randomSuffix = { Random.nextInt(100, 999) },
        isTaken = { db.saleDao().getByInvoiceNo(it) != null }
    )

    fun observeSales(): Flow<List<Sale>> = db.saleDao().observeAll()
    suspend fun getSale(id: Long) = db.saleDao().getById(id)
    suspend fun getSaleItems(saleId: Long) = db.saleItemDao().getForSale(saleId)
    suspend fun salesBetween(from: Long, to: Long) = db.saleDao().getBetween(from, to)
    suspend fun saleItemsBetween(from: Long, to: Long) = db.saleItemDao().getForSalesBetween(from, to)
    suspend fun allSales() = db.saleDao().getAll()

    /** All sales still owed, oldest first — the "who owes us money" list. */
    fun observeCreditSales(): Flow<List<Sale>> = db.saleDao().observeDue()

    // ---- Due payments (money received later against a credit / due sale) ----
    fun observeDuePayments(): Flow<List<DuePayment>> = db.duePaymentDao().observeCounted()
    suspend fun duePaymentsForSale(saleId: Long) = db.duePaymentDao().getForSale(saleId)
    /** Due payments that count as money received, i.e. not on a voided bill. */
    suspend fun countedDuePayments() = db.duePaymentDao().getCounted()

    /**
     * Records a payment received against an outstanding credit sale: reduces
     * [Sale.dueAmount], bumps [Sale.amountPaid], flips [Sale.isPaid] once
     * nothing is owed, and saves a [DuePayment] row (with its own receipt
     * number) so the payment shows on the bill and can be printed.
     *
     * The sale is read fresh inside the transaction, so a payment recorded
     * from another screen a moment earlier can't be counted twice. The amount
     * is capped at what's due, so the due amount never goes below zero.
     * Returns the saved payment, or null if nothing was due (or [amount] ≤ 0).
     */
    suspend fun receiveDuePayment(
        saleId: Long,
        amount: Double,
        paymentMethod: String,
        bankName: String?,
        note: String?,
        staffId: Long?,
        staffName: String?,
        /** The payment charge on the amount actually applied. */
        chargeOn: (Double) -> Double = { 0.0 }
    ): DuePayment? = db.withTransaction {
        val sale = db.saleDao().getById(saleId) ?: return@withTransaction null
        if (sale.isVoided) return@withTransaction null
        val applied = amount.coerceIn(0.0, sale.dueAmount)
        if (applied <= 0.0) return@withTransaction null
        val remaining = money(sale.dueAmount - applied)
        val newDue = if (remaining <= 0.009) 0.0 else remaining
        db.saleDao().update(
            sale.copy(
                dueAmount = newDue,
                amountPaid = money(sale.amountPaid + applied),
                isPaid = newDue <= 0.009
            )
        )
        val payment = DuePayment(
            saleId = sale.id,
            // Highest existing number + 1 (not a row count), worked out in this same transaction.
            receiptNo = DocumentNumbers.nextDuePaymentReceiptNo(db.duePaymentDao().getAll().map { it.receiptNo }),
            amount = applied,
            dueBefore = sale.dueAmount,
            paymentMethod = paymentMethod,
            bankName = bankName?.trim()?.ifBlank { null },
            note = note?.trim()?.ifBlank { null },
            staffId = staffId,
            staffName = staffName,
            createdAt = System.currentTimeMillis(),
            charge = money(chargeOn(applied)).takeIf { it > 0.0 }
        )
        payment.copy(id = db.duePaymentDao().insert(payment))
    }

    // ---- Money received without a bill or sale ----
    fun observeMoneyIn(): Flow<List<MoneyIn>> = db.moneyInDao().observeAll()
    suspend fun moneyInBetween(from: Long, to: Long) = db.moneyInDao().getBetween(from, to)
    suspend fun saveMoneyIn(entry: MoneyIn): Long =
        if (entry.id == 0L) db.moneyInDao().insert(entry) else {
            db.moneyInDao().update(entry); entry.id
        }
    suspend fun deleteMoneyIn(entry: MoneyIn) = db.moneyInDao().delete(entry)

    // ---- Items borrowed from outside (owed back as money or in kind) ----
    fun observeBorrowedItems(): Flow<List<BorrowedItem>> = db.borrowedItemDao().observeAll()
    suspend fun addBorrowedItem(item: BorrowedItem): Long = db.borrowedItemDao().insert(item)
    suspend fun deleteBorrowedItem(item: BorrowedItem) = db.borrowedItemDao().delete(item)
    suspend fun saleIdForInvoice(invoiceNo: String): Long? = db.saleDao().getByInvoiceNo(invoiceNo)?.id

    /** Sets what is owed for an open item. It can't go below what has been paid. */
    suspend fun setBorrowedAmount(id: Long, amount: Double) = db.withTransaction {
        val item = db.borrowedItemDao().getById(id) ?: return@withTransaction
        if (item.settledAt != null) return@withTransaction
        val owed = amount.coerceAtLeast(item.paidAmount)
        val done = item.paidAmount > 0.0 && item.paidAmount >= owed - 0.009
        db.borrowedItemDao().update(
            item.copy(
                amountOwed = owed,
                settledAt = if (done) System.currentTimeMillis() else null,
                settledBy = if (done) BorrowedItem.SETTLED_PAID else null
            )
        )
        if (owed > 0.0 && item.quantity > 0.0) recostSoldLine(item, owed / item.quantity)
    }

    /** Records money paid for an open item, settling it once fully paid. */
    suspend fun payBorrowedItem(id: Long, amount: Double) = db.withTransaction {
        val item = db.borrowedItemDao().getById(id) ?: return@withTransaction
        if (item.settledAt != null) return@withTransaction
        val applied = amount.coerceIn(0.0, (item.amountOwed - item.paidAmount).coerceAtLeast(0.0))
        if (applied <= 0.0) return@withTransaction
        val paid = item.paidAmount + applied
        val done = paid >= item.amountOwed - 0.009
        db.borrowedItemDao().update(
            item.copy(
                paidAmount = paid,
                settledAt = if (done) System.currentTimeMillis() else null,
                settledBy = if (done) BorrowedItem.SETTLED_PAID else null
            )
        )
    }

    /** Settles an open item by giving the shop the same item back. */
    suspend fun markBorrowedReturned(id: Long) = db.withTransaction {
        val item = db.borrowedItemDao().getById(id) ?: return@withTransaction
        if (item.settledAt != null) return@withTransaction
        db.borrowedItemDao().update(
            item.copy(settledAt = System.currentTimeMillis(), settledBy = BorrowedItem.SETTLED_RETURNED)
        )
        // Given back in kind: the goods cost what our own do. Money already paid
        // for them is gone all the same, so it becomes an expense (owner's rule, 28 Dec).
        recostSoldLine(item, null)
        if (item.paidAmount > 0.0) {
            db.expenseDao().insert(
                Expense(
                    categoryName = str(R.string.outside_item_category),
                    amount = money(item.paidAmount),
                    note = listOfNotNull(item.shopName, "${item.itemName} × ${item.quantity.qtyText()} ${item.unit}", item.invoiceNo).joinToString(" · "),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Puts what an outside item cost on the bill line it was sold on, so profit
     * uses it, and on the cost of any of it already returned to stock. A null
     * [unitCost] means the product's own cost price. Call inside a transaction.
     */
    private suspend fun recostSoldLine(borrowed: BorrowedItem, unitCost: Double?) {
        val invoiceNo = borrowed.invoiceNo ?: return
        val sale = db.saleDao().getByInvoiceNo(invoiceNo) ?: return
        fun same(a: Double, b: Double) = abs(a - b) <= ReturnMath.QTY_EPSILON
        val lines = db.saleItemDao().getForSale(sale.id).filter {
            it.sourcedFromShop?.trim() == borrowed.shopName && it.productName == borrowed.itemName &&
                same(it.quantity, borrowed.quantity)
        }.sortedBy { it.id }
        // The same item twice on one bill: matched in the order they were made.
        val twins = db.borrowedItemDao().getAll().filter {
            it.invoiceNo == invoiceNo && it.shopName == borrowed.shopName && it.itemName == borrowed.itemName &&
                same(it.quantity, borrowed.quantity)
        }.sortedBy { it.id }
        val line = lines.getOrNull(twins.indexOfFirst { it.id == borrowed.id }) ?: return
        val product = line.productId?.let { db.productDao().getById(it) }
        val cost = unitCost ?: product?.costPrice ?: return
        val change = cost - line.unitCost
        if (abs(change) < 0.000001) return
        db.saleItemDao().update(line.copy(unitCost = cost))
        val returnMoves = db.stockMovementDao().getByReason("Return")
        for (refund in db.refundDao().getForSale(sale.id)) {
            val costBack = refund.costBack ?: continue
            val quantity = db.refundItemDao().getForRefund(refund.id).filter { it.saleItemId == line.id }.sumOf { it.quantity }
            val putBack = product == null || !product.trackStock ||
                returnMoves.any { it.productId == product.id && it.createdAt == refund.createdAt }
            if (quantity > 0.0 && putBack) {
                db.refundDao().update(refund.copy(costBack = money(costBack + change * quantity)))
            }
        }
    }

    // ---- Expenses ----
    fun observeExpenses(): Flow<List<Expense>> = db.expenseDao().observeAll()
    suspend fun expensesBetween(from: Long, to: Long) = db.expenseDao().getBetween(from, to)
    suspend fun saveExpense(expense: Expense) =
        if (expense.id == 0L) db.expenseDao().insert(expense) else {
            db.expenseDao().update(expense); expense.id
        }
    suspend fun deleteExpense(expense: Expense) = db.expenseDao().delete(expense)

    fun observeExpenseCategories(): Flow<List<ExpenseCategory>> = db.expenseCategoryDao().observeAll()
    suspend fun addExpenseCategory(name: String) = db.expenseCategoryDao().insert(ExpenseCategory(name = name))
    suspend fun deleteExpenseCategory(category: ExpenseCategory) = db.expenseCategoryDao().delete(category)

    // ---- Customers ----
    fun observeCustomers(): Flow<List<Customer>> = db.customerDao().observeAll()
    suspend fun getCustomer(id: Long) = db.customerDao().getById(id)
    suspend fun saveCustomer(customer: Customer): Long =
        if (customer.id == 0L) db.customerDao().insert(customer) else {
            db.customerDao().update(customer); customer.id
        }
    suspend fun deleteCustomer(customer: Customer) = db.customerDao().delete(customer)
    suspend fun salesForCustomer(customerId: Long) =
        db.saleDao().getAll().filter { it.customerId == customerId }

    // ---- Held orders (park / resume a cart mid-sale) ----
    fun observeHeldOrders(): Flow<List<HeldOrder>> = db.heldOrderDao().observeAll()
    suspend fun holdOrder(order: HeldOrder): Long = db.heldOrderDao().insert(order)
    suspend fun deleteHeldOrder(order: HeldOrder) = db.heldOrderDao().delete(order)

    /**
     * Deletes a resumed order's row, but only if it is still that order: a
     * restore in between can give its id to another one.
     */
    suspend fun discardResumedOrder(order: HeldOrder) = db.withTransaction {
        val dao = db.heldOrderDao()
        dao.getAll().firstOrNull { it.id == order.id && it.createdAt == order.createdAt }?.let { dao.delete(it) }
    }

    // ---- Refunds / returns / exchanges ----

    /** A return checked against the bill as it stands now. */
    class ReturnQuote(
        val sale: Sale,
        val items: List<SaleItem>,
        val lines: List<ReturnedLine>,
        /** What the customer paid for what is coming back. */
        val value: Double,
        /** What they get for it. */
        val credit: Double,
        /** See [Refund.chargesBackToDate]. */
        val chargesBackToDate: Double
    )

    suspend fun refundsForSale(saleId: Long) = db.refundDao().getForSale(saleId)

    /** The extra charges earlier returns on this bill recorded as given back. */
    suspend fun chargesRecorded(saleId: Long): Double =
        db.refundDao().getForSale(saleId).maxOfOrNull { it.chargesBackToDate ?: 0.0 } ?: 0.0
    suspend fun refundItems(refundId: Long) = db.refundItemDao().getForRefund(refundId)
    suspend fun refundsBetween(from: Long, to: Long) = db.refundDao().getBetween(from, to)

    /** How much of each of these bill lines earlier returns already took back. */
    suspend fun returnedQuantities(items: List<SaleItem>): Map<Long, Double> =
        items.associate { item -> item.id to db.refundItemDao().getForSaleItem(item.id).sumOf { it.quantity } }

    /**
     * Works out [request] against the bill as it stands now, or null if it no
     * longer fits (say, the same items were returned in the meantime).
     */
    suspend fun quoteReturn(request: ReturnRequest): ReturnQuote? = db.withTransaction {
        val sale = db.saleDao().getById(request.saleId) ?: return@withTransaction null
        if (sale.isVoided) return@withTransaction null
        val items = db.saleItemDao().getForSale(sale.id)
        val before = returnedQuantities(items)
        val itemsById = items.associateBy { it.id }
        val lines = request.lines.filter { it.quantity > ReturnMath.QTY_EPSILON }
        val now = lines.groupBy { it.saleItemId }.mapValues { (_, list) -> list.sumOf { it.quantity } }
        val fits = now.isNotEmpty() && now.all { (id, quantity) ->
            val item = itemsById[id]
            item != null && quantity <= item.quantity - (before[id] ?: 0.0) + ReturnMath.QTY_EPSILON
        }
        if (!fits) return@withTransaction null

        val charged = chargesRecorded(sale.id)
        val value = sale.returnValueOf(items, before, now, request.includeCharges, charged)
        val goodsValue = sale.returnValueOf(items, before, now, includeCharges = false, chargesRecorded = charged)
        val credit = ReturnMath.credit(value, request.type, request.typedValue)
        ReturnQuote(
            sale, items, lines, value, credit,
            sale.chargesBackToDateOf(items, before, charged, credit, goodsValue)
        )
    }

    /**
     * A return with no new purchase: the goods go back into stock, any unpaid
     * amount on the bill is reduced first and the rest is handed back by
     * [refundMethod]. The bill itself is never edited or deleted. Returns false,
     * changing nothing, if the return no longer fits the bill.
     */
    suspend fun processReturn(
        request: ReturnRequest,
        refundMethod: String?,
        bankName: String?,
        staffName: String?
    ): Boolean = db.withTransaction {
        val quote = quoteReturn(request) ?: return@withTransaction false
        val split = ReturnMath.split(quote.credit, quote.sale.dueAmount)
        recordReturn(quote, split, request.note, refundMethod, bankName, staffName, exchangeInvoiceNo = null)
        true
    }

    /**
     * A return and the new purchase made with it, saved together or not at all.
     * [moneyReceived] is what the customer hands over now, on top of the return
     * credit. [paymentMethod] is how the difference changes hands, whichever
     * way it goes. Returns the new bill's id, or null if the return no longer
     * fits the original bill.
     */
    suspend fun completeExchange(
        request: ReturnRequest,
        lines: List<CartLine>,
        discountAmount: Double,
        moneyReceived: Double,
        /** Whether what's still to pay may be left as due / credit. */
        allowDue: Boolean,
        paymentMethod: String,
        bankName: String?,
        customerName: String?,
        note: String?,
        customerId: Long?,
        staffId: Long?,
        staffName: String?,
        extraCharges: List<ResolvedCharge>,
        roundOffAdjustment: Double,
        pickupLater: Boolean = false,
        payment: List<PayPart> = emptyList(),
        customerPhone: String? = null
    ): Long? = db.withTransaction {
        val quote = quoteReturn(request) ?: return@withTransaction null
        val total = saleTotal(lines, discountAmount, extraCharges, roundOffAdjustment)
        val split = ReturnMath.split(quote.credit, quote.sale.dueAmount, total)
        val customerPays = split.toPay > 0.0
        if (customerPays && !allowDue && moneyReceived < split.toPay - 0.005) return@withTransaction null
        val newSaleId = completeSale(
            lines = lines,
            discountAmount = discountAmount,
            amountPaid = split.exchangeCredit + if (customerPays) moneyReceived else 0.0,
            paymentMethod = if (customerPays) paymentMethod else "Exchange",
            customerName = customerName,
            note = note,
            customerId = customerId,
            staffId = staffId,
            staffName = staffName,
            extraCharges = extraCharges,
            roundOffAdjustment = roundOffAdjustment,
            bankName = if (customerPays) bankName else null,
            exchangeCredit = split.exchangeCredit,
            exchangeForInvoice = quote.sale.invoiceNo,
            pickupLater = pickupLater,
            split = if (customerPays) payment else emptyList(),
            customerPhone = customerPhone
        )
        recordReturn(
            quote, split, request.note, paymentMethod, bankName, staffName,
            exchangeInvoiceNo = db.saleDao().getById(newSaleId)?.invoiceNo
        )
        newSaleId
    }

    /** Writes one return: its record, the stock coming back and the bill's totals. Call inside a transaction. */
    private suspend fun recordReturn(
        quote: ReturnQuote,
        split: CreditSplit,
        note: String?,
        refundMethod: String?,
        bankName: String?,
        staffName: String?,
        exchangeInvoiceNo: String?
    ) {
        val sale = quote.sale
        val now = System.currentTimeMillis()
        val paidBack = split.cashBack > 0.0
        val itemsById = quote.items.associateBy { it.id }
        val costBack = quote.lines.filter { it.restock }
            .sumOf { it.quantity * itemsById.getValue(it.saleItemId).unitCost }
        val refundId = db.refundDao().insert(
            Refund(
                saleId = sale.id,
                amount = quote.credit,
                note = note?.trim()?.ifBlank { null },
                createdAt = now,
                cashBack = split.cashBack,
                dueCancelled = split.dueCancelled,
                exchangeCredit = split.exchangeCredit,
                exchangeInvoiceNo = exchangeInvoiceNo,
                paymentMethod = if (paidBack) refundMethod else null,
                bankName = if (paidBack) bankName?.trim()?.ifBlank { null } else null,
                staffName = staffName,
                chargesBackToDate = quote.chargesBackToDate,
                costBack = ReturnMath.round2(costBack)
            )
        )

        for (line in quote.lines) {
            val item = itemsById.getValue(line.saleItemId)
            db.refundItemDao().insert(
                RefundItem(
                    refundId = refundId,
                    saleItemId = item.id,
                    productId = item.productId,
                    productName = item.productName,
                    quantity = line.quantity,
                    amount = line.quantity * item.unitPrice
                )
            )
            val product = item.productId?.let { db.productDao().getById(it) }
            if (line.restock && product != null && product.trackStock) {
                db.productDao().adjustStock(product.id, line.quantity)
                db.stockMovementDao().insert(
                    StockMovement(
                        productId = product.id,
                        productName = product.name,
                        changeQty = line.quantity,
                        reason = "Return",
                        note = "Return on ${sale.invoiceNo}",
                        createdAt = now
                    )
                )
            }
        }

        val remainingDue = sale.dueAmount - split.dueCancelled
        val newDue = if (remainingDue <= 0.009) 0.0 else remainingDue
        // Once everything has come back there is nothing left to collect.
        val returned = returnedQuantities(quote.items)
        val nothingLeft = quote.items.all { it.quantity - (returned[it.id] ?: 0.0) <= ReturnMath.QTY_EPSILON }
        db.saleDao().update(
            sale.copy(
                pickupPending = if (nothingLeft && sale.pickedUpAt == null) null else sale.pickupPending,
                refundedAmount = sale.refundedAmount + quote.credit,
                dueAmount = newDue,
                isPaid = newDue <= 0.009
            )
        )
    }

    // ---- Voiding a whole bill ----

    enum class VoidResult { VOIDED, ALREADY_VOIDED, HAS_RETURNS, PAID_WITH_EXCHANGE, ADVANCE_GIVEN_BACK, NOT_FOUND }

    /** Why [sale] can't be voided as it stands, or null if it can. */
    suspend fun voidBlocker(sale: Sale): VoidResult? = when {
        sale.isVoided -> VoidResult.ALREADY_VOIDED
        // A return has already moved stock and money for part of the bill.
        db.refundDao().getForSale(sale.id).isNotEmpty() -> VoidResult.HAS_RETURNS
        // Goods the customer brought back paid for part of it: voiding would lose that credit.
        (sale.exchangeCredit ?: 0.0) > 0.009 -> VoidResult.PAID_WITH_EXCHANGE
        // The rest of its advance was handed back; a second hand-back couldn't be recorded.
        advanceOrderOf(sale)?.givenBackAt != null -> VoidResult.ADVANCE_GIVEN_BACK
        else -> null
    }

    /** The advance order whose money [sale] used, or null. */
    private suspend fun advanceOrderOf(sale: Sale): AdvanceOrder? {
        val orderNo = sale.advanceOrderNo ?: return null
        return db.advanceOrderDao().getAll()
            .firstOrNull { it.orderNo == orderNo && sale.createdAt >= it.createdAt }
    }

    /**
     * Cancels a whole bill, as if the sale had never happened: its stock goes
     * back (logged as "Void" movements) and it is marked voided, which takes
     * it and its due payments out of every figure. The bill, its lines and its
     * payments are kept. One transaction, and checked inside it, so a double
     * tap can't put the stock back twice.
     */
    suspend fun voidSale(saleId: Long, reason: String, voidedBy: String?): VoidResult = db.withTransaction {
        val sale = db.saleDao().getById(saleId) ?: return@withTransaction VoidResult.NOT_FOUND
        val blocker = voidBlocker(sale)
        if (blocker != null) return@withTransaction blocker
        val now = System.currentTimeMillis()
        // An advance it used is held for the customer again, and can go on another bill.
        advanceOrderOf(sale)?.let { db.advanceOrderDao().update(it.copy(status = "PENDING")) }
        for (item in db.saleItemDao().getForSale(sale.id)) {
            val product = item.productId?.let { db.productDao().getById(it) } ?: continue
            if (!product.trackStock) continue
            db.productDao().adjustStock(product.id, item.quantity)
            db.stockMovementDao().insert(
                StockMovement(
                    productId = product.id,
                    productName = product.name,
                    changeQty = item.quantity,
                    reason = "Void",
                    note = "Void of ${sale.invoiceNo}",
                    createdAt = now
                )
            )
        }
        db.saleDao().update(
            sale.copy(isVoided = true, voidedAt = now, voidReason = reason.trim(), voidedBy = voidedBy)
        )
        VoidResult.VOIDED
    }

    // ---- Goods left in the shop ----
    suspend fun markLeftInShop(saleId: Long) = db.saleDao().setPickupPending(saleId, true)
    suspend fun unmarkLeftInShop(saleId: Long) = db.saleDao().setPickupPending(saleId, null)
    suspend fun confirmPickup(saleId: Long, by: String?, note: String) =
        db.saleDao().confirmPickup(saleId, System.currentTimeMillis(), by, note.trim().ifBlank { null })
    suspend fun undoPickup(saleId: Long) = db.saleDao().undoPickup(saleId)

    // ---- Staff (local PIN accounts only — never an internet login) ----
    fun observeStaff(): Flow<List<StaffUser>> = db.staffUserDao().observeAll()
    suspend fun allStaff() = db.staffUserDao().getAll()
    suspend fun staffByPin(pin: String) = db.staffUserDao().getByPin(pin)
    suspend fun saveStaff(staff: StaffUser): Long =
        if (staff.id == 0L) db.staffUserDao().insert(staff) else {
            db.staffUserDao().update(staff); staff.id
        }
    suspend fun deleteStaff(staff: StaffUser) = db.staffUserDao().delete(staff)

    // ---- Quotations (price checks that never touch stock or reports) ----
    fun observeQuotations(): Flow<List<Quotation>> = db.quotationDao().observeAll()
    suspend fun saveQuotation(quotation: Quotation): Long = db.quotationDao().insert(quotation)
    suspend fun deleteQuotation(quotation: Quotation) = db.quotationDao().delete(quotation)

    // ---- Payables (money this shop owes someone else, independent of any sale) ----
    fun observePayables(): Flow<List<Payable>> = db.payableDao().observeAll()
    suspend fun savePayable(payable: Payable): Long =
        if (payable.id == 0L) db.payableDao().insert(payable) else {
            db.payableDao().update(payable); payable.id
        }
    suspend fun deletePayable(payable: Payable) = db.payableDao().delete(payable)

    /**
     * Records a payment this shop makes toward a payable, marking it settled once
     * fully paid. Only [payable]'s id is used: the row is read fresh inside the
     * transaction (like [payBorrowedItem]), so two payments made from the same
     * stale list item, or a double tap, add up instead of the second one
     * overwriting the first.
     */
    suspend fun payTowardPayable(payable: Payable, amount: Double): Unit = db.withTransaction {
        val current = db.payableDao().getById(payable.id) ?: return@withTransaction
        val remaining = (current.totalAmount - current.paidAmount).coerceAtLeast(0.0)
        val applied = amount.coerceIn(0.0, remaining)
        if (applied <= 0.0) return@withTransaction
        val newPaid = current.paidAmount + applied
        db.payableDao().update(
            current.copy(paidAmount = newPaid, isSettled = newPaid >= current.totalAmount - 0.009)
        )
    }

    // ---- Advance orders (customer pays up front for stock that isn't in yet) ----
    fun observeAdvanceOrders(): Flow<List<AdvanceOrder>> = db.advanceOrderDao().observeAll()
    suspend fun saveAdvanceOrder(order: AdvanceOrder): Long =
        if (order.id == 0L) db.advanceOrderDao().insert(order) else {
            db.advanceOrderDao().update(order); order.id
        }
    fun observeSalesUsingAdvance(): Flow<List<Sale>> = db.saleDao().observeUsingAdvance()

    /** The orders an advance can be taken from now, each with what is held. */
    suspend fun openAdvances(): List<Pair<AdvanceOrder, Double>> = db.withTransaction {
        val used = db.saleDao().getUsingAdvance()
        db.advanceOrderDao().getAll()
            .map { it to AdvanceMath.held(it, used) }
            .filter { (order, held) -> AdvanceMath.canApply(order, held) }
    }

    /** Removes an order, unless its money is on a bill or was handed back. */
    suspend fun deleteAdvanceOrder(order: AdvanceOrder): Unit = db.withTransaction {
        val current = db.advanceOrderDao().getById(order.id) ?: return@withTransaction
        val used = AdvanceMath.billsUsing(current, db.saleDao().getUsingAdvance()).isNotEmpty()
        if (AdvanceMath.canDelete(current, used)) db.advanceOrderDao().delete(current)
    }

    /**
     * Hands back whatever is still held on an order and records when. An order
     * no bill used is cancelled by this.
     */
    suspend fun giveBackAdvance(order: AdvanceOrder): Unit = db.withTransaction {
        val current = db.advanceOrderDao().getById(order.id) ?: return@withTransaction
        // One hand-back per order: a second would move the first one's date.
        if (current.givenBackAt != null) return@withTransaction
        val sales = db.saleDao().getUsingAdvance()
        val held = AdvanceMath.held(current, sales)
        val used = AdvanceMath.billsUsing(current, sales).isNotEmpty()
        if (!AdvanceMath.canGiveBack(current, held, used)) return@withTransaction
        db.advanceOrderDao().update(
            current.copy(
                status = if (used) current.status else "CANCELLED",
                givenBackAmount = held,
                givenBackAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Saves a NEW advance order and returns it with its id and its "ADV-0001"
     * style number. [order]'s own `orderNo` and `id` are ignored: the number is
     * the highest existing one + 1 (not a row count), worked out in the same
     * transaction that inserts the row.
     */
    suspend fun createAdvanceOrder(order: AdvanceOrder): AdvanceOrder = db.withTransaction {
        val orderNo = DocumentNumbers.nextAdvanceOrderNo(db.advanceOrderDao().getAll().map { it.orderNo })
        val numbered = order.copy(id = 0L, orderNo = orderNo)
        numbered.copy(id = db.advanceOrderDao().insert(numbered))
    }

    /**
     * Sets an advance order's status. Only [order]'s id is used: the row is read
     * fresh inside the transaction, so a stale list item can't write old values
     * back over a newer row.
     */
    suspend fun updateAdvanceOrderStatus(order: AdvanceOrder, status: String): Unit = db.withTransaction {
        val current = db.advanceOrderDao().getById(order.id) ?: return@withTransaction
        db.advanceOrderDao().update(current.copy(status = status))
    }

    // ---- Backup / restore (raw access for BackupManager) ----

    /**
     * Restores tables from a backup. Each table whose list is non-null is
     * emptied and refilled from that list; a null list leaves that table
     * exactly as it is, so a backup holding only some parts doesn't wipe
     * the rest.
     *
     * Everything runs in ONE transaction: if any row fails to insert (or a
     * foreign key doesn't line up), the whole restore is rolled back and
     * the shop's current data is left untouched.
     */
    suspend fun replaceTables(
        categories: List<Category>? = null,
        products: List<Product>? = null,
        stockMovements: List<StockMovement>? = null,
        sales: List<Sale>? = null,
        saleItems: List<SaleItem>? = null,
        refunds: List<Refund>? = null,
        refundItems: List<RefundItem>? = null,
        duePayments: List<DuePayment>? = null,
        customers: List<Customer>? = null,
        expenses: List<Expense>? = null,
        expenseCategories: List<ExpenseCategory>? = null,
        heldOrders: List<HeldOrder>? = null,
        quotations: List<Quotation>? = null,
        payables: List<Payable>? = null,
        advanceOrders: List<AdvanceOrder>? = null,
        staff: List<StaffUser>? = null,
        moneyIn: List<MoneyIn>? = null,
        borrowedItems: List<BorrowedItem>? = null,
        offers: List<Offer>? = null
    ) = db.withTransaction {
        val sql = db.openHelper.writableDatabase
        // Foreign keys are checked once at commit instead of row by row,
        // so the insert order below can't trip them half-way.
        sql.execSQL("PRAGMA defer_foreign_keys = TRUE")

        // Empty children before parents.
        if (refundItems != null) sql.execSQL("DELETE FROM refund_items")
        if (refunds != null) sql.execSQL("DELETE FROM refunds")
        if (duePayments != null) sql.execSQL("DELETE FROM due_payments")
        if (saleItems != null) sql.execSQL("DELETE FROM sale_items")
        if (sales != null) sql.execSQL("DELETE FROM sales")
        if (stockMovements != null) sql.execSQL("DELETE FROM stock_movements")
        if (products != null) sql.execSQL("DELETE FROM products")
        if (categories != null) sql.execSQL("DELETE FROM categories")
        if (customers != null) sql.execSQL("DELETE FROM customers")
        if (expenses != null) sql.execSQL("DELETE FROM expenses")
        if (expenseCategories != null) sql.execSQL("DELETE FROM expense_categories")
        if (heldOrders != null) sql.execSQL("DELETE FROM held_orders")
        if (quotations != null) sql.execSQL("DELETE FROM quotations")
        if (payables != null) sql.execSQL("DELETE FROM payables")
        if (advanceOrders != null) sql.execSQL("DELETE FROM advance_orders")
        if (staff != null) sql.execSQL("DELETE FROM staff_users")
        if (moneyIn != null) sql.execSQL("DELETE FROM money_in")
        if (borrowedItems != null) sql.execSQL("DELETE FROM borrowed_items")
        if (offers != null) sql.execSQL("DELETE FROM offers")

        // Inserted with their original (nonzero) ids preserved, so that
        // products.categoryId / saleItems.saleId foreign keys still line up.
        categories?.let { db.categoryDao().insertAll(it) }
        products?.let { db.productDao().insertAll(it) }
        // Products from a backup made before they had a permanent id.
        if (products != null) sql.execSQL(AppDatabase.FILL_PRODUCT_UIDS_SQL)
        stockMovements?.let { db.stockMovementDao().insertAll(it) }
        sales?.let { db.saleDao().insertAll(it) }
        saleItems?.let { db.saleItemDao().insertAll(it) }
        refunds?.let { db.refundDao().insertAll(it) }
        refundItems?.let { db.refundItemDao().insertAll(it) }
        duePayments?.let { db.duePaymentDao().insertAll(it) }
        customers?.let { db.customerDao().insertAll(it) }
        expenses?.let { db.expenseDao().insertAll(it) }
        expenseCategories?.let { db.expenseCategoryDao().insertAll(it) }
        heldOrders?.let { db.heldOrderDao().insertAll(it) }
        quotations?.let { db.quotationDao().insertAll(it) }
        payables?.let { db.payableDao().insertAll(it) }
        advanceOrders?.let { db.advanceOrderDao().insertAll(it) }
        staff?.let { db.staffUserDao().insertAll(it) }
        moneyIn?.let { db.moneyInDao().insertAll(it) }
        borrowedItems?.let { db.borrowedItemDao().insertAll(it) }
        offers?.let { db.offerDao().insertAll(it) }
        // A backup from before offers replaces the categories but says nothing
        // about offers: a category offer could now point at another category.
        if (categories != null && offers == null) {
            sql.execSQL("UPDATE offers SET isActive = 0 WHERE categoryId IS NOT NULL")
        }
        // Sales from a file without the borrowed-items list (an older backup):
        // list their outside items, as upgrading did for the ones already here.
        if (sales != null && saleItems != null && borrowedItems == null) {
            sql.execSQL(AppDatabase.BORROWED_FROM_BILLS_SQL)
        }
        // Returns from a backup made before they recorded their cost.
        if (refunds != null) sql.execSQL(AppDatabase.costBackSql(fromStockHistory = stockMovements != null))
        Unit
    }

    fun rawDb(): AppDatabase = db
}
