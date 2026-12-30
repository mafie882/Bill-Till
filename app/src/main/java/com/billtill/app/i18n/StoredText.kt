package com.billtill.app.i18n

import com.billtill.app.i18n.str
import com.billtill.app.R
import com.billtill.app.data.outlets.SharedStock
import com.billtill.app.data.repository.STOCK_NOTE_PRODUCT_EDIT
import com.billtill.app.data.repository.STOCK_REASON_ADJUSTMENT

/**
 * Some values are saved as fixed English words (payment method, stock reason,
 * order status), and reports, backups and outlet files compare them. They
 * stay that way in the database; these functions translate them for display.
 * Anything unrecognised is shown as it is.
 */
object StoredText {

    /** "Cash", "Card", "Bank transfer", "Mobile payment", "Cheque" or "Other"; the owner's own are shown as typed. */
    fun paymentMethod(stored: String, onBill: Boolean = false): String {
        val id = when (stored) {
            "Cash" -> R.string.pay_cash
            "Card" -> R.string.pay_card
            "Bank transfer" -> R.string.pay_bank
            "Mobile payment" -> R.string.pay_mobile
            "Cheque" -> R.string.pay_cheque
            "Other" -> R.string.pay_other
            "Advance" -> R.string.pay_advance
            else -> return stored
        }
        return if (onBill) docStr(id) else str(id)
    }

    /** A grouping key from the reports: a method, or "Bank transfer (X Bank)". */
    fun paymentKey(key: String): String {
        val bank = key.indexOf(" (")
        return if (bank < 0) paymentMethod(key) else paymentMethod(key.substring(0, bank)) + key.substring(bank)
    }

    fun stockReason(stored: String): String = when (stored) {
        "Sale" -> str(R.string.reason_sale)
        "Return" -> str(R.string.reason_return)
        "Restock" -> str(R.string.reason_restock)
        "Void" -> str(R.string.reason_void)
        SharedStock.REASON_OUTLET -> str(R.string.reason_outlet)
        SharedStock.REASON_SYNC -> str(R.string.reason_sync)
        SharedStock.REASON_OPENING -> str(R.string.reason_opening_stock)
        STOCK_REASON_ADJUSTMENT -> str(R.string.reason_adjustment)
        else -> stored
    }

    /** Why a count was corrected. */
    fun countReason(stored: String): String = when (stored) {
        "Stock count" -> str(R.string.count_stock_count)
        "Damaged" -> str(R.string.count_damaged)
        "Lost / stolen" -> str(R.string.count_lost)
        "Expired" -> str(R.string.count_expired)
        "Other" -> str(R.string.count_other)
        STOCK_NOTE_PRODUCT_EDIT -> str(R.string.count_product_edit)
        else -> stored
    }

    /**
     * A stock movement's note. The app writes "Invoice X", "Return on X" and
     * "<count reason>: what was typed"; a restock note is the person's own words.
     */
    fun movementNote(reason: String, note: String): String = when {
        reason == "Sale" && note.startsWith("Invoice ") ->
            str(R.string.note_invoice, note.removePrefix("Invoice "))
        reason == "Return" && note.startsWith("Return on ") ->
            str(R.string.note_return_on, note.removePrefix("Return on "))
        // What returns wrote before they could be partial or exchanged.
        reason == "Return" && note.startsWith("Refund of ") ->
            str(R.string.note_refund_of, note.removePrefix("Refund of "))
        reason == "Void" && note.startsWith("Void of ") ->
            str(R.string.note_void_of, note.removePrefix("Void of "))
        reason == SharedStock.REASON_SYNC && note.startsWith("Catalog ") ->
            str(R.string.note_catalog_of, note.removePrefix("Catalog "))
        reason == STOCK_REASON_ADJUSTMENT -> {
            val cut = note.indexOf(": ")
            if (cut < 0) countReason(note) else countReason(note.substring(0, cut)) + note.substring(cut)
        }
        else -> note
    }

    fun orderStatus(stored: String): String = when (stored) {
        "PENDING" -> str(R.string.status_pending)
        "FULFILLED" -> str(R.string.status_fulfilled)
        "CANCELLED" -> str(R.string.status_cancelled)
        else -> stored
    }
}
