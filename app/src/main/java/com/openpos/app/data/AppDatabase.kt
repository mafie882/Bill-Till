package com.openpos.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openpos.app.data.dao.*
import com.openpos.app.data.entity.*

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
        BorrowedItem::class
    ],
    version = 10,
    exportSchema = false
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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "openpos.db"
                )
                    // Real migrations first, so a normal update keeps the
                    // shop's data. Only versions 1-4, older than any migration
                    // here, are recreated. A database NEWER than this app (an
                    // older APK installed over a newer one) stops the app
                    // instead of being wiped: installing the newer APK again
                    // brings everything back.
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigrationFrom(1, 2, 3, 4)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
