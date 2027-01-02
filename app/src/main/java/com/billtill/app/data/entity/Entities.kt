package com.billtill.app.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * All data in Bill Till lives in this local Room database only.
 * There is no server, no account and no license/subscription check —
 * every feature here is unlocked by default.
 */

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#1565C0",
    val sortOrder: Int = 0
)

/**
 * A discount the app gives by itself while it runs: on one product
 * ([productUid], the permanent id) or on a whole category ([categoryId]).
 * Exactly one of the two is set, except on a bill amount offer: that has
 * [minBill] and neither. See [com.billtill.app.data.OfferRules].
 *
 * A quantity offer (on one product) has [buyQty] with either [freeQty] (buy
 * some, get some free) or [bundlePrice] (that many for one price), and leaves
 * [value] at 0.
 */
@Entity(tableName = "offers")
data class Offer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val productUid: String?,
    val categoryId: Long?,
    /** True: [value] is a percentage. False: an amount off each unit. */
    val isPercent: Boolean,
    val value: Double,
    /** The first and last moment it runs, both included. */
    val startAt: Long,
    val endAt: Long,
    val isActive: Boolean,
    val buyQty: Double? = null,
    val freeQty: Double? = null,
    val bundlePrice: Double? = null,
    /** The goods must come to this much; [value] then comes off the whole bill. */
    val minBill: Double? = null
)

@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["categoryId"])]
)
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sku: String? = null,
    val barcode: String? = null,
    val categoryId: Long? = null,
    val sellPrice: Double,
    val costPrice: Double = 0.0,
    val taxPercent: Double = 0.0,
    val stockQty: Double = 0.0,
    val trackStock: Boolean = true,
    val lowStockThreshold: Double = 5.0,
    val isActive: Boolean = true,
    /** Path to a copy of the photo in this app's own internal storage — never a remote URL. */
    val imageUri: String? = null,
    /** Unit of measurement this product is sold in — "pcs", "kg", "l", a custom label, etc. */
    val unit: String = "pcs",
    /**
     * A permanent id that never changes and is the same on every phone the
     * product was sent to (see CatalogFile), so a price or stock change can
     * find "the same product" in another shop even after it is renamed.
     * Filled in by the migration and by every new product; null only in the
     * instant before saving, and in a backup older than version 13.
     */
    val uid: String? = null,
    /**
     * Starred on the Sell screen, which lists starred products first. Null
     * (never starred, and every product in a backup older than version 14)
     * means the same as false. Stays nullable on purpose, see CLAUDE.md.
     * Only [com.billtill.app.data.repository.PosRepository.setFavorite] changes it.
     */
    val isFavorite: Boolean? = null,
    /**
     * Weight and size details, as JSON (see
     * com.billtill.app.data.ProductSpec). Null when none are filled in.
     */
    val specJson: String? = null,
    /**
     * The short name the shop calls it ("1A3", "S"), in any script. The Sell
     * screen shows it large and search finds it; bills print [name].
     */
    val nickname: String? = null
)

