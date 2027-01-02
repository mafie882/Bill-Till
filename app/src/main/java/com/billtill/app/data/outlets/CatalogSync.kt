package com.billtill.app.data.outlets

import com.billtill.app.data.PaymentCharge
import com.billtill.app.data.PaymentOptions
import android.content.Context
import androidx.room.withTransaction
import com.billtill.app.R
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.ShopIdentity
import com.billtill.app.data.ShopMode
import com.billtill.app.data.entity.Category
import com.billtill.app.data.entity.Customer
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.data.entity.StockMovement
import com.billtill.app.data.isActiveAdmin
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.data.repository.newProductUid
import com.billtill.app.i18n.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs

/**
 * Main shop <-> outlets: the catalog the main shop sends (products, prices,
 * stock, customers, staff) and the stock the main shop takes from the outlets'
 * day files. The rules themselves are in CatalogLogic.kt; this file carries
 * them out against the database. Nothing here talks to anything: the owner
 * moves the files by hand, like the day files.
 */
object CatalogSync {

    // ------------------------------------------------- main shop: make a catalog

    /**
     * Collects what [options] ask for from this (the main) shop's database.
     * With stock, the outlet day files already held are added to the count
     * first (see [StockSync.applyStored]), so the count in the catalog and the
     * list of files it says were applied agree, and the first catalog with
     * stock fixes the day sharing starts.
     */
    suspend fun build(context: Context, repository: PosRepository, options: CatalogOptions): CatalogFile =
        withContext(Dispatchers.IO) {
            val db = repository.rawDb()
            val sharing = options.products && options.stock
            val today = OutletDays.dayString(System.currentTimeMillis())
            val shareFrom = if (sharing) SettingsPrefs.stockShareFrom(context) ?: today else null
            val applied = if (shareFrom != null) StockSync.applyStored(context, repository, shareFrom).applied else emptyList()
            val madeAt = System.currentTimeMillis()

            val file = db.withTransaction {
                val categories = db.categoryDao().getAll()
                val categoryName = categories.associate { it.id to it.name }
                CatalogFile(
                    kind = Catalogs.KIND,
                    formatVersion = Catalogs.FORMAT_VERSION,
                    shopCode = ShopIdentity.code(context),
                    shopName = ShopIdentity.displayName(context),
                    exportedAt = madeAt,
                    categories = if (options.products) {
                        categories.map { CatalogCategory(name = it.name, colorHex = it.colorHex, sortOrder = it.sortOrder) }
                    } else null,
                    products = if (options.products) {
                        db.productDao().getAll().map {
                            CatalogProduct(
                                uid = it.uid,
                                name = it.name,
                                sku = it.sku,
                                barcode = it.barcode,
                                categoryName = it.categoryId?.let { id -> categoryName[id] },
                                sellPrice = it.sellPrice,
                                costPrice = it.costPrice,
                                taxPercent = it.taxPercent,
                                trackStock = it.trackStock,
                                lowStockThreshold = it.lowStockThreshold,
                                isActive = it.isActive,
                                unit = it.unit,
                                specJson = it.specJson,
                                nickname = it.nickname,
                                stockQty = if (sharing && it.trackStock) it.stockQty else null
                            )
                        }
                    } else null,
                    customers = if (options.customers) {
                        db.customerDao().getAll().map {
                            CatalogCustomer(name = it.name, phone = it.phone, email = it.email, note = it.note)
                        }
                    } else null,
                    staff = if (options.staff) {
                        db.staffUserDao().getAll().map {
                            CatalogStaff(
                                name = it.name,
                                pin = it.pin,
                                role = it.role,
                                isActive = it.isActive,
                                permissions = it.permissions
                            )
                        }
                    } else null,
                    sharesStock = if (sharing) true else null,
                    stockFromDay = shareFrom,
                    applied = if (sharing) applied else null,
                    paymentRates = if (options.charges) {
                        PaymentCharge.decode(SettingsPrefs.paymentRates(context)).map { CatalogRate(it.name, it.type.name, it.value) }
                    } else null,
                    banks = if (options.charges) SettingsPrefs.bankNames(context) else null,
                    mobiles = if (options.charges) SettingsPrefs.mobileNames(context) else null,
                    methods = if (options.charges) SettingsPrefs.customMethods(context) else null
                )
            }
            if (shareFrom != null && SettingsPrefs.stockShareFrom(context) == null) {
                SettingsPrefs.setStockShareFrom(context, shareFrom)
            }
            file
        }

