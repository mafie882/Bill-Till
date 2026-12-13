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
        DuePayment::class
    ],
    version = 8,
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

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "openpos.db"
                )
                    // Real migrations first, so a normal update keeps the
                    // shop's data. Only a database older than any migration
                    // listed here falls back to being recreated.
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .fallbackToDestructiveMigration()
                    .build().also { INSTANCE = it }
            }
        }
    }
}
