package com.billtill.app.data

import androidx.annotation.StringRes
import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.google.gson.JsonParseException
import com.billtill.app.data.entity.*
import com.billtill.app.data.outlets.OutletStore
import com.billtill.app.data.repository.PosRepository
import com.billtill.app.util.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import net.lingala.zip4j.exception.ZipException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.NumberFormat
import java.util.Locale

/**
 * Saves and restores a backup of the whole shop as ONE .zip file the owner
 * creates and moves themselves — this is the only "sync" the app has, and
 * nothing is ever uploaded. The zip holds:
 *
 *  - `billtill-backup.json`: every database table, plus the app's settings
 *  - `files/product_images/…` and `files/business_logo/…`: the photo files
 *    themselves, so pictures come back on a new phone (the database only
 *    stores a path to each photo, which is useless without the file)
 *
 * Older backups were a bare .json file with just the tables. Those still
 * restore exactly as before.
 */
class BackupManager(private val repository: PosRepository) {

    /**
     * The parts a backup can hold. Each one is self-contained (tables
     * linked by a foreign key are always in the same part), so restoring a
     * file that holds only some parts can safely leave the rest alone.
     */
    enum class BackupPart(@StringRes private val labelRes: Int, @StringRes private val detailRes: Int) {
        SALES(R.string.part_sales, R.string.part_sales_detail),
        PRODUCTS(R.string.part_products, R.string.part_products_detail),
        PHOTOS(R.string.part_photos, R.string.part_photos_detail),
        CUSTOMERS(R.string.customers, R.string.part_customers_detail),
        EXPENSES(R.string.expenses, R.string.part_expenses_detail),
        HELD_ORDERS(R.string.held_orders, R.string.part_held_detail),
        QUOTATIONS(R.string.quotations, R.string.part_quotations_detail),
        ADVANCE_ORDERS(R.string.part_advance, R.string.part_advance_detail),
        PAYABLES(R.string.part_payables, R.string.part_payables_detail),
        BORROWED_ITEMS(R.string.part_borrowed_items, R.string.part_borrowed_items_detail),
        MONEY_IN(R.string.part_money_in, R.string.part_money_in_detail),
        STAFF(R.string.staff_accounts, R.string.part_staff_detail),
        OUTLET_FILES(R.string.part_outlet_files, R.string.part_outlet_files_detail),
        SETTINGS(R.string.nav_settings, R.string.part_settings_detail);

        val label: String get() = str(labelRes)
        val detail: String get() = str(detailRes)
    }

    /**
     * The JSON inside a backup. Field names match the older .json backups,
     * so those still load. Every field is nullable on purpose: Gson ignores
     * Kotlin defaults, so anything an older file lacks arrives as null and
     * is handled here instead of crashing the restore.
     */
    data class BackupFile(
        val formatVersion: Int? = null,
        val exportedAt: Long? = null,
        /** Names of the [BackupPart]s in this file. Null in older files, which always held every table. */
        val parts: List<String>? = null,
        val categories: List<Category>? = null,
        val products: List<Product>? = null,
        val sales: List<Sale>? = null,
        val saleItems: List<SaleItem>? = null,
        val expenses: List<Expense>? = null,
        val expenseCategories: List<ExpenseCategory>? = null,
        val stockMovements: List<StockMovement>? = null,
        val customers: List<Customer>? = null,
        val heldOrders: List<HeldOrder>? = null,
        val refunds: List<Refund>? = null,
        val refundItems: List<RefundItem>? = null,
        /** Payments received later against due bills. Null in files made before v7, which had none. */
        val duePayments: List<DuePayment>? = null,
        val staff: List<StaffUser>? = null,
        val quotations: List<Quotation>? = null,
        val payables: List<Payable>? = null,
        val advanceOrders: List<AdvanceOrder>? = null,
        val settings: List<SettingValue>? = null,
        val files: List<SavedFile>? = null,
        /** Names inside the zip of the outlet day files (see OutletStore). Null in files made before outlets existed. */
        val outletFiles: List<String>? = null,
        /** Both null in files made before v9, which had neither. */
        val moneyIn: List<MoneyIn>? = null,
        val borrowedItems: List<BorrowedItem>? = null,
        /** Null in files made before v21, which had no offers. Part of the products. */
        val offers: List<Offer>? = null
    )

