package com.billtill.app.receipt

import androidx.annotation.StringRes
import com.billtill.app.R

/** What every money receipt can show. A top-level value: an enum's entries are built before its companion. */
private val MONEY_COMMON = listOf(
    "shop_name", "address", "phone", "title", "receipt_no", "date", "date_only", "time",
    "customer_name", "staff_name", "total_in_words", "status", "note", "footer",
    "charge_label", "charge", "total_paid"
)

/**
 * The papers the bill designer can lay out. Each has its own saved design, its own starting
 * layout and its own fields (placeholders); the sale bill is the original.
 */
enum class DocKind(
    @StringRes val label: Int,
    /** Where the saved design lives in the settings; null for the sale bill, which keeps its old key. */
    val settingKey: String?,
    /** The {{placeholders}} the text editor offers for this paper. */
    val placeholders: List<String>,
    /** The sample papers the designer can preview it with (the sale bill has its own list). */
    val previews: List<PreviewScenario>
) {
    SALE_BILL(
        R.string.doc_kind_bill, null, BillData.PLACEHOLDERS,
        PreviewScenario.entries - listOf(PreviewScenario.SAMPLE, PreviewScenario.BALANCE)
    ),
    ADVANCE_RECEIPT(
        R.string.doc_kind_advance, "receipt_template_advance",
        MONEY_COMMON + listOf("order", "order_total", "advance", "balance_to_pay", "paid_by"),
        listOf(PreviewScenario.SAMPLE, PreviewScenario.BALANCE, PreviewScenario.BANGLA)
    ),
    DUE_RECEIPT(
        R.string.doc_kind_due_payment, "receipt_template_due_payment",
        MONEY_COMMON + listOf(
            "for_bill", "bill_date", "paid_by", "bill_total", "paid_before_label", "paid_before",
            "due_before", "received_now", "balance_due"
        ),
        listOf(PreviewScenario.SAMPLE, PreviewScenario.BALANCE, PreviewScenario.BANGLA)
    ),
    MONEY_IN_RECEIPT(
        R.string.doc_kind_money_in, "receipt_template_money_in",
        MONEY_COMMON + listOf("received_from", "received_phone", "reason", "paid_by", "amount_received"),
        listOf(PreviewScenario.SAMPLE, PreviewScenario.BANGLA)
    ),
    QUOTATION(
        R.string.doc_kind_quotation, "receipt_template_quotation",
        listOf(
            "shop_name", "address", "phone", "quote_no", "date", "date_only", "time", "customer_name",
            "subtotal", "discount", "tax", "grand_total", "total_in_words", "item_count", "total_qty", "note", "footer"
        ),
        listOf(PreviewScenario.SAMPLE, PreviewScenario.BANGLA)
    );

    /** Money receipts: advance, due payment and money in. */
    val isMoneyReceipt: Boolean get() = this == ADVANCE_RECEIPT || this == DUE_RECEIPT || this == MONEY_IN_RECEIPT

    /** The ready-made layouts only exist for the sale bill. */
    val hasLayouts: Boolean get() = this == SALE_BILL

    /** Papers with a list of items (and so an items table and counts). */
    val hasItems: Boolean get() = this == SALE_BILL || this == QUOTATION

    /** The placeholder holding this paper's number: what a barcode or QR code can carry. */
    val idField: String
        get() = when (this) {
            SALE_BILL -> "invoice_no"
            QUOTATION -> "quote_no"
            else -> "receipt_no"
        }

}
