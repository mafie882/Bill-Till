package com.billtill.app.data.dao

import androidx.room.*
import com.billtill.app.data.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    suspend fun getAll(): List<Category>

    @Insert
    suspend fun insert(category: Category): Long

    @Insert
    suspend fun insertAll(categories: List<Category>)

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)
}

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name")
    fun observeAll(): Flow<List<Product>>

    @Query("SELECT * FROM products ORDER BY name")
    suspend fun getAll(): List<Product>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): Product?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND isActive = 1 LIMIT 1")
    suspend fun getByBarcode(barcode: String): Product?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND isActive = 1 AND id != :exceptId LIMIT 1")
    suspend fun getOtherByBarcode(barcode: String, exceptId: Long): Product?

    @Query("SELECT * FROM products WHERE isActive = 1 AND trackStock = 1 AND stockQty <= lowStockThreshold ORDER BY stockQty")
    fun observeLowStock(): Flow<List<Product>>

    @Insert
    suspend fun insert(product: Product): Long

    @Insert
    suspend fun insertAll(products: List<Product>)

    @Update
    suspend fun update(product: Product)

    @Delete
    suspend fun delete(product: Product)

    @Query("UPDATE products SET stockQty = stockQty + :delta WHERE id = :productId")
    suspend fun adjustStock(productId: Long, delta: Double)

    @Query("UPDATE products SET isFavorite = :favorite WHERE id = :productId")
    suspend fun setFavorite(productId: Long, favorite: Boolean)

    @Query("SELECT sku FROM products")
    suspend fun allSkus(): List<String?>

    /** Hidden products count too: a new code must never repeat one. */
    @Query("SELECT COUNT(*) FROM products WHERE barcode = :barcode")
    suspend fun countWithBarcode(barcode: String): Int

    @Query("UPDATE products SET barcode = :barcode WHERE id = :productId AND (barcode IS NULL OR TRIM(barcode) = '')")
    suspend fun setBarcodeIfBlank(productId: Long, barcode: String)
}

@Dao
interface SaleDao {
    @Transaction
    @Query("SELECT * FROM sales ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE dueAmount > 0 AND isVoided = 0 ORDER BY createdAt ASC")
    fun observeDue(): Flow<List<Sale>>

    @Query("SELECT * FROM sales WHERE id = :id")
    suspend fun getById(id: Long): Sale?

    @Query("SELECT * FROM sales WHERE createdAt BETWEEN :from AND :to AND isVoided = 0 ORDER BY createdAt DESC")
    suspend fun getBetween(from: Long, to: Long): List<Sale>

    @Query("SELECT * FROM sales ORDER BY createdAt DESC")
    suspend fun getAll(): List<Sale>

    @Query("SELECT * FROM sales WHERE advanceOrderNo IS NOT NULL")
    suspend fun getUsingAdvance(): List<Sale>

    @Query("SELECT * FROM sales WHERE advanceOrderNo IS NOT NULL")
    fun observeUsingAdvance(): Flow<List<Sale>>

    @Query("SELECT COUNT(*) FROM sales")
    suspend fun count(): Int

    @Query("SELECT * FROM sales WHERE invoiceNo = :invoiceNo LIMIT 1")
    suspend fun getByInvoiceNo(invoiceNo: String): Sale?

    @Insert
    suspend fun insert(sale: Sale): Long

    @Insert
    suspend fun insertAll(sales: List<Sale>)

    @Update
    suspend fun update(sale: Sale)

    /** Marks the goods as left in the shop, or takes a mistaken mark off (null). */
    @Query("UPDATE sales SET pickupPending = :pending WHERE id = :id AND isVoided = 0 AND pickedUpAt IS NULL")
    suspend fun setPickupPending(id: Long, pending: Boolean?)

    /** Changes nothing if they were already received, so a second tap keeps the first record. */
    @Query(
        "UPDATE sales SET pickedUpAt = :at, pickedUpBy = :by, pickupNote = :note " +
            "WHERE id = :id AND pickupPending = 1 AND pickedUpAt IS NULL AND isVoided = 0"
    )
    suspend fun confirmPickup(id: Long, at: Long, by: String?, note: String?)

    @Query("UPDATE sales SET pickedUpAt = NULL, pickedUpBy = NULL, pickupNote = NULL WHERE id = :id")
    suspend fun undoPickup(id: Long)
}

@Dao
interface SaleItemDao {
    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getForSale(saleId: Long): List<SaleItem>

