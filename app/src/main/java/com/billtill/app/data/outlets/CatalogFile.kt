package com.billtill.app.data.outlets

import com.billtill.app.data.PaymentRate
import com.billtill.app.data.ChargeType
import com.billtill.app.util.ShareCache
import android.content.Context
import com.google.gson.Gson
import java.io.File

/**
 * The file the main shop sends to its outlets: products and prices, and
 * optionally the stock counts, the customers and the staff accounts.
 *
 * Like the outlets' day files it is a plain JSON file the owner moves by hand,
 * and every field is nullable on purpose (Gson ignores Kotlin defaults, so a
 * field a file lacks arrives as null and is skipped instead of crashing). A
 * part the owner didn't tick is simply null, and an outlet leaves that part of
 * its data alone. Nothing in a catalog ever deletes anything on the outlet, and
 * photos are not sent.
 */
data class CatalogFile(
    val kind: String? = null,
    val formatVersion: Int? = null,
    val shopCode: String? = null,
    val shopName: String? = null,
    /** When the catalog was made, on the main shop's clock. An outlet refuses one older than the last it took. */
    val exportedAt: Long? = null,
    val categories: List<CatalogCategory>? = null,
    val products: List<CatalogProduct>? = null,
    val customers: List<CatalogCustomer>? = null,
    val staff: List<CatalogStaff>? = null,
    /** True when the products carry the main shop's stock counts and the outlets share them. */
    val sharesStock: Boolean? = null,
    /** The first day the outlets' movements count towards the shared stock (yyyy-MM-dd). */
    val stockFromDay: String? = null,
    /** The outlet day files the main shop had already added to its counts when this catalog was made. */
    val applied: List<CatalogApplied>? = null,
    /** The payment charge rates, and the bank names they may be for; null when not sent. */
    val paymentRates: List<CatalogRate>? = null,
    val banks: List<String>? = null,
    /** The mobile services and the owner's own payment methods; null in older catalogs. */
    val mobiles: List<String>? = null,
    val methods: List<String>? = null
)

data class CatalogRate(
    val name: String? = null,
    /** A ChargeType by name. */
    val type: String? = null,
    val value: Double? = null
) {
    /** The rate, or null when the file's entry can't be used. */
    fun toRate(): PaymentRate? {
        val n = name?.trim().orEmpty()
        val t = ChargeType.entries.firstOrNull { it.name == type }
        val v = value
        return if (n.isEmpty() || t == null || v == null || !v.isFinite() || v <= 0.0) null else PaymentRate(n, t, v)
    }
}

data class CatalogCategory(
    val name: String? = null,
    val colorHex: String? = null,
    val sortOrder: Int? = null
)

data class CatalogProduct(
    /** The permanent id (Product.uid): how the same product is found again after a rename. */
    val uid: String? = null,
    val name: String? = null,
    val sku: String? = null,
    val barcode: String? = null,
    val categoryName: String? = null,
    val sellPrice: Double? = null,
    val costPrice: Double? = null,
    val taxPercent: Double? = null,
    val trackStock: Boolean? = null,
    val lowStockThreshold: Double? = null,
    val isActive: Boolean? = null,
    val unit: String? = null,
    /** Weight and size details (Product.specJson); absent in older catalogs. */
    val specJson: String? = null,
    /** Product.nickname; absent in older catalogs. */
    val nickname: String? = null,
    /** The main shop's count; only when [CatalogFile.sharesStock]. */
    val stockQty: Double? = null
)

data class CatalogCustomer(
    val name: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val note: String? = null
)

data class CatalogStaff(
    val name: String? = null,
    /** In the clear, like the staff table itself: the owner is warned before sending it. */
    val pin: String? = null,
    val role: String? = null,
    val isActive: Boolean? = null,
    val permissions: String? = null
)

data class CatalogApplied(
    val shopCode: String? = null,
    val day: String? = null,
    val exportedAt: Long? = null,
    /** Lines of that file the main shop's counts don't include. Null when all are in (and in older catalogs). */
    val missed: List<CatalogMissed>? = null
)

/** One stock line of a day file the main shop did not add, described as in the file. */
data class CatalogMissed(
    val uid: String? = null,
    val name: String? = null,
    val sku: String? = null,
    val barcode: String? = null
)

/**
 * This catalog with what a damaged file could carry taken out: null entries in
 * lists (Gson allows them, the code doesn't) and numbers that aren't finite.
 */
fun CatalogFile.cleaned(): CatalogFile = copy(
    categories = categories?.filterNotNull(),
    products = products?.filterNotNull()?.map {
        it.copy(
            sellPrice = it.sellPrice?.takeIf { n -> n.isFinite() },
            costPrice = it.costPrice?.takeIf { n -> n.isFinite() },
            taxPercent = it.taxPercent?.takeIf { n -> n.isFinite() },
            lowStockThreshold = it.lowStockThreshold?.takeIf { n -> n.isFinite() },
            stockQty = it.stockQty?.takeIf { n -> n.isFinite() }
        )
    },
    customers = customers?.filterNotNull(),
    staff = staff?.filterNotNull(),
    applied = applied?.filterNotNull()?.map { it.copy(missed = it.missed?.filterNotNull()) },
    paymentRates = paymentRates?.filterNotNull(),
    banks = banks?.filterNotNull(),
    mobiles = mobiles?.filterNotNull(),
    methods = methods?.filterNotNull()
)

/** What the owner ticked when making a catalog. */
class CatalogOptions(
    val products: Boolean,
    /** Needs [products]: a count belongs to a product. */
    val stock: Boolean,
    val customers: Boolean,
    val staff: Boolean,
    val charges: Boolean = false
) {
    val anything: Boolean get() = products || customers || staff || charges
}

object Catalogs {
    const val KIND = "billtill-catalog"
    const val FORMAT_VERSION = 1
    const val MAX_BYTES = 25 * 1024 * 1024

    private val gson = Gson()

    fun parse(bytes: ByteArray): CatalogFile? = try {
        gson.fromJson(String(bytes, Charsets.UTF_8), CatalogFile::class.java)?.cleaned()
    } catch (e: Exception) {
        null
    }

    /** Writes [file] where the app's file provider can share it, and returns it. */
    fun writeToCache(context: Context, file: CatalogFile, day: String): File {
        val dir = ShareCache.freshDir(context.cacheDir)
        val out = File(dir, "BillTill-catalog-${file.shopCode}-$day.json")
        out.writeText(gson.toJson(file), Charsets.UTF_8)
        return out
    }
}