@Entity(
    tableName = "sales",
    indices = [Index(value = ["customerId"]), Index(value = ["staffId"])]
)
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val createdAt: Long,
    val subTotal: Double,
    val discountAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double,
    val amountPaid: Double,
    val changeDue: Double = 0.0,
    val paymentMethod: String = "Cash",
    val customerName: String? = null,
    val note: String? = null,
    val isVoided: Boolean = false,
    val customerId: Long? = null,
    val staffId: Long? = null,
    val staffName: String? = null,
    val refundedAmount: Double = 0.0,
    /** JSON list of named extra charges (e.g. "Delivery fee", "Labour") — see ChargeCodec. */
    val extraChargesJson: String? = null,
    /**
     * The difference between the computed total and what was actually
     * charged — e.g. rounding ৳328 down to ৳325, or a customer paying a
     * few taka less that the shop just accepts. Positive = charged more
     * than computed, negative = charged less. Kept separate from
     * discounts so reports stay honest about why the numbers don't match.
     */
    val roundOffAdjustment: Double = 0.0,
    /** Which bank, when [paymentMethod] is a bank transfer — e.g. "Dutch-Bangla Bank". */
    val bankName: String? = null,
    /**
     * A bill paid several ways at checkout (see SplitPayment): the second method,
     * its bank and what it took. [amountPaid] holds them all. All null otherwise.
     */
    val splitMethod: String? = null,
    val splitBankName: String? = null,
    val splitAmount: Double? = null,
    /** JSON list of the third and later payments (see SplitPayment); null when there are at most two. */
    val moreSplits: String? = null,
    /** How much of [total] is still owed (0 for a fully paid sale). */
    val dueAmount: Double = 0.0,
    /** Convenience flag: true once [dueAmount] reaches 0. A "credit sale" is one where this started false. */
    val isPaid: Boolean = true,
    /**
     * For the new bill of an exchange: how much of [amountPaid] was paid with
     * goods the customer brought back, so it isn't money taken at the till.
     * Null on every other bill.
     */
    val exchangeCredit: Double? = null,
    /** The bill those goods were returned from. */
    val exchangeForInvoice: String? = null,
    /**
     * How much of [amountPaid] came from an advance the customer had already
     * paid, so it isn't money taken with this bill. Null on every other bill.
     */
    val advanceCredit: Double? = null,
    /** The advance order (ADV-0001) that money was held on. */
    val advanceOrderNo: String? = null,
    /** When a voided bill was voided (see PosRepository.voidSale); null while [isVoided] is false. */
    val voidedAt: Long? = null,
    /** Why it was voided, as typed. Shown in the app, never on the customer's bill. */
    val voidReason: String? = null,
    /** Who voided it; null when the PIN lock was off. */
    val voidedBy: String? = null,
    /**
     * True when the customer paid and left the goods in the shop. Null means
     * they were taken at the sale (and every bill made before version 16).
     */
    val pickupPending: Boolean? = null,
    /** When the customer received goods that had been left; see PickupState. */
    val pickedUpAt: Long? = null,
    /** Which staff member handed them over; null when the PIN lock was off. */
    val pickedUpBy: String? = null,
    /** Who collected them, or anything else typed at handover. Never printed. */
    val pickupNote: String? = null
)

@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = Sale::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["saleId"]), Index(value = ["productId"])]
)
data class SaleItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long?,
    val productName: String,
    val quantity: Double,
    val unitPrice: Double,
    val unitCost: Double = 0.0,
    val taxPercent: Double = 0.0,
    val lineDiscount: Double = 0.0,
    /** Unit this line was sold in ("pcs", "kg", …) — copied from the product at sale time. */
    val unit: String = "pcs",
    /** Free-text description printed under this line on the receipt (e.g. a size, color, spec). */
    val note: String? = null,
    /**
     * When this line couldn't be fulfilled from this shop's own stock and
     * was instead sourced from another shop nearby to keep the customer
     * served, the name of that shop (and any note, e.g. a cost owed to
     * them). Null for an ordinary sale from this shop's own stock.
     */
    val sourcedFromShop: String? = null,
    /**
     * The product's price, kept only when the rate was changed in the cart for
     * this bill. Null for an unchanged line and for bills made before schema 24.
     */
    val listPrice: Double? = null
)

@Entity(tableName = "expense_categories")
data class ExpenseCategory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryName: String,
    val amount: Double,
    val note: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = Product::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["productId"])]
)
data class StockMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val changeQty: Double,
    val reason: String,
    val note: String? = null,
    val createdAt: Long
)

@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * A cart snapshot parked mid-sale (e.g. to serve another customer while
 * this one decides). [linesJson] is a small JSON blob of line items —
 * see HeldOrderCodec — rather than its own line-item table, since a held
 * order is a short-lived draft, not data anything else needs to query.
 */
@Entity(tableName = "held_orders")
data class HeldOrder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val linesJson: String,
    val orderDiscount: Double = 0.0,
    val customerName: String? = null,
    val note: String? = null,
    val createdAt: Long,
    val extraChargesJson: String? = null,
    /**
     * The saved [Customer] this order was held for, when one was picked
     * (null for a free-typed name, or an order held before v7). Lets held
     * orders be found by the customer's phone number, and keeps the link
     * when the order is resumed and sold.
     */
    val customerId: Long? = null,
    /**
     * What a bill amount offer took off when this was saved, apart from
     * [orderDiscount], so the list and the print show the same total. Worked
     * out again when it is opened.
     */
    val billOffer: Double? = null
)

