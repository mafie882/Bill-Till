package com.billtill.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.billtill.app.data.dao.*
import com.billtill.app.data.entity.*

@Database(
    entities = [
        Category::class,
        Product::class,
        Sale::class,
        SaleItem::class,
        Expense::class,
        ExpenseCategory::class,
        StockMovement::class,
        Customer::class,
        HeldOrder::class,
        Refund::class,
        RefundItem::class,
        StaffUser::class,
        Quotation::class,
        Payable::class,
        AdvanceOrder::class,
        DuePayment::class,
        MoneyIn::class,
        BorrowedItem::class,
        Offer::class
    ],
    version = 25,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun productDao(): ProductDao
    abstract fun saleDao(): SaleDao
    abstract fun saleItemDao(): SaleItemDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun customerDao(): CustomerDao
    abstract fun heldOrderDao(): HeldOrderDao
    abstract fun refundDao(): RefundDao
    abstract fun refundItemDao(): RefundItemDao
    abstract fun staffUserDao(): StaffUserDao
    abstract fun quotationDao(): QuotationDao
    abstract fun payableDao(): PayableDao
    abstract fun advanceOrderDao(): AdvanceOrderDao
    abstract fun duePaymentDao(): DuePaymentDao
    abstract fun moneyInDao(): MoneyInDao
    abstract fun borrowedItemDao(): BorrowedItemDao
    abstract fun offerDao(): OfferDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /**
         * Lists every sold item marked "sourced from another shop" as a
         * borrowed item, unless that bill's item is listed already. Used when
         * upgrading to v9, and after restoring a backup whose sales came
         * without a borrowed-items list.
         */
        const val BORROWED_FROM_BILLS_SQL =
            "INSERT INTO borrowed_items " +
                "(shopName, itemName, quantity, unit, amountOwed, paidAmount, invoiceNo, createdAt) " +
                "SELECT TRIM(i.sourcedFromShop), i.productName, i.quantity, i.unit, 0, 0, s.invoiceNo, s.createdAt " +
                "FROM sale_items i JOIN sales s ON s.id = i.saleId " +
                "WHERE i.sourcedFromShop IS NOT NULL AND TRIM(i.sourcedFromShop) != '' " +
                "AND NOT EXISTS (SELECT 1 FROM borrowed_items b " +
                "WHERE b.invoiceNo = s.invoiceNo AND b.itemName = i.productName)"

        /**
         * Fills in [Refund.costBack] on returns saved before it existed: the
         * cost price of what came back. Whether the goods were put back into
         * stock wasn't saved, but the stock history knows: putting a tracked
         * product back logged a "Return" movement at the same moment as the
         * return. Without [fromStockHistory] (a restore that brings sales but
         * not their stock history) every returned item counts as put back.
         * Returns from before v8 always put their items back.
         */
        fun costBackSql(fromStockHistory: Boolean): String {
            val putBack = if (fromStockHistory) {
                "AND (refunds.cashBack IS NULL " +
                    "OR NOT EXISTS (SELECT 1 FROM products p WHERE p.id = ri.productId AND p.trackStock = 1) " +
                    "OR EXISTS (SELECT 1 FROM stock_movements m WHERE m.productId = ri.productId " +
                    "AND m.reason = 'Return' AND m.createdAt = refunds.createdAt))"
            } else ""
            return "UPDATE refunds SET costBack = COALESCE((" +
                "SELECT SUM(ri.quantity * si.unitCost) FROM refund_items ri " +
                "JOIN sale_items si ON si.id = ri.saleItemId " +
                "WHERE ri.refundId = refunds.id $putBack), 0) WHERE costBack IS NULL"
        }

        /**
         * Gives every product that has no [Product.uid] a random 32-character
         * one. randomblob() is evaluated for each row, so no two are alike.
         * Used when upgrading to v13 and after restoring products from a
         * backup made before it.
         */
        const val FILL_PRODUCT_UIDS_SQL =
            "UPDATE products SET uid = lower(hex(randomblob(16))) WHERE uid IS NULL OR uid = ''"

        /**
         * v5 -> v6: quotations remember which saved customer they were made
         * for. A plain nullable column, so every existing quotation (and
         * all other data) is kept as-is instead of being wiped.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quotations ADD COLUMN customerId INTEGER")
            }
        }

        /**
         * v6 -> v7: payments received later against a due sale get their own
         * table (when, how much, which method, by whom), and held orders
         * remember which saved customer they were held for. A new table and a
         * nullable column, so every existing sale, held order and all other
         * data is kept as-is. The SQL matches what Room generates for
         * [DuePayment], so Room's schema check passes after the migration.
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `due_payments` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`saleId` INTEGER NOT NULL, " +
                        "`receiptNo` TEXT, " +
                        "`amount` REAL NOT NULL, " +
                        "`dueBefore` REAL NOT NULL, " +
                        "`paymentMethod` TEXT, " +
                        "`bankName` TEXT, " +
                        "`note` TEXT, " +
                        "`staffId` INTEGER, " +
                        "`staffName` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`saleId`) REFERENCES `sales`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_due_payments_saleId` ON `due_payments` (`saleId`)")
                db.execSQL("ALTER TABLE held_orders ADD COLUMN customerId INTEGER")
            }
        }

        /**
         * v7 -> v8: returns record where the money went (handed back, taken off
         * an unpaid bill, or used in an exchange), and an exchange's new bill
         * records how much of it was paid with returned goods. Only nullable
         * columns, so every existing row is kept as-is.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN exchangeCredit REAL")
                db.execSQL("ALTER TABLE sales ADD COLUMN exchangeForInvoice TEXT")
                db.execSQL("ALTER TABLE refunds ADD COLUMN cashBack REAL")
                db.execSQL("ALTER TABLE refunds ADD COLUMN dueCancelled REAL")
                db.execSQL("ALTER TABLE refunds ADD COLUMN exchangeCredit REAL")
                db.execSQL("ALTER TABLE refunds ADD COLUMN exchangeInvoiceNo TEXT")
                db.execSQL("ALTER TABLE refunds ADD COLUMN paymentMethod TEXT")
                db.execSQL("ALTER TABLE refunds ADD COLUMN bankName TEXT")
                db.execSQL("ALTER TABLE refunds ADD COLUMN staffName TEXT")
            }
        }

        /**
         * v8 -> v9: money received without a bill, and items borrowed from
         * outside, each get a table. Nothing existing is changed; items
         * already sold with a "sourced from" note are copied into the new
         * borrowed-items list. The SQL matches what Room generates for
         * [MoneyIn] and [BorrowedItem].
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `money_in` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`amount` REAL NOT NULL, " +
                        "`receivedFrom` TEXT, " +
                        "`phone` TEXT, " +
                        "`reason` TEXT, " +
                        "`paymentMethod` TEXT, " +
                        "`bankName` TEXT, " +
                        "`note` TEXT, " +
                        "`staffName` TEXT, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `borrowed_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`shopName` TEXT NOT NULL, " +
                        "`itemName` TEXT NOT NULL, " +
                        "`quantity` REAL NOT NULL, " +
                        "`unit` TEXT NOT NULL, " +
                        "`amountOwed` REAL NOT NULL, " +
                        "`paidAmount` REAL NOT NULL, " +
                        "`invoiceNo` TEXT, " +
                        "`note` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`settledAt` INTEGER, " +
                        "`settledBy` TEXT)"
                )
                db.execSQL(BORROWED_FROM_BILLS_SQL)
            }
        }

        /**
         * v9 -> v10: a return records how much of the bill's extra charges have
         * been given back so far, so a later return can't give them a second
         * time. One nullable column, so every existing row is kept as-is.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE refunds ADD COLUMN chargesBackToDate REAL")
            }
        }

        /**
         * v10 -> v11: a return records what the goods it put back into stock
         * had cost, so Reports can take returns off sales and profit. One
         * nullable column, filled in for the returns already saved.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE refunds ADD COLUMN costBack REAL")
                db.execSQL(costBackSql(fromStockHistory = true))
            }
        }

        /**
         * v11 -> v12: a voided bill records when, why and by whom. Three
         * nullable columns, so every existing bill is kept as-is.
         */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN voidedAt INTEGER")
                db.execSQL("ALTER TABLE sales ADD COLUMN voidReason TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN voidedBy TEXT")
            }
        }

        /**
         * v12 -> v13: every product gets a permanent id (see Product.uid),
         * so the main shop and the outlets can tell they mean the same
         * product. One nullable column, nothing else is touched.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN uid TEXT")
                db.execSQL(FILL_PRODUCT_UIDS_SQL)
            }
        }

        /**
         * v13 -> v14: a product can be starred as a favourite (see
         * Product.isFavorite). One nullable column, so every existing product
         * is kept as-is and starts un-starred.
         */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isFavorite INTEGER")
            }
        }

        /**
         * v14 -> v15: a product can carry its weight and size details
         * (see Product.specJson). One nullable column, so
         * every existing product is kept as-is.
         */
        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN specJson TEXT")
            }
        }

        /**
         * v15 -> v16: goods left in the shop and handed over later (see
         * Sale.pickupPending). Nullable columns, so every bill is kept as-is.
         */
        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN pickupPending INTEGER")
                db.execSQL("ALTER TABLE sales ADD COLUMN pickedUpAt INTEGER")
                db.execSQL("ALTER TABLE sales ADD COLUMN pickedUpBy TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN pickupNote TEXT")
            }
        }

        /**
         * v16 -> v17: an advance can be taken off the bill that fulfils it, or
         * handed back (see AdvanceMath). Nullable columns, so every bill and
         * order is kept as-is.
         */
        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN advanceCredit REAL")
                db.execSQL("ALTER TABLE sales ADD COLUMN advanceOrderNo TEXT")
                db.execSQL("ALTER TABLE advance_orders ADD COLUMN givenBackAmount REAL")
                db.execSQL("ALTER TABLE advance_orders ADD COLUMN givenBackAt INTEGER")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN splitMethod TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN splitBankName TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN splitAmount REAL")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE due_payments ADD COLUMN charge REAL")
                db.execSQL("ALTER TABLE money_in ADD COLUMN charge REAL")
                db.execSQL("ALTER TABLE advance_orders ADD COLUMN paymentMethod TEXT")
                db.execSQL("ALTER TABLE advance_orders ADD COLUMN bankName TEXT")
                db.execSQL("ALTER TABLE advance_orders ADD COLUMN charge REAL")
            }
        }

        /** v19 -> v20: a bill can be paid more than two ways. A nullable column, so every bill is kept as-is. */
        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN moreSplits TEXT")
            }
        }

        /** v20 -> v21: offers get their own table. Nothing existing is changed. */
        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `offers` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`productUid` TEXT, " +
                        "`categoryId` INTEGER, " +
                        "`isPercent` INTEGER NOT NULL, " +
                        "`value` REAL NOT NULL, " +
                        "`startAt` INTEGER NOT NULL, " +
                        "`endAt` INTEGER NOT NULL, " +
                        "`isActive` INTEGER NOT NULL)"
                )
            }
        }

        /** v21 -> v22: quantity offers. Nullable columns, so every offer is kept as-is. */
        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE offers ADD COLUMN buyQty REAL")
                db.execSQL("ALTER TABLE offers ADD COLUMN freeQty REAL")
                db.execSQL("ALTER TABLE offers ADD COLUMN bundlePrice REAL")
            }
        }

        /** v22 -> v23: bill amount offers. Nullable columns, so every row is kept as-is. */
        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE offers ADD COLUMN minBill REAL")
                db.execSQL("ALTER TABLE held_orders ADD COLUMN billOffer REAL")
                db.execSQL("ALTER TABLE quotations ADD COLUMN billOffer REAL")
            }
        }

        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sale_items ADD COLUMN listPrice REAL")
            }
        }

        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN nickname TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "billtill.db"
                )
                    // Real migrations first, so a normal update keeps the
                    // shop's data. Only versions 1-4, older than any migration
                    // here, are recreated. A database NEWER than this app (an
                    // older APK installed over a newer one) stops the app
                    // instead of being wiped: installing the newer APK again
                    // brings everything back.
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
                    .fallbackToDestructiveMigrationFrom(1, 2, 3, 4)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