    /** The items of every bill [SaleDao.getBetween] gives, in one go. */
    @Query("SELECT * FROM sale_items WHERE saleId IN (SELECT id FROM sales WHERE createdAt BETWEEN :from AND :to AND isVoided = 0)")
    suspend fun getForSalesBetween(from: Long, to: Long): List<SaleItem>

    @Query("SELECT * FROM sale_items")
    suspend fun getAll(): List<SaleItem>

    @Insert
    suspend fun insert(item: SaleItem): Long

    @Insert
    suspend fun insertAll(items: List<SaleItem>)

    @Update
    suspend fun update(item: SaleItem)
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses WHERE createdAt BETWEEN :from AND :to ORDER BY createdAt DESC")
    suspend fun getBetween(from: Long, to: Long): List<Expense>

    @Query("SELECT * FROM expenses ORDER BY createdAt DESC")
    suspend fun getAll(): List<Expense>

    @Insert
    suspend fun insert(expense: Expense): Long

    @Insert
    suspend fun insertAll(expenses: List<Expense>)

    @Update
    suspend fun update(expense: Expense)

    @Delete
    suspend fun delete(expense: Expense)
}

@Dao
interface ExpenseCategoryDao {
    @Query("SELECT * FROM expense_categories ORDER BY name")
    fun observeAll(): Flow<List<ExpenseCategory>>

    @Query("SELECT * FROM expense_categories ORDER BY name")
    suspend fun getAll(): List<ExpenseCategory>

    @Insert
    suspend fun insert(category: ExpenseCategory): Long

    @Insert
    suspend fun insertAll(categories: List<ExpenseCategory>)

    @Delete
    suspend fun delete(category: ExpenseCategory)
}

@Dao
interface StockMovementDao {
    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC LIMIT 200")
    fun observeRecent(): Flow<List<StockMovement>>

    @Query("SELECT * FROM stock_movements")
    suspend fun getAll(): List<StockMovement>

    @Query("SELECT * FROM stock_movements WHERE reason = :reason")
    suspend fun getByReason(reason: String): List<StockMovement>

    @Insert
    suspend fun insert(movement: StockMovement): Long

    @Insert
    suspend fun insertAll(movements: List<StockMovement>)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name")
    fun observeAll(): Flow<List<Customer>>

    @Query("SELECT * FROM customers ORDER BY name")
    suspend fun getAll(): List<Customer>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): Customer?

    @Insert
    suspend fun insert(customer: Customer): Long

    @Insert
    suspend fun insertAll(customers: List<Customer>)

    @Update
    suspend fun update(customer: Customer)

    @Delete
    suspend fun delete(customer: Customer)
}

@Dao
interface HeldOrderDao {
    @Query("SELECT * FROM held_orders ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<HeldOrder>>

    @Query("SELECT * FROM held_orders")
    suspend fun getAll(): List<HeldOrder>

    @Insert
    suspend fun insert(order: HeldOrder): Long

    @Insert
    suspend fun insertAll(orders: List<HeldOrder>)

    @Delete
    suspend fun delete(order: HeldOrder)
}

@Dao
interface RefundDao {
    @Query("SELECT * FROM refunds WHERE saleId = :saleId ORDER BY createdAt DESC")
    suspend fun getForSale(saleId: Long): List<Refund>

    @Query("SELECT * FROM refunds")
    suspend fun getAll(): List<Refund>

    @Query("SELECT * FROM refunds WHERE createdAt BETWEEN :from AND :to")
    suspend fun getBetween(from: Long, to: Long): List<Refund>

    @Insert
    suspend fun insert(refund: Refund): Long

    @Insert
    suspend fun insertAll(refunds: List<Refund>)

    @Update
    suspend fun update(refund: Refund)
}

@Dao
interface RefundItemDao {
    @Query("SELECT * FROM refund_items WHERE refundId = :refundId")
    suspend fun getForRefund(refundId: Long): List<RefundItem>

    @Query("SELECT * FROM refund_items WHERE saleItemId = :saleItemId")
    suspend fun getForSaleItem(saleItemId: Long): List<RefundItem>

    @Query("SELECT * FROM refund_items")
    suspend fun getAll(): List<RefundItem>

    @Insert
    suspend fun insert(item: RefundItem): Long

    @Insert
    suspend fun insertAll(items: List<RefundItem>)
}

@Dao
interface DuePaymentDao {
    @Query("SELECT * FROM due_payments WHERE saleId = :saleId ORDER BY createdAt ASC, id ASC")
    suspend fun getForSale(saleId: Long): List<DuePayment>

