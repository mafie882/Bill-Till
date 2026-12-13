package com.openpos.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import com.openpos.app.data.entity.*
import com.openpos.app.data.outlets.OutletStore
import com.openpos.app.data.repository.PosRepository
import com.openpos.app.ui.theme.ThemeState
import com.openpos.app.util.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.NumberFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saves and restores a backup of the whole shop as ONE .zip file the owner
 * creates and moves themselves — this is the only "sync" the app has, and
 * nothing is ever uploaded. The zip holds:
 *
 *  - `openpos-backup.json`: every database table, plus the app's settings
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
    enum class BackupPart(val label: String, val detail: String) {
        SALES("Sales & bills", "Every bill with its items, refunds and due payments received, incl. credit/due, bank transfer and round-off details"),
        PRODUCTS("Products & stock", "Products, categories, units, prices and the stock history"),
        PHOTOS("Product photos & shop logo", "The picture files themselves, so they come back on a new phone"),
        CUSTOMERS("Customers", "Names, phone numbers, emails and notes"),
        EXPENSES("Expenses", "Expenses and your expense categories"),
        HELD_ORDERS("Held orders", "Carts parked to finish later"),
        QUOTATIONS("Quotations", "Saved price quotes"),
        ADVANCE_ORDERS("Advance orders", "Deposits taken for stock that isn't in yet"),
        PAYABLES("Borrowed money (we owe others)", "Money owed to suppliers, landlords or other shops"),
        BORROWED_ITEMS("Items borrowed from outside", "Items taken from other shops, and what is paid or still owed"),
        MONEY_IN("Money in (without a bill)", "Money received that no bill or sale covers"),
        STAFF("Staff accounts", "Names, PINs, roles and cashier permissions"),
        OUTLET_FILES("Outlet day files", "The end-of-day files received from the outlets (main shop only)"),
        SETTINGS("Settings", "Currency, business details, bank list, bill layout, printer, theme and PIN lock")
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
        val borrowedItems: List<BorrowedItem>? = null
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

    /** A problem worth showing the owner as-is. */
    class BackupException(message: String) : Exception(message)

    private class PhotoSource(val originalPath: String, val file: File, val entry: String)

    private val gson = GsonBuilder().setPrettyPrinting().create()

    // ---------------------------------------------------------------- export

    /**
     * Writes a backup of [parts] to [uri] and returns one line per part
     * saying what went in (e.g. "Sales & bills: 1,204 bills, 3 refunds").
     * Runs to the end even if the screen is left half-way, so it never
     * leaves a half-written file behind; if it fails, the file is deleted.
     */
    suspend fun exportTo(context: Context, uri: Uri, parts: Set<BackupPart>): List<String> =
        withContext(NonCancellable + Dispatchers.IO) {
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
                writeZip(context, uri, withFiles, photos, outletEntries)
                describe(withFiles, parts)
            } catch (e: Exception) {
                // Don't leave a broken file behind that looks like a good backup.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                throw e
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
                borrowedItems = if (has(BackupPart.BORROWED_ITEMS)) db.borrowedItemDao().getAll() else null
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
        outletEntries: List<Pair<String, File>>
    ) {
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw BackupException("Couldn't open that location to save the backup.")
        out.use { raw ->
            ZipOutputStream(BufferedOutputStream(raw)).use { zip ->
                // The data goes first, so a restore can show what's in the
                // file without reading through every photo.
                zip.putNextEntry(ZipEntry(JSON_ENTRY))
                val writer = OutputStreamWriter(zip, Charsets.UTF_8)
                gson.toJson(data, writer)
                writer.flush()
                zip.closeEntry()
                for (photo in photos) {
                    photo.file.inputStream().use { input ->
                        zip.putNextEntry(ZipEntry(photo.entry))
                        input.copyTo(zip)
                        zip.closeEntry()
                    }
                }
                for ((entry, file) in outletEntries) {
                    file.inputStream().use { input ->
                        zip.putNextEntry(ZipEntry(entry))
                        input.copyTo(zip)
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    // --------------------------------------------------------------- restore

    /** Reads [uri] and says what it holds, without changing anything. */
    suspend fun preview(context: Context, uri: Uri): Preview = withContext(Dispatchers.IO) {
        val data = readBackup(context, uri, stageInto = null)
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
    suspend fun restoreFrom(context: Context, uri: Uri): List<String> =
        withContext(NonCancellable + Dispatchers.IO) {
            val staging = File(context.cacheDir, "restore-${System.currentTimeMillis()}")
            try {
                staging.mkdirs()
                val data = readBackup(context, uri, stageInto = staging)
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
                    if (missing > 0) notes += "$missing photo file(s) listed in the backup were missing from it."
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
                    borrowedItems = pick(BackupPart.BORROWED_ITEMS, data.borrowedItems)
                )

                // 3. Settings. The database is already restored by now, so a
                // problem here becomes a note rather than a failed restore.
                try {
                    if (BackupPart.SETTINGS in parts) restoreSettings(context, data, newPaths)
                    guardPinLock(context)?.let { notes += it }
                    withContext(Dispatchers.Main) {
                        Money.symbol = SettingsPrefs.currencySymbol(context)
                        ThemeState.mode = SettingsPrefs.themeMode(context)
                        ThemeState.preset = SettingsPrefs.accentPreset(context)
                    }
                } catch (e: Exception) {
                    notes += "Settings couldn't be restored (${e.message ?: e.javaClass.simpleName}). Everything else was."
                }

                // 4. Outlet day files: plain files, so after the database. A
                // problem here becomes a note; the shop's own data is already in.
                if (BackupPart.OUTLET_FILES in parts) {
                    try {
                        val listed = data.outletFiles.orEmpty()
                        val restored = OutletStore.replaceAll(context, staging, listed)
                        if (restored < 0) {
                            notes += "The ${listed.size} outlet day file(s) listed in the backup were missing from it, so the ones on this phone were kept."
                        } else if (restored < listed.size) {
                            notes += "${listed.size - restored} outlet day file(s) listed in the backup were missing from it."
                        }
                    } catch (e: Exception) {
                        notes += "Outlet day files couldn't be restored (${e.message ?: e.javaClass.simpleName}). Everything else was."
                    }
                }

                describe(data, parts) + notes
            } finally {
                staging.deleteRecursively()
            }
        }

    private fun restoreSettings(context: Context, data: BackupFile, newPaths: Map<String, String>) {
        val logoBefore = SettingsPrefs.businessLogoPath(context)
        val recoveryBefore = SettingsPrefs.recoveryCodeHash(context)
        val shopBefore = ShopIdentity.mode(context) to
            Pair(ShopIdentity.code(context), ShopIdentity.name(context))
        SettingsPrefs.replaceAll(context, decodeSettings(data.settings.orEmpty()))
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
        return "The staff PIN lock was switched off, because there's no active admin account " +
            "to unlock it. Turn it back on in Settings once an admin account exists."
    }

    private fun readBackup(context: Context, uri: Uri, stageInto: File?): BackupFile {
        val data = try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw BackupException("Couldn't open that file.")
            BufferedInputStream(input).use { stream ->
                if (looksLikeZip(stream)) readZip(stream, stageInto) else parseJson(stream)
            }
        } catch (e: IOException) {
            throw BackupException("Couldn't read that file (${e.message ?: e.javaClass.simpleName}).")
        }
        // A new backup lists its parts; an older one always had these two tables.
        if (data == null || (data.parts == null && (data.products == null || data.sales == null))) {
            throw BackupException(NOT_A_BACKUP)
        }
        return data
    }

    private fun readZip(stream: InputStream, stageInto: File?): BackupFile? {
        var data: BackupFile? = null
        // Not closed here: the caller's use {} closes the underlying stream.
        val zip = ZipInputStream(stream)
        while (true) {
            val entry = zip.nextEntry ?: break
            when {
                entry.isDirectory -> Unit
                entry.name == JSON_ENTRY -> {
                    data = parseJson(zip)
                    if (stageInto == null) break // a preview needs only the data
                }
                stageInto != null && (PHOTO_ENTRY.matches(entry.name) || OutletStore.ENTRY.matches(entry.name)) -> {
                    val target = File(stageInto, entry.name)
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                }
                // Anything else in the zip is ignored.
            }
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

    private fun looksLikeZip(stream: BufferedInputStream): Boolean {
        stream.mark(4)
        val head = ByteArray(4)
        var read = 0
        while (read < 4) {
            val n = stream.read(head, read, 4 - read)
            if (n < 0) break
            read += n
        }
        stream.reset()
        return read == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 3.toByte() && head[3] == 4.toByte()
    }

    private fun partsIn(data: BackupFile): Set<BackupPart> =
        data.parts?.mapNotNull { name -> BackupPart.entries.firstOrNull { it.name == name } }?.toSet()
            ?: OLD_FORMAT_PARTS

    // --------------------------------------------------------------- helpers

    /** One human-readable line per part, e.g. "Customers: 85". */
    private fun describe(data: BackupFile, parts: Set<BackupPart>): List<String> {
        fun n(list: List<*>?) = NumberFormat.getIntegerInstance(Locale.US).format(list.orEmpty().size)
        return BackupPart.entries.filter { it in parts }.map { part ->
            when (part) {
                BackupPart.SALES -> "Sales & bills: ${n(data.sales)} bills, ${n(data.refunds)} refunds, " +
                    "${n(data.duePayments)} due payments"
                BackupPart.PRODUCTS -> "Products & stock: ${n(data.products)} products, ${n(data.categories)} categories"
                BackupPart.PHOTOS -> "Product photos & shop logo: ${n(data.files)} pictures"
                BackupPart.CUSTOMERS -> "Customers: ${n(data.customers)}"
                BackupPart.EXPENSES -> "Expenses: ${n(data.expenses)}"
                BackupPart.HELD_ORDERS -> "Held orders: ${n(data.heldOrders)}"
                BackupPart.QUOTATIONS -> "Quotations: ${n(data.quotations)}"
                BackupPart.ADVANCE_ORDERS -> "Advance orders: ${n(data.advanceOrders)}"
                BackupPart.PAYABLES -> "Borrowed money: ${n(data.payables)}"
                BackupPart.BORROWED_ITEMS -> "Items borrowed from outside: ${n(data.borrowedItems)}"
                BackupPart.MONEY_IN -> "Money in: ${n(data.moneyIn)}"
                BackupPart.STAFF -> "Staff accounts: ${n(data.staff)}"
                BackupPart.OUTLET_FILES -> "Outlet day files: ${n(data.outletFiles)}"
                BackupPart.SETTINGS -> "Settings: currency, business details, bill layout and the rest"
            }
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
         * 7 = adds money in and borrowed items. 6 = adds due payments (and
         * held orders' customerId). 5 = zip with photos and settings. 4 and below = the older bare .json files.
         * Any of them restores: a field a file lacks arrives as null.
         */
        const val FORMAT_VERSION = 7
        private const val JSON_ENTRY = "openpos-backup.json"

        /** Only these paths are ever written from a zip, so a crafted file can't touch anything else. */
        private val PHOTO_ENTRY = Regex("^files/(product_images|business_logo)/[A-Za-z0-9_-][A-Za-z0-9._-]*$")

        private const val NOT_A_BACKUP = "That file isn't an OpenPOS backup."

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