/**
 * One payment received against a credit / due sale after the sale was made.
 * The sale's own [Sale.amountPaid] and [Sale.dueAmount] are still updated
 * (the due list and reports read those); this row records when, how and by
 * whom the money came in, so it can be listed on the bill and printed as a
 * money receipt. Payments recorded before v7 have no row: they only show in
 * the sale's [Sale.amountPaid].
 */
@Entity(
    tableName = "due_payments",
    foreignKeys = [
        ForeignKey(
            entity = Sale::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["saleId"])]
)
data class DuePayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    /** Money-receipt number printed on the receipt, e.g. "PAY-000012". */
    val receiptNo: String? = null,
    val amount: Double,
    /** What was still due on the sale just before this payment. */
    val dueBefore: Double,
    val paymentMethod: String? = null,
    /** Which bank, when [paymentMethod] is a bank transfer. */
    val bankName: String? = null,
    val note: String? = null,
    val staffId: Long? = null,
    val staffName: String? = null,
    val createdAt: Long,
    /** The payment charge the customer paid on top of [amount]; it doesn't count against the due. */
    val charge: Double? = null
)

@Entity(
    tableName = "refunds",
    foreignKeys = [
        ForeignKey(
            entity = Sale::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["saleId"])]
)
data class Refund(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    /**
     * What the customer got for the returned goods, after any partial amount
     * or percentage deduction. It is [dueCancelled] + [exchangeCredit] +
     * [cashBack]; all three are null on a refund made before v8.
     */
    val amount: Double,
    val note: String? = null,
    val createdAt: Long,
    /** Money handed back to the customer. */
    val cashBack: Double? = null,
    /** Taken off what was still unpaid on the bill. */
    val dueCancelled: Double? = null,
    /** Used to pay for new items in an exchange, on bill [exchangeInvoiceNo]. */
    val exchangeCredit: Double? = null,
    val exchangeInvoiceNo: String? = null,
    /** How [cashBack] was handed over. */
    val paymentMethod: String? = null,
    val bankName: String? = null,
    val staffName: String? = null,
    /**
     * The bill's extra charges handed back so far, this return included, so a
     * later one can't give them again. Null on a return made before v10.
     */
    val chargesBackToDate: Double? = null,
    /**
     * What the goods put back into stock had cost the shop. Reports take
     * [amount] off sales and this off the cost of goods. Every return on this
     * phone has it (older ones are filled in, see AppDatabase.costBackSql); it
     * is null only in a day file from an outlet running a version before v11,
     * and such a return is not deducted.
     */
    val costBack: Double? = null
)