    /** Newest first, without the payments on voided bills. */
    @Query("SELECT * FROM due_payments WHERE saleId NOT IN (SELECT id FROM sales WHERE isVoided = 1) ORDER BY createdAt DESC, id DESC")
    fun observeCounted(): Flow<List<DuePayment>>

    /** The payments that count as money received: not those on a voided bill. */
    @Query("SELECT * FROM due_payments WHERE saleId NOT IN (SELECT id FROM sales WHERE isVoided = 1)")
    suspend fun getCounted(): List<DuePayment>

    @Query("SELECT * FROM due_payments")
    suspend fun getAll(): List<DuePayment>

    @Query("SELECT COUNT(*) FROM due_payments")
    suspend fun count(): Int

    @Insert
    suspend fun insert(payment: DuePayment): Long

    @Insert
    suspend fun insertAll(payments: List<DuePayment>)
}

@Dao
interface QuotationDao {
    @Query("SELECT * FROM quotations ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Quotation>>

    @Query("SELECT * FROM quotations ORDER BY createdAt DESC")
    suspend fun getAll(): List<Quotation>

    @Query("SELECT * FROM quotations WHERE id = :id")
    suspend fun getById(id: Long): Quotation?

    @Insert
    suspend fun insert(quotation: Quotation): Long

    @Insert
    suspend fun insertAll(quotations: List<Quotation>)

    @Delete
    suspend fun delete(quotation: Quotation)
}

@Dao
interface PayableDao {
    @Query("SELECT * FROM payables ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Payable>>

    @Query("SELECT * FROM payables")
    suspend fun getAll(): List<Payable>

    @Query("SELECT * FROM payables WHERE id = :id")
    suspend fun getById(id: Long): Payable?

    @Insert
    suspend fun insert(payable: Payable): Long

    @Insert
    suspend fun insertAll(payables: List<Payable>)

    @Update
    suspend fun update(payable: Payable)

    @Delete
    suspend fun delete(payable: Payable)
}

@Dao
interface AdvanceOrderDao {
    @Query("SELECT * FROM advance_orders ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AdvanceOrder>>

    @Query("SELECT * FROM advance_orders")
    suspend fun getAll(): List<AdvanceOrder>

    @Query("SELECT * FROM advance_orders WHERE id = :id")
    suspend fun getById(id: Long): AdvanceOrder?

    @Insert
    suspend fun insert(order: AdvanceOrder): Long

    @Insert
    suspend fun insertAll(orders: List<AdvanceOrder>)

    @Update
    suspend fun update(order: AdvanceOrder)

    @Delete
    suspend fun delete(order: AdvanceOrder)
}

@Dao
interface StaffUserDao {
    @Query("SELECT * FROM staff_users ORDER BY name")
    fun observeAll(): Flow<List<StaffUser>>

    @Query("SELECT * FROM staff_users ORDER BY name")
    suspend fun getAll(): List<StaffUser>

    @Query("SELECT * FROM staff_users WHERE pin = :pin AND isActive = 1 LIMIT 1")
    suspend fun getByPin(pin: String): StaffUser?

    @Insert
    suspend fun insert(staff: StaffUser): Long

    @Insert
    suspend fun insertAll(staff: List<StaffUser>)

    @Update
    suspend fun update(staff: StaffUser)

    @Delete
    suspend fun delete(staff: StaffUser)
}

@Dao
interface MoneyInDao {
    @Query("SELECT * FROM money_in ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<MoneyIn>>

    @Query("SELECT * FROM money_in WHERE createdAt BETWEEN :from AND :to")
    suspend fun getBetween(from: Long, to: Long): List<MoneyIn>

    @Query("SELECT * FROM money_in")
    suspend fun getAll(): List<MoneyIn>

    @Insert
    suspend fun insert(entry: MoneyIn): Long

    @Insert
    suspend fun insertAll(entries: List<MoneyIn>)

    @Update
    suspend fun update(entry: MoneyIn)

    @Delete
    suspend fun delete(entry: MoneyIn)
}

@Dao
interface BorrowedItemDao {
    @Query("SELECT * FROM borrowed_items ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<BorrowedItem>>

    @Query("SELECT * FROM borrowed_items")
    suspend fun getAll(): List<BorrowedItem>

    @Query("SELECT * FROM borrowed_items WHERE id = :id")
    suspend fun getById(id: Long): BorrowedItem?

    @Insert
    suspend fun insert(item: BorrowedItem): Long

    @Insert
    suspend fun insertAll(items: List<BorrowedItem>)

    @Update
    suspend fun update(item: BorrowedItem)

    @Delete
    suspend fun delete(item: BorrowedItem)
}