    // ------------------------------------------------- outlet: take a catalog

    class ReadResult(val file: CatalogFile?, val error: String?)

    /** Reads and checks a catalog file; [label] names it in the messages. */
    fun read(context: Context, label: String, input: InputStream): ReadResult = try {
        readCatalog(context, label, input)
    } catch (e: OutOfMemoryError) {
        // Under the size limit, but still more than this phone can hold.
        ReadResult(null, str(R.string.import_too_big, label))
    }

    private fun readCatalog(context: Context, label: String, input: InputStream): ReadResult {
        val bytes = try {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > Catalogs.MAX_BYTES) return ReadResult(null, str(R.string.import_too_big, label))
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        } catch (e: IOException) {
            return ReadResult(null, str(R.string.import_read_error, label, e.message ?: "read error"))
        }

        val file = Catalogs.parse(bytes)
        val code = file?.shopCode.orEmpty()
        val version = file?.formatVersion ?: 0
        val madeAt = file?.exportedAt ?: 0L
        val lastTaken = SettingsPrefs.catalogImportedAt(context)
        val error = when {
            file == null || file.kind != Catalogs.KIND -> str(R.string.cat_err_not_catalog, label)
            version < 1 || version > Catalogs.FORMAT_VERSION -> str(R.string.import_newer_version, label)
            ShopIdentity.mode(context) != ShopMode.OUTLET -> str(R.string.cat_err_not_outlet)
            !ShopIdentity.isValidCode(code) -> str(R.string.import_no_code, label)
            code == ShopIdentity.code(context) -> str(R.string.import_own_shop, label, code)
            madeAt <= 0L -> str(R.string.cat_err_not_catalog, label)
            file.products == null && file.customers == null && file.staff == null && file.paymentRates == null ->
                str(R.string.cat_err_empty, label)
            madeAt < lastTaken -> str(
                R.string.cat_err_old,
                com.billtill.app.util.DateFmt.full(madeAt),
                com.billtill.app.util.DateFmt.full(lastTaken)
            )
            else -> null
        }
        return if (error != null) ReadResult(null, error) else ReadResult(file, null)
    }

    /** What taking a catalog changes (or, after [apply], changed). Plain numbers; the screen words them. */
    class Report(val file: CatalogFile) {
        var hasProducts = false
        var productsNew = 0
        var productsUpdated = 0
        var productsSame = 0
        /** Matched only by name: the one match that could be two different products. */
        var productsByName = 0
        var barcodeKept = 0
        var categoriesNew = 0
        /** Switched off at the main shop and not here: not added. */
        var archivedSkipped = 0
        var stockShared = false
        var stockChanged = 0
        var hasCustomers = false
        var customersNew = 0
        var customersFilled = 0
        var hasStaff = false
        var staffNew = 0
        var staffUpdated = 0
        var staffSame = 0
        var staffSkipped: List<StaffMerge.Skipped> = emptyList()
        var hasCharges = false
        var ratesNew = 0
        var ratesChanged = 0
        var banksNew = 0

        val changesAnything: Boolean
            get() = productsNew + productsUpdated + categoriesNew + stockChanged +
                customersNew + customersFilled + staffNew + staffUpdated + ratesNew + ratesChanged + banksNew > 0
    }

    /** What [file] would change on this phone, without changing anything. */
    suspend fun preview(context: Context, repository: PosRepository, file: CatalogFile): Report =
        execute(context, repository, file, commit = false)

    /**
     * Applies [file] in ONE transaction: if anything fails, nothing at all is
     * changed. It is worked out again from the database as it is now, so a sale
     * made while the preview was open is not lost. Never deletes anything.
     */
    suspend fun apply(context: Context, repository: PosRepository, file: CatalogFile): Report =
        execute(context, repository, file, commit = true)

    private class CategoryWanted(val name: String?, val color: String?, val order: Int?)

    private suspend fun execute(context: Context, repository: PosRepository, file: CatalogFile, commit: Boolean): Report =
        withContext(Dispatchers.IO) {
            val db = repository.rawDb()
            val ownCode = ShopIdentity.code(context)
            val pinLockOn = SettingsPrefs.requireStaffPin(context)
            val report = Report(file)
            val now = System.currentTimeMillis()
            val syncNote = "Catalog ${file.shopCode.orEmpty()} ${OutletDays.dayString(file.exportedAt ?: now)}"

            // Payment charges and banks are settings, not tables: written after the database change.
            val sentRates = file.paymentRates
            val merged = sentRates?.let { list ->
                PaymentCharge.merge(PaymentCharge.decode(SettingsPrefs.paymentRates(context)), list.mapNotNull { it.toRate() })
            }
            val ownBanks = SettingsPrefs.bankNames(context)
            val ownMobiles = SettingsPrefs.mobileNames(context)
            val ownMethods = SettingsPrefs.customMethods(context)
            fun newNames(sent: List<String>?, own: List<String>) = if (sentRates == null) emptyList() else sent.orEmpty()
                .map { it.trim() }
                .filter { name -> name.isNotEmpty() && own.none { it.equals(name, ignoreCase = true) } }
                .distinctBy { it.lowercase() }
            // An older main shop lists bKash and Nagad as banks; they are mobile services here.
            val newBanks = newNames(file.banks, ownBanks + ownMobiles)
            val newMobiles = newNames(file.mobiles, ownMobiles)
            val newMethods = newNames(file.methods, ownMethods).filter { PaymentOptions.canAdd(it, ownMethods) }
            if (merged != null) {
                report.hasCharges = true
                report.ratesNew = merged.added
                report.ratesChanged = merged.changed
                report.banksNew = newBanks.size + newMobiles.size + newMethods.size
            }

            db.withTransaction {
                // ---- products, categories, stock
                val items = file.products?.filter { !it.name.isNullOrBlank() }
                if (items != null) {
                    report.hasProducts = true

                    // Categories are matched by name; a missing one is made.
                    val categoryIds = HashMap<String, Long>()
                    db.categoryDao().getAll().forEach { c ->
                        val key = textKey(c.name)
                        if (key != null && key !in categoryIds) categoryIds[key] = c.id
                    }
                    var tempId = -1L
                    val wantedCategories = file.categories.orEmpty().map { CategoryWanted(it.name, it.colorHex, it.sortOrder) } +
                        items.map { CategoryWanted(it.categoryName, null, null) }
                    for (c in wantedCategories) {
                        val key = textKey(c.name) ?: continue
                        if (key in categoryIds) continue
                        report.categoriesNew++
                        categoryIds[key] = if (commit) {
                            db.categoryDao().insert(
                                Category(name = c.name!!.trim(), colorHex = c.color ?: "#1565C0", sortOrder = c.order ?: 0)
                            )
                        } else {
                            tempId--
                        }
                    }

                    val localProducts = db.productDao().getAll()
                    val byId = localProducts.associateBy { it.id }
                    val known = localProducts.map {
                        ProductMatch.Known(it.id, it.uid, it.name, it.sku, it.barcode, it.isActive)
                    }
                    val wanted = items.map { ProductMatch.Wanted(it.uid, it.name, it.sku, it.barcode) }
                    val links = ProductMatch.link(wanted, known)
                    val conflicts = ProductMatch.barcodeConflicts(wanted, known, links)

                    // What this phone did that the main shop hasn't been told yet.
                    val stockFrom = file.stockFromDay.orEmpty()
                    val sharesStock = file.sharesStock == true && OutletDays.isValid(stockFrom)
                    report.stockShared = sharesStock
                    val pending: Map<Long, Double> = if (sharesStock) {
                        val appliedDays = HashMap<String, Long>()
                        val missedDays = HashMap<String, MutableSet<Long>>()
                        for (a in file.applied.orEmpty()) {
                            val day = a.day
                            val at = a.exportedAt
                            if (a.shopCode == ownCode && day != null && at != null) {
                                appliedDays[day] = maxOf(appliedDays[day] ?: 0L, at)
                                // Which of this phone's products the lines the main shop left out are.
                                val left = a.missed.orEmpty().map { ProductMatch.Wanted(it.uid, it.name, it.sku, it.barcode) }
                                missedDays.getOrPut(day) { HashSet() }
                                    .addAll(ProductMatch.link(left, known, claim = false).values.map { it.knownId })
                            }
                        }
                        val moves = db.stockMovementDao().getAll().map {
                            SharedStock.Move(it.productId, it.createdAt, it.changeQty, it.reason)
                        }
                        SharedStock.pendingByProduct(moves, stockFrom, appliedDays, missedDays) { OutletDays.dayString(it) }
                    } else {
                        emptyMap()
                    }

                    for ((i, item) in items.withIndex()) {
                        val link = links[i]
                        val categoryId = textKey(item.categoryName)?.let { categoryIds[it] }
                        val barcode = item.barcode?.trim()?.ifEmpty { null }
                        val sku = item.sku?.trim()?.ifEmpty { null }
                        val uid = item.uid?.trim()?.ifEmpty { null }
                        val name = item.name.orEmpty().trim()
                        val barcodeBlocked = i in conflicts
                        if (barcodeBlocked) report.barcodeKept++

                        if (link != null) {
                            val local = byId.getValue(link.knownId)
                            if (link.how == ProductMatch.How.NAME) report.productsByName++
                            val updated = local.copy(
                                uid = uid ?: local.uid,
                                name = name,
                                sku = sku ?: local.sku,
                                barcode = if (barcodeBlocked) local.barcode else (barcode ?: local.barcode),
                                categoryId = categoryId ?: local.categoryId,
                                sellPrice = item.sellPrice ?: local.sellPrice,
                                costPrice = item.costPrice ?: local.costPrice,
                                taxPercent = item.taxPercent ?: local.taxPercent,
                                trackStock = item.trackStock ?: local.trackStock,
                                lowStockThreshold = item.lowStockThreshold ?: local.lowStockThreshold,
                                isActive = item.isActive ?: local.isActive,
                                unit = item.unit?.trim()?.ifEmpty { null } ?: local.unit,
                                specJson = item.specJson ?: local.specJson,
                                nickname = item.nickname?.trim()?.ifEmpty { null } ?: local.nickname
                            )
                            var stockDelta = 0.0
                            val mainCount = item.stockQty
                            val withStock = if (sharesStock && updated.trackStock && mainCount != null) {
                                val target = SharedStock.outletCount(mainCount, pending[local.id] ?: 0.0)
                                stockDelta = target - local.stockQty
                                if (abs(stockDelta) < 0.0005) {
                                    stockDelta = 0.0
                                    updated
                                } else {
                                    report.stockChanged++
                                    updated.copy(stockQty = target)
                                }
                            } else {
                                updated
                            }
                            if (withStock == local) {
                                report.productsSame++
                            } else {
                                report.productsUpdated++
                                if (commit) {
                                    db.productDao().update(withStock)
                                    if (stockDelta != 0.0) {
                                        db.stockMovementDao().insert(
                                            StockMovement(
                                                productId = local.id,
                                                productName = withStock.name,
                                                changeQty = stockDelta,
                                                reason = SharedStock.REASON_SYNC,
                                                note = syncNote,
                                                createdAt = now
                                            )
                                        )
                                    }
                                }
                            }
                        } else {
                            // A product the main shop switched off, that this phone never had, isn't worth adding.
                            if (item.isActive == false) {
                                report.archivedSkipped++
                                continue
                            }
                            val tracked = item.trackStock ?: true
                            val mainCount = item.stockQty
                            val opening = if (sharesStock && tracked && mainCount != null) mainCount else 0.0
                            report.productsNew++
                            if (opening != 0.0) report.stockChanged++
                            if (commit) {
                                val id = db.productDao().insert(
                                    Product(
                                        name = name,
                                        sku = sku,
                                        barcode = if (barcodeBlocked) null else barcode,
                                        categoryId = categoryId,
                                        sellPrice = item.sellPrice ?: 0.0,
                                        costPrice = item.costPrice ?: 0.0,
                                        taxPercent = item.taxPercent ?: 0.0,
                                        stockQty = opening,
                                        trackStock = tracked,
                                        lowStockThreshold = item.lowStockThreshold ?: 5.0,
                                        isActive = true,
                                        unit = item.unit?.trim()?.ifEmpty { null } ?: "pcs",
                                        uid = uid ?: newProductUid(),
                                        specJson = item.specJson,
                                        nickname = item.nickname?.trim()?.ifEmpty { null }
                                    )
                                )
                                if (opening != 0.0) {
                                    db.stockMovementDao().insert(
                                        StockMovement(
                                            productId = id,
                                            productName = name,
                                            changeQty = opening,
                                            reason = SharedStock.REASON_SYNC,
                                            note = syncNote,
                                            createdAt = now
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- customers
                val customerItems = file.customers
                if (customerItems != null) {
                    report.hasCustomers = true
                    val local = db.customerDao().getAll()
                    val plan = CustomerMerge.plan(
                        customerItems.mapNotNull { c ->
                            c.name?.let { CustomerMerge.Wanted(it, c.phone, c.email, c.note) }
                        },
                        local.map { CustomerMerge.Known(it.id, it.name, it.phone, it.email, it.note) }
                    )
                    report.customersNew = plan.add.size
                    report.customersFilled = plan.fill.size
                    if (commit) {
                        db.customerDao().insertAll(
                            plan.add.map { Customer(name = it.name, phone = it.phone, email = it.email, note = it.note, createdAt = now) }
                        )
                        val byId = local.associateBy { it.id }
                        for (fill in plan.fill) {
                            val c = byId[fill.knownId] ?: continue
                            db.customerDao().update(
                                c.copy(phone = fill.phone ?: c.phone, email = fill.email ?: c.email, note = fill.note ?: c.note)
                            )
                        }
                    }
                }

                // ---- staff
                val staffItems = file.staff
                if (staffItems != null) {
                    report.hasStaff = true
                    val local = db.staffUserDao().getAll()
                    val plan = StaffMerge.plan(
                        staffItems.mapNotNull { s ->
                            val staffName = s.name
                            if (staffName.isNullOrBlank()) null else {
                                StaffMerge.Wanted(staffName, s.pin.orEmpty(), s.role ?: "CASHIER", s.isActive ?: true, s.permissions.orEmpty())
                            }
                        },
                        local.map { StaffMerge.Known(it.id, it.name, it.pin, it.role, it.isActive, it.permissions) },
                        pinLockOn
                    )
                    report.staffNew = plan.add.size
                    report.staffUpdated = plan.update.size
                    report.staffSame = plan.unchanged
                    report.staffSkipped = plan.skipped
                    if (commit) {
                        for (w in plan.add) {
                            db.staffUserDao().insert(
                                StaffUser(name = w.name, pin = w.pin, role = w.role, isActive = w.active, createdAt = now, permissions = w.permissions)
                            )
                        }
                        val byId = local.associateBy { it.id }
                        for ((id, w) in plan.update) {
                            val s = byId[id] ?: continue
                            db.staffUserDao().update(s.copy(pin = w.pin, role = w.role, isActive = w.active, permissions = w.permissions))
                        }
                        // The plan already keeps an admin; this is the last line of defence. Throwing rolls everything back.
                        if (pinLockOn && db.staffUserDao().getAll().none { it.isActiveAdmin() }) {
                            throw IllegalStateException(str(R.string.cat_no_admin_left))
                        }
                    }
                }
            }
            if (commit) {
                if (merged != null && merged.added + merged.changed > 0) {
                    SettingsPrefs.setPaymentRates(context, PaymentCharge.encode(merged.rates))
                }
                if (newBanks.isNotEmpty()) SettingsPrefs.setBankNames(context, ownBanks + newBanks)
                if (newMobiles.isNotEmpty()) SettingsPrefs.setMobileNames(context, ownMobiles + newMobiles)
                if (newMethods.isNotEmpty()) SettingsPrefs.setCustomMethods(context, ownMethods + newMethods)
                SettingsPrefs.setCatalogImportedAt(context, file.exportedAt ?: now)
            }
            report
        }
}

/**
 * The main shop's side of the shared stock: adds what an outlet's day file says
 * it sold, took back, restocked or corrected to the main shop's count, once.
 */
object StockSync {
    class Result(
        /**
         * Every stored outlet file from the first sharing day whose stock lines
         * were read, with when it was made and which lines were left out: what a
         * catalog's `applied` lists.
         */
        val applied: List<CatalogApplied>,
        /** How many (file, product) counts were changed. */
        val changed: Int,
        /** Movement lines that matched no product on this phone. */
        val unlinked: Int
    )

    /** Only what counting needs: all the files whole can be more than the phone's memory. */
    private class Stored(val code: String, val day: String, val exportedAt: Long?, val movements: List<OutletMovement>?)

    /**
     * Applies every stored outlet file from [from] on. Safe to run again and
     * again: each (shop, day, product) keeps an "Outlet" entry in the stock
     * history, and only the part not yet added is added, so a file that was
     * re-sent with more in it adds just the difference.
     */
    suspend fun applyStored(context: Context, repository: PosRepository, from: String): Result =
        withContext(Dispatchers.IO) {
            val stored = OutletStore.shops(context).flatMap { code ->
                OutletStore.days(context, code).filter { it >= from }.mapNotNull { day ->
                    OutletStore.load(context, code, day)?.let { Stored(code, day, it.exportedAt, it.movements) }
                }
            }
            val db = repository.rawDb()
            var changed = 0
            var unlinked = 0
            val applied = mutableListOf<CatalogApplied>()
            db.withTransaction {
                val products = db.productDao().getAll()
                val byId = products.associateBy { it.id }
                val known = products.map { ProductMatch.Known(it.id, it.uid, it.name, it.sku, it.barcode, it.isActive) }
                val counted = products.filter { it.trackStock }.map { it.id }.toSet()

                // What each (shop and day, product) has had added so far.
                val added = HashMap<String, Double>()
                for (m in db.stockMovementDao().getByReason(SharedStock.REASON_OUTLET)) {
                    val key = "${m.note.orEmpty()}|${m.productId}"
                    added[key] = (added[key] ?: 0.0) + m.changeQty
                }

                val now = System.currentTimeMillis()
                for (s in stored) {
                    // A file with no movements at all (an older app's) adds nothing, so it isn't "applied".
                    val lines = s.movements ?: continue
                    val note = SharedStock.outletNote(s.code, s.day)
                    // Lines don't claim a product: two lines for one product add up.
                    val links = ProductMatch.link(
                        lines.map { ProductMatch.Wanted(it.uid, it.name, it.sku, it.barcode) },
                        known,
                        claim = false
                    )
                    val missed = SharedStock.missedLines(
                        lines.map { it.net },
                        lines.indices.map { links[it]?.knownId },
                        counted
                    ).map { lines[it] }.map { CatalogMissed(it.uid, it.name, it.sku, it.barcode) }
                    applied += CatalogApplied(
                        shopCode = s.code,
                        day = s.day,
                        exportedAt = s.exportedAt ?: 0L,
                        missed = missed.ifEmpty { null }
                    )
                    val net = LinkedHashMap<Long, Double>()
                    for ((i, line) in lines.withIndex()) {
                        val link = links[i]
                        if (link == null) {
                            unlinked++
                        } else {
                            net[link.knownId] = (net[link.knownId] ?: 0.0) + (line.net?.takeIf { it.isFinite() } ?: 0.0)
                        }
                    }
                    for ((productId, total) in net) {
                        val product = byId[productId] ?: continue
                        if (!product.trackStock) continue
                        val key = "$note|$productId"
                        val delta = SharedStock.delta(total, added[key] ?: 0.0)
                        if (delta == 0.0) continue
                        db.productDao().adjustStock(productId, delta)
                        db.stockMovementDao().insert(
                            StockMovement(
                                productId = productId,
                                productName = product.name,
                                changeQty = delta,
                                reason = SharedStock.REASON_OUTLET,
                                note = note,
                                createdAt = now
                            )
                        )
                        added[key] = (added[key] ?: 0.0) + delta
                        changed++
                    }
                }
            }
            Result(
                applied = applied,
                changed = changed,
                unlinked = unlinked
            )
        }
}