@Entity(
    tableName = "refund_items",
    foreignKeys = [
        ForeignKey(
            entity = Refund::class,
            parentColumns = ["id"],
            childColumns = ["refundId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SaleItem::class,
            parentColumns = ["id"],
            childColumns = ["saleItemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["refundId"]), Index(value = ["saleItemId"])]
)
data class RefundItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val refundId: Long,
    val saleItemId: Long,
    val productId: Long?,
    val productName: String,
    val quantity: Double,
    val amount: Double
)

/** A local, on-device staff login — a 4-digit PIN, never an internet account. */
@Entity(tableName = "staff_users")
data class StaffUser(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pin: String,
    val role: String = "CASHIER", // "ADMIN" or "CASHIER"
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Comma-separated list of extra permission keys this CASHIER is
     * granted beyond basic selling (see Permissions.kt) — ignored for an
     * ADMIN, who always has everything. Empty by default: a brand-new
     * staff account starts with only the Sell screen.
     */
    val permissions: String = ""
)

/**
 * Money this shop owes someone else — a supplier, a landlord, another
 * shop that covered stock for us — tracked independently of sales, since
 * a shop can owe money without ever having sold anything. Mirrors how
 * [Sale.dueAmount] tracks what customers owe us, just in the other
 * direction.
 */
@Entity(tableName = "payables")
data class Payable(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val payeeName: String,
    val totalAmount: Double,
    val paidAmount: Double = 0.0,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isSettled: Boolean = false
)

/**
 * A customer pays something up front for an item that isn't in stock yet
 * (or won't be bought in-shop at all right now) — distinct from a [Sale]
 * because no stock moves and no sale completes until the order is
 * fulfilled. Can later be turned into a real sale once the stock is in.
 */
@Entity(tableName = "advance_orders")
data class AdvanceOrder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderNo: String,
    val customerName: String,
    val customerId: Long? = null,
    val itemsDescription: String,
    val totalEstimate: Double,
    val advanceAmount: Double,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "PENDING", // PENDING, FULFILLED, CANCELLED
    /** Advance money handed back to the customer; null while none was. */
    val givenBackAmount: Double? = null,
    val givenBackAt: Long? = null,
    /** How the advance was paid; null on orders from before this was asked. */
    val paymentMethod: String? = null,
    val bankName: String? = null,
    /** The payment charge paid on top of [advanceAmount]; it is not part of the advance held. */
    val charge: Double? = null
)

/**
 * A price quote for someone who just wants to know "how much would this
 * cost" without buying right now. Deliberately separate from [Sale]: it
 * never touches stock, payments, or reports — it's just a saved
 * calculation you can show, share, or later turn into a real sale by
 * loading it back into the cart. [linesJson] uses the same line-item
 * shape as [HeldOrder] (see HeldOrderCodec).
 */
@Entity(tableName = "quotations")
data class Quotation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val quoteNo: String,
    val linesJson: String,
    val orderDiscount: Double = 0.0,
    val customerName: String? = null,
    val note: String? = null,
    val createdAt: Long,
    val extraChargesJson: String? = null,
    /**
     * The saved [Customer] this quote was made for, when one was picked
     * (null for a free-typed name). Lets quotations be found by the
     * customer's phone number, and keeps the link when a quote is turned
     * into a real sale.
     */
    val customerId: Long? = null,
    /**
     * What a bill amount offer took off when this was saved, apart from
     * [orderDiscount], so the list and the print show the same total. Worked
     * out again when it is opened.
     */
    val billOffer: Double? = null
)

/**
 * Money that came in without any bill or sale behind it — a service charge,
 * commission, an old debt that was never on the app, and so on. It is not a
 * sale, so Reports list it on its own and leave sales and profit alone. Its
 * receipt number is made from [id].
 */
@Entity(tableName = "money_in")
data class MoneyIn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    /** Who the money came from. */
    val receivedFrom: String? = null,
    val phone: String? = null,
    /** What the money is for. */
    val reason: String? = null,
    val paymentMethod: String? = null,
    /** Which bank, when [paymentMethod] is a bank transfer. */
    val bankName: String? = null,
    val note: String? = null,
    val staffName: String? = null,
    val createdAt: Long,
    /** The payment charge paid on top of [amount]. */
    val charge: Double? = null
)

/**
 * An item taken from another shop (or person) and owed back to them, either
 * as money or as the same item. A cart line marked "sourced from another
 * shop" makes one of these when it is sold; it can also be added by hand.
 * It is linked to its bill by invoice number only (no foreign key), so
 * restoring or changing sales never deletes what is owed.
 */
@Entity(tableName = "borrowed_items")
data class BorrowedItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shopName: String,
    val itemName: String,
    val quantity: Double,
    val unit: String = "pcs",
    /** What we owe them in money for all of it; 0 while no price is agreed. */
    val amountOwed: Double = 0.0,
    val paidAmount: Double = 0.0,
    /** The bill it was sold on, when it came from the cart. */
    val invoiceNo: String? = null,
    val note: String? = null,
    val createdAt: Long,
    /** Null while still open. */
    val settledAt: Long? = null,
    /** [SETTLED_PAID] or [SETTLED_RETURNED]; null while still open. */
    val settledBy: String? = null
) {
    companion object {
        const val SETTLED_PAID = "PAID"
        const val SETTLED_RETURNED = "RETURNED"
    }
}