    /** One stored setting, with its type spelled out so it's restored as the same type. */
    data class SettingValue(
        val key: String? = null,
        val type: String? = null,
        val value: String? = null,
        val values: List<String>? = null
    )

    /** A photo in the zip: the path it had on the phone it came from, and its name inside the zip. */
    data class SavedFile(val originalPath: String? = null, val entry: String? = null)

    /** What a backup file holds, shown to the owner before anything is replaced. */
    class Preview(
        val exportedAt: Long?,
        val isOldFormat: Boolean,
        val parts: Set<BackupPart>,
        val lines: List<String>
    )

    /** The backup has a password: none was given, or ([wrong]) the one given doesn't open it. */
    class PasswordException(val wrong: Boolean) : Exception()

    /** A problem worth showing the owner as-is. */
    class BackupException(message: String) : Exception(message)

    private class PhotoSource(val originalPath: String, val file: File, val entry: String)

    private val gson = BackupJson.create()

    private val busyLabel = MutableStateFlow<Int?>(null)

    /**
     * The text (a string resource) for a save or restore in progress, else null.
     * Kept here, not on the screen: the screen is rebuilt when the phone is
     * turned, and the work carries on.
     */
    val busy: StateFlow<Int?> get() = busyLabel

    // ---------------------------------------------------------------- export

    /**
     * Writes a backup of [parts] to [uri] and returns one line per part
     * saying what went in (e.g. "Sales & bills: 1,204 bills, 3 refunds").
     * Runs to the end even if the screen is left half-way, so it never
     * leaves a half-written file behind; if it fails, the file is deleted.
     */
    suspend fun exportTo(
        context: Context, uri: Uri, parts: Set<BackupPart>, password: String? = null
    ): List<String> =
        withContext(NonCancellable + Dispatchers.IO) {
            busyLabel.value = R.string.saving_backup
            // Read before saving: a failed export deletes the file.
            val fileName = BackupHistory.displayName(context, uri)
            try {
                val data = collect(context, parts)
                val photos = if (BackupPart.PHOTOS in parts) photoSources(context, data) else emptyList()
                val outletEntries = if (BackupPart.OUTLET_FILES in parts) OutletStore.entries(context) else emptyList()
                val withFiles = data.copy(
                    files = if (BackupPart.PHOTOS in parts) {
                        photos.map { SavedFile(it.originalPath, it.entry) }
                    } else null,
                    outletFiles = if (BackupPart.OUTLET_FILES in parts) outletEntries.map { it.first } else null
                )
                writeZip(context, uri, withFiles, photos, outletEntries, password)
                val lines = describe(withFiles, parts) +
                    listOfNotNull(if (password.isNullOrEmpty()) null else str(R.string.backup_has_password))
                // Logged here, not by the screen: a screen turned meanwhile is gone
                // by now, and would have logged a finished backup as failed.
                BackupHistory.add(
                    context,
                    BackupHistory.Entry(
                        kind = BackupHistory.EXPORT, at = System.currentTimeMillis(),
                        fileName = fileName, success = true, lines = lines
                    )
                )
                lines
            } catch (e: Exception) {
                // Don't leave a broken file behind that looks like a good backup.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                BackupHistory.add(
                    context,
                    BackupHistory.Entry(
                        kind = BackupHistory.EXPORT, at = System.currentTimeMillis(),
                        fileName = fileName, success = false, error = e.message ?: e.javaClass.simpleName
                    )
                )
                throw e
            } finally {
                busyLabel.value = null
            }
        }

    private suspend fun collect(context: Context, parts: Set<BackupPart>): BackupFile {
        val db = repository.rawDb()
        fun has(part: BackupPart) = part in parts
        // One read transaction, so e.g. a sale can't be caught without its items.
        val data = db.withTransaction {
            BackupFile(
                formatVersion = FORMAT_VERSION,
                exportedAt = System.currentTimeMillis(),
                parts = BackupPart.entries.filter { has(it) }.map { it.name },
                categories = if (has(BackupPart.PRODUCTS)) db.categoryDao().getAll() else null,
                products = if (has(BackupPart.PRODUCTS)) db.productDao().getAll() else null,
                stockMovements = if (has(BackupPart.PRODUCTS)) db.stockMovementDao().getAll() else null,
                sales = if (has(BackupPart.SALES)) db.saleDao().getAll() else null,
                saleItems = if (has(BackupPart.SALES)) db.saleItemDao().getAll() else null,
                refunds = if (has(BackupPart.SALES)) db.refundDao().getAll() else null,
                refundItems = if (has(BackupPart.SALES)) db.refundItemDao().getAll() else null,
                duePayments = if (has(BackupPart.SALES)) db.duePaymentDao().getAll() else null,
                customers = if (has(BackupPart.CUSTOMERS)) db.customerDao().getAll() else null,
                expenses = if (has(BackupPart.EXPENSES)) db.expenseDao().getAll() else null,
                expenseCategories = if (has(BackupPart.EXPENSES)) db.expenseCategoryDao().getAll() else null,
                heldOrders = if (has(BackupPart.HELD_ORDERS)) db.heldOrderDao().getAll() else null,
                quotations = if (has(BackupPart.QUOTATIONS)) db.quotationDao().getAll() else null,
                advanceOrders = if (has(BackupPart.ADVANCE_ORDERS)) db.advanceOrderDao().getAll() else null,
                payables = if (has(BackupPart.PAYABLES)) db.payableDao().getAll() else null,
                staff = if (has(BackupPart.STAFF)) db.staffUserDao().getAll() else null,
                moneyIn = if (has(BackupPart.MONEY_IN)) db.moneyInDao().getAll() else null,
                borrowedItems = if (has(BackupPart.BORROWED_ITEMS)) db.borrowedItemDao().getAll() else null,
                offers = if (has(BackupPart.PRODUCTS)) db.offerDao().getAll() else null
            )
        }
        return data.copy(
            settings = if (has(BackupPart.SETTINGS)) encodeSettings(SettingsPrefs.allValues(context)) else null
        )
    }

    /** Every product photo and the shop logo that exists on disk, with its name inside the zip. */
    private suspend fun photoSources(context: Context, data: BackupFile): List<PhotoSource> {
        val products = data.products ?: repository.allProducts()
        val paths = products.mapNotNull { it.imageUri } + listOfNotNull(SettingsPrefs.businessLogoPath(context))
        val filesDir = context.filesDir.canonicalFile
        return paths.filter { it.isNotBlank() }.distinct().mapNotNull { path ->
            val file = File(path)
            if (!file.isFile || !file.canRead()) return@mapNotNull null
            val relative = file.canonicalFile.relativeToOrNull(filesDir)?.invariantSeparatorsPath
                ?: return@mapNotNull null
            val entry = "files/$relative"
            if (PHOTO_ENTRY.matches(entry)) PhotoSource(path, file, entry) else null
        }.distinctBy { it.entry }
    }

    private fun writeZip(
        context: Context,
        uri: Uri,
        data: BackupFile,
        photos: List<PhotoSource>,
        outletEntries: List<Pair<String, File>>,
        password: String?
    ) {
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw BackupException(str(R.string.cant_open_save_location))
        out.use { raw ->
            BackupZip.Writer(BufferedOutputStream(raw), password).use { zip ->
                // The data goes first, so a restore can show what's in the
                // file without reading through every photo.
                zip.entry(JSON_ENTRY) { stream ->
                    val writer = OutputStreamWriter(stream, Charsets.UTF_8)
                    gson.toJson(data, writer)
                    writer.flush()
                }
                for (photo in photos) {
                    photo.file.inputStream().use { input -> zip.entry(photo.entry) { input.copyTo(it) } }
                }
                for ((entry, file) in outletEntries) {
                    file.inputStream().use { input -> zip.entry(entry) { input.copyTo(it) } }
                }
            }
        }
    }

    // --------------------------------------------------------------- restore

    /** Reads [uri] and says what it holds, without changing anything. */
    suspend fun preview(context: Context, uri: Uri, password: String? = null): Preview = withContext(Dispatchers.IO) {
        val data = readBackup(context, uri, stageInto = null, password = password)
        val parts = partsIn(data)
        Preview(
            exportedAt = data.exportedAt,
            isOldFormat = data.parts == null,
            parts = parts,
            lines = describe(data, parts)
        )
    }

    /**
     * Restores [uri]. Each part in the file replaces that part on this
     * phone; parts not in the file are left alone. Returns lines saying
     * what was restored, plus any notes worth showing.
     *
     * Throws (with nothing in the database changed) if the file can't be
     * read or its data doesn't fit. Runs to the end even if the screen is
     * left half-way.
     */
    suspend fun restoreFrom(context: Context, uri: Uri, password: String? = null): List<String> =
        withContext(NonCancellable + Dispatchers.IO) {
            busyLabel.value = R.string.restoring
            val fileName = BackupHistory.displayName(context, uri)
            var madeAt: Long? = null
            val staging = File(context.cacheDir, "restore-${System.currentTimeMillis()}")
            try {
                staging.mkdirs()
                val data = readBackup(context, uri, stageInto = staging, password = password)
                madeAt = data.exportedAt
                val parts = partsIn(data)
                val notes = mutableListOf<String>()

                // 1. Photo files into place. Path on the old phone -> path on this one.
                val newPaths = HashMap<String, String>()
                if (BackupPart.PHOTOS in parts) {
                    val listed = data.files.orEmpty()
                    for (saved in listed) {
                        val entry = saved.entry ?: continue
                        val original = saved.originalPath ?: continue
                        if (!PHOTO_ENTRY.matches(entry)) continue
                        val staged = File(staging, entry)
                        if (!staged.isFile) continue
                        val target = File(context.filesDir, entry.removePrefix("files/"))
                        target.parentFile?.mkdirs()
                        if (!staged.renameTo(target)) staged.copyTo(target, overwrite = true)
                        newPaths[original] = target.absolutePath
                    }
                    val missing = listed.size - newPaths.size
                    if (missing > 0) notes += str(R.string.missing_photos, missing)
                }

                // 2. Database, in one transaction: all of it lands or none of it does.
                fun <T> pick(part: BackupPart, list: List<T>?): List<T>? =
                    if (part in parts) list.orEmpty() else null
                val products = pick(BackupPart.PRODUCTS, data.products)?.map { product ->
                    val moved = product.imageUri?.let { newPaths[it] }
                    if (moved != null) product.copy(imageUri = moved) else product
                }
                repository.replaceTables(
                    categories = pick(BackupPart.PRODUCTS, data.categories),
                    products = products,
                    stockMovements = pick(BackupPart.PRODUCTS, data.stockMovements),
                    sales = pick(BackupPart.SALES, data.sales),
                    saleItems = pick(BackupPart.SALES, data.saleItems),
                    refunds = pick(BackupPart.SALES, data.refunds),
                    refundItems = pick(BackupPart.SALES, data.refundItems),
                    duePayments = pick(BackupPart.SALES, data.duePayments),
                    customers = pick(BackupPart.CUSTOMERS, data.customers),
                    expenses = pick(BackupPart.EXPENSES, data.expenses),
                    expenseCategories = pick(BackupPart.EXPENSES, data.expenseCategories),
                    heldOrders = pick(BackupPart.HELD_ORDERS, data.heldOrders),
                    quotations = pick(BackupPart.QUOTATIONS, data.quotations),
                    advanceOrders = pick(BackupPart.ADVANCE_ORDERS, data.advanceOrders),
                    payables = pick(BackupPart.PAYABLES, data.payables),
                    staff = pick(BackupPart.STAFF, data.staff),
                    moneyIn = pick(BackupPart.MONEY_IN, data.moneyIn),
                    borrowedItems = pick(BackupPart.BORROWED_ITEMS, data.borrowedItems),
                    // Not through pick: a file from before offers has no list at all, and
                    // that must leave this phone's offers alone, not empty them.
                    offers = data.offers.takeIf { BackupPart.PRODUCTS in parts }
                )

                // 3. Settings. The database is already restored by now, so a
                // problem here becomes a note rather than a failed restore.
                try {
                    if (BackupPart.SETTINGS in parts) restoreSettings(context, data, newPaths)
                    guardPinLock(context)?.let { notes += it }
                    withContext(Dispatchers.Main) {
                        Money.symbol = SettingsPrefs.currencySymbol(context)
                        SettingsPrefs.loadTheme(context)
                    }
                } catch (e: Exception) {
                    notes += str(R.string.settings_not_restored, e.message ?: e.javaClass.simpleName)
                }

                // 4. Outlet day files: plain files, so after the database. A
                // problem here becomes a note; the shop's own data is already in.
                if (BackupPart.OUTLET_FILES in parts) {
                    try {
                        val listed = data.outletFiles.orEmpty()
                        val restored = OutletStore.replaceAll(context, staging, listed)
                        if (restored < 0) {
                            notes += str(R.string.outlet_files_all_missing, listed.size)
                        } else if (restored < listed.size) {
                            notes += str(R.string.outlet_files_missing, listed.size - restored)
                        }
                    } catch (e: Exception) {
                        notes += str(R.string.outlet_files_not_restored, e.message ?: e.javaClass.simpleName)
                    }
                }

                val lines = describe(data, parts) + notes
                BackupHistory.add(
                    context,
                    BackupHistory.Entry(
                        kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                        fileName = fileName, success = true, lines = lines, backupMadeAt = madeAt
                    )
                )
                lines
            } catch (e: Exception) {
                BackupHistory.add(
                    context,
                    BackupHistory.Entry(
                        kind = BackupHistory.IMPORT, at = System.currentTimeMillis(),
                        fileName = fileName, success = false,
                        error = str(R.string.restore_failed_log) + (e.message ?: e.javaClass.simpleName),
                        backupMadeAt = madeAt
                    )
                )
                throw e
            } finally {
                staging.deleteRecursively()
                busyLabel.value = null
            }
        }

    private fun restoreSettings(context: Context, data: BackupFile, newPaths: Map<String, String>) {
        val logoBefore = SettingsPrefs.businessLogoPath(context)
        val recoveryBefore = SettingsPrefs.recoveryCodeHash(context)
        val shopBefore = ShopIdentity.mode(context) to
            Pair(ShopIdentity.code(context), ShopIdentity.name(context))
        val syncBefore = SettingsPrefs.stockShareFrom(context) to SettingsPrefs.catalogImportedAt(context)
        SettingsPrefs.replaceAll(context, decodeSettings(data.settings.orEmpty()))
        // Where this phone is in the main shop <-> outlet stock sharing belongs
        // to the phone too: a restored older value would make the main shop
        // stop applying outlet files, or an outlet take an old catalog again.
        if (syncBefore.first != null) SettingsPrefs.setStockShareFrom(context, syncBefore.first)
        if (syncBefore.second > 0L) SettingsPrefs.setCatalogImportedAt(context, syncBefore.second)
        // Which shop this phone is belongs to the phone, like the recovery
        // code: restoring another shop's backup must not turn an outlet into
        // the main shop. A phone that isn't set up yet takes the backup's.
        if (shopBefore.first != ShopMode.SINGLE) {
            ShopIdentity.save(context, shopBefore.first, shopBefore.second.first, shopBefore.second.second)
        }
        // The admin-PIN recovery code on paper is the one made on this phone
        // most recently. Keep it, so restoring an older backup doesn't quietly
        // swap in a code nobody has any more. A phone with no code yet (a new
        // install) takes the backup's, so that code still works after a move.
        if (recoveryBefore != null) SettingsPrefs.setRecoveryCodeHash(context, recoveryBefore)
        val logo = SettingsPrefs.businessLogoPath(context)
        SettingsPrefs.setBusinessLogoPath(
            context,
            when {
                logo.isNullOrBlank() -> null
                newPaths[logo] != null -> newPaths[logo]
                File(logo).isFile -> logo
                // The logo file isn't in this backup or on this phone: keep this phone's logo.
                else -> logoBefore
            }
        )
    }

    /**
     * With the PIN lock on, only an admin can reach Settings — including
     * this restore screen. If a restore leaves the lock on without any
     * active admin, the owner would be locked out for good, so switch it off.
     */
    private suspend fun guardPinLock(context: Context): String? {
        if (!SettingsPrefs.requireStaffPin(context)) return null
        val hasAdmin = repository.allStaff().any { it.isActiveAdmin() }
        if (hasAdmin) return null
        SettingsPrefs.setRequireStaffPin(context, false)
        return str(R.string.pin_lock_switched_off)
    }

    private fun readBackup(context: Context, uri: Uri, stageInto: File?, password: String?): BackupFile {
        val data = try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw BackupException(str(R.string.cant_open_file))
            BufferedInputStream(input).use { stream ->
                val head = peek(stream)
                when {
                    !BackupZip.isZip(head) -> parseJson(stream)
                    !BackupZip.isEncrypted(head) -> readZip(stream, stageInto, password = null)
                    password.isNullOrEmpty() -> throw PasswordException(wrong = false)
                    else -> readZip(stream, stageInto, password)
                }
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) throw PasswordException(wrong = true)
            throw BackupException(str(R.string.cant_read_file, e.message ?: e.javaClass.simpleName))
        } catch (e: IOException) {
            throw BackupException(str(R.string.cant_read_file, e.message ?: e.javaClass.simpleName))
        }
        // A new backup lists its parts; an older one always had these two tables.
        if (data == null || (data.parts == null && (data.products == null || data.sales == null))) {
            throw BackupException(NOT_A_BACKUP)
        }
        return data
    }

    private fun readZip(stream: InputStream, stageInto: File?, password: String?): BackupFile? {
        var data: BackupFile? = null
        // Not closed here: the caller's use {} closes the underlying stream.
        BackupZip.read(stream, password) { name, content ->
            when {
                name == JSON_ENTRY || name == OLD_JSON_ENTRY -> data = parseJson(content)
                stageInto != null && (PHOTO_ENTRY.matches(name) || OutletStore.ENTRY.matches(name)) -> {
                    val target = File(stageInto, name)
                    target.parentFile?.mkdirs()
                    target.outputStream().use { content.copyTo(it) }
                }
                // Anything else in the zip is ignored.
            }
            // A preview needs only the data.
            stageInto != null || data == null
        }
        return data
    }

    /** Parses backup JSON from [input] without closing it. */
    private fun parseJson(input: InputStream): BackupFile? = try {
        gson.fromJson(InputStreamReader(input, Charsets.UTF_8), BackupFile::class.java)
    } catch (e: JsonParseException) {
        throw BackupException(NOT_A_BACKUP)
    } catch (e: IllegalStateException) {
        throw BackupException(NOT_A_BACKUP)
    }

    /** The first bytes of [stream], which stays at its start. */
    private fun peek(stream: BufferedInputStream): ByteArray {
        stream.mark(BackupZip.HEAD_SIZE)
        val head = ByteArray(BackupZip.HEAD_SIZE)
        var read = 0
        while (read < head.size) {
            val n = stream.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        stream.reset()
        return head.copyOf(read)
    }

    private fun partsIn(data: BackupFile): Set<BackupPart> =
        data.parts?.mapNotNull { name -> BackupPart.entries.firstOrNull { it.name == name } }?.toSet()
            ?: oldFormatPartsIn(data)

    /**
     * A file that doesn't list its parts is from before they were listed. The
     * ones saved from 6 to 9 December let the owner leave parts out, and wrote
     * those as empty lists, which look the same as a part that really was
     * empty. Replacing with nothing would wipe what is on this phone, so a
     * part the file holds no records of is left alone.
     */
    private fun oldFormatPartsIn(data: BackupFile): Set<BackupPart> {
        fun any(vararg lists: List<*>?) = lists.any { !it.isNullOrEmpty() }
        val held = OLD_FORMAT_PARTS.filter { part ->
            when (part) {
                BackupPart.SALES -> any(data.sales, data.saleItems, data.refunds, data.refundItems, data.duePayments)
                BackupPart.PRODUCTS -> any(data.categories, data.products, data.stockMovements)
                BackupPart.CUSTOMERS -> any(data.customers)
                BackupPart.EXPENSES -> any(data.expenses, data.expenseCategories)
                BackupPart.HELD_ORDERS -> any(data.heldOrders)
                BackupPart.QUOTATIONS -> any(data.quotations)
                BackupPart.ADVANCE_ORDERS -> any(data.advanceOrders)
                BackupPart.PAYABLES -> any(data.payables)
                BackupPart.STAFF -> any(data.staff)
                else -> false
            }
        }.toSet()
        // A file with nothing in it at all is an empty shop's backup: restore it as before.
        return held.ifEmpty { OLD_FORMAT_PARTS }
    }

    // --------------------------------------------------------------- helpers

    /** One human-readable line per part, e.g. "Customers: 85". */
    private fun describe(data: BackupFile, parts: Set<BackupPart>): List<String> {
        fun n(list: List<*>?) = NumberFormat.getIntegerInstance(Locale.US).format(list.orEmpty().size)
        return BackupPart.entries.filter { it in parts }.map { part ->
            val count = when (part) {
                BackupPart.SALES -> str(R.string.backup_count_sales, n(data.sales), n(data.refunds), n(data.duePayments))
                BackupPart.PRODUCTS -> str(R.string.backup_count_products, n(data.products), n(data.categories))
                BackupPart.PHOTOS -> str(R.string.backup_count_pictures, n(data.files))
                BackupPart.CUSTOMERS -> n(data.customers)
                BackupPart.EXPENSES -> n(data.expenses)
                BackupPart.HELD_ORDERS -> n(data.heldOrders)
                BackupPart.QUOTATIONS -> n(data.quotations)
                BackupPart.ADVANCE_ORDERS -> n(data.advanceOrders)
                BackupPart.PAYABLES -> n(data.payables)
                BackupPart.BORROWED_ITEMS -> n(data.borrowedItems)
                BackupPart.MONEY_IN -> n(data.moneyIn)
                BackupPart.STAFF -> n(data.staff)
                BackupPart.OUTLET_FILES -> n(data.outletFiles)
                BackupPart.SETTINGS -> str(R.string.backup_count_settings)
            }
            "${part.label}: $count"
        }
    }

    private fun encodeSettings(all: Map<String, *>): List<SettingValue> = all.mapNotNull { (key, value) ->
        when (value) {
            is String -> SettingValue(key, "string", value)
            is Boolean -> SettingValue(key, "boolean", value.toString())
            is Int -> SettingValue(key, "int", value.toString())
            is Long -> SettingValue(key, "long", value.toString())
            is Float -> SettingValue(key, "float", value.toString())
            is Set<*> -> SettingValue(key, "stringset", values = value.filterIsInstance<String>())
            else -> null
        }
    }

    private fun decodeSettings(list: List<SettingValue>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (setting in list) {
            val key = setting.key ?: continue
            val value: Any = when (setting.type) {
                "string" -> setting.value
                "boolean" -> setting.value?.toBooleanStrictOrNull()
                "int" -> setting.value?.toIntOrNull()
                "long" -> setting.value?.toLongOrNull()
                "float" -> setting.value?.toFloatOrNull()
                "stringset" -> setting.values?.filterNotNull()?.toSet()
                else -> null
            } ?: continue
            out[key] = value
        }
        return out
    }

    companion object {
        /**
         * 11 = products carry a permanent id (uid).
         * 10 = voided bills record when, why and by whom.
         * 9 = returns record the cost of what was put back into stock.
         * 8 = returns record the extra charges given back.
         * 7 = adds money in and borrowed items. 6 = adds due payments (and
         * held orders' customerId). 5 = zip with photos and settings. 4 and below = the older bare .json files.
         * Any of them restores: a field a file lacks arrives as null.
         */
        const val FORMAT_VERSION = 11
        private const val JSON_ENTRY = "billtill-backup.json"
        /** What backups made before the rename to Bill Till call the same file. */
        private const val OLD_JSON_ENTRY = "openpos-backup.json"

        /** Only these paths are ever written from a zip, so a crafted file can't touch anything else. */
        private val PHOTO_ENTRY = Regex("^files/(product_images|business_logo)/[A-Za-z0-9_-][A-Za-z0-9._-]*$")

        private val NOT_A_BACKUP: String get() = str(R.string.not_a_backup)

        /**
         * Older .json backups held every table of their time, but no settings and
         * no photo files. Parts added since must stay out of this set, or
         * restoring such a file would empty them.
         */
        private val OLD_FORMAT_PARTS =
            BackupPart.entries.toSet() - BackupPart.PHOTOS - BackupPart.SETTINGS - BackupPart.OUTLET_FILES -
                BackupPart.BORROWED_ITEMS - BackupPart.MONEY_IN
    }
}
