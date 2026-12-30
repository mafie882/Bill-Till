package com.billtill.app.util

import com.billtill.app.data.PaymentOptions
import com.billtill.app.data.received
import com.billtill.app.receipt.BillData
import com.billtill.app.receipt.BillOutput
import com.billtill.app.receipt.DocData
import com.billtill.app.receipt.DocKind
import com.billtill.app.receipt.ReceiptRenderer
import com.billtill.app.receipt.ReceiptTemplate
import com.billtill.app.receipt.TemplateStore
import com.billtill.app.i18n.docStr
import com.billtill.app.R
import com.billtill.app.i18n.StoredText
import android.content.Context
import com.billtill.app.data.dueClearedByReturns
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.MoneyIn
import com.billtill.app.data.entity.Sale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * A one-off money receipt: the deposit on an advance order, a payment received later against a due
 * bill, or money received without a sale. Not a bill: there are no item lines, just who paid, for
 * what, how much and what's left. Each is laid out by its own design (bill designer → the paper
 * chooser at the top), which reads [fields] by name through {{placeholders}}.
 */
data class MoneyReceipt(
    /** Printed big at the top, e.g. "ADVANCE RECEIPT". */
    val title: String,
    val number: String,
    val createdAt: Long,
    val customerName: String?,
    val staffName: String?,
    /** The amount taken on this receipt, spelled out when "amount in words" is on. */
    val amountReceived: Double,
    /** Closing line, e.g. "BALANCE DUE: ৳500.00"; null for none. */
    val status: String?,
    val statusIsDue: Boolean = false,
    val note: String? = null,
    /** Which paper's design lays it out. */
    val kind: DocKind = DocKind.MONEY_IN_RECEIPT,
    /**
     * This receipt's own lines, already formatted, by placeholder name ("order_total", "received_now", …).
     * A blank value hides the line that shows it.
     */
    val fields: Map<String, String> = emptyMap(),
    /** The bill it belongs to was voided, so it prints marked as such. */
    val voided: Boolean = false
) : java.io.Serializable // kept while the phone is turned

/** Payment method as shown: "Bank transfer (DBBL)", "Cash", … in the screen's language, or the bill's when [onBill]. */
fun paymentLabel(method: String?, bankName: String?, onBill: Boolean = false): String {
    val m = StoredText.paymentMethod(method?.ifBlank { null } ?: "Cash", onBill)
    return if (!bankName.isNullOrBlank()) "$m (${bankName.trim()})" else m
}

/** What a payment's charge is called: its bank, or else the method. */
fun chargeName(method: String?, bankName: String?, onBill: Boolean = false): String =
    if (PaymentOptions.pricedByDetail(method.orEmpty()) && !bankName.isNullOrBlank()) bankName.trim()
    else StoredText.paymentMethod(method?.ifBlank { null } ?: "Cash", onBill)

/** "bKash charge", in the bill's language: what is printed and saved on a bill. */
fun chargeLabel(method: String?, bankName: String?): String =
    docStr(R.string.payment_charge_label, chargeName(method, bankName, onBill = true))

/** The charge lines of a money receipt; all blank, so hidden, when there was no charge. */
private fun chargeFields(charge: Double?, total: Double, method: String?, bankName: String?): Map<String, String> {
    val has = (charge ?: 0.0) > 0.0
    return mapOf(
        "charge_label" to if (has) chargeLabel(method, bankName) else "",
        "charge" to if (has) Money.format(charge ?: 0.0) else "",
        "total_paid" to if (has) Money.format(total) else ""
    )
}

object MoneyReceipts {

    fun advanceOrder(order: AdvanceOrder): MoneyReceipt {
        val hasTotal = order.totalEstimate > 0.0
        val balance = (order.totalEstimate - order.advanceAmount).coerceAtLeast(0.0)
        val balanceDue = hasTotal && balance > 0.009
        val status = when (order.status) {
            "FULFILLED" -> docStr(R.string.doc_order_fulfilled)
            "CANCELLED" -> docStr(R.string.doc_order_cancelled)
            else -> if (balanceDue) docStr(R.string.doc_balance_due_line, Money.format(balance)) else docStr(R.string.doc_advance_received)
        }
        return MoneyReceipt(
            title = docStr(R.string.doc_advance_receipt),
            number = order.orderNo,
            createdAt = order.createdAt,
            customerName = order.customerName,
            staffName = null,
            amountReceived = order.received(),
            // Money already handed back is said on the paper, whatever became of the order.
            status = order.givenBackAmount?.takeIf { it > 0.0 }
                ?.let { status + "\n" + docStr(R.string.doc_given_back_line, Money.format(it)) } ?: status,
            statusIsDue = order.status == "PENDING" && balanceDue,
            note = order.note,
            kind = DocKind.ADVANCE_RECEIPT,
            fields = mapOf(
                "order" to order.itemsDescription,
                "order_total" to if (hasTotal) Money.format(order.totalEstimate) else "",
                "advance" to Money.format(order.advanceAmount),
                // A cancelled or fulfilled order has nothing left to ask for.
                "balance_to_pay" to if (hasTotal && order.status == "PENDING") Money.format(balance) else "",
                "paid_by" to (order.paymentMethod?.let { paymentLabel(it, order.bankName, onBill = true) }.orEmpty())
            ) + chargeFields(order.charge, order.received(), order.paymentMethod, order.bankName)
        )
    }

    /** A receipt for money received without a bill or sale. */
    fun moneyIn(entry: MoneyIn): MoneyReceipt = MoneyReceipt(
        title = docStr(R.string.doc_money_receipt),
        number = String.format(Locale.US, "IN-%06d", entry.id),
        createdAt = entry.createdAt,
        // Its own line in the design, so it prints even with customer names switched off.
        customerName = null,
        staffName = entry.staffName,
        amountReceived = entry.received(),
        status = docStr(R.string.doc_received_status),
        note = entry.note,
        kind = DocKind.MONEY_IN_RECEIPT,
        fields = mapOf(
            "received_from" to entry.receivedFrom.orEmpty(),
            "received_phone" to entry.phone.orEmpty(),
            "reason" to entry.reason.orEmpty(),
            "paid_by" to paymentLabel(entry.paymentMethod, entry.bankName, onBill = true),
            "amount_received" to Money.format(entry.amount)
        ) + chargeFields(entry.charge, entry.received(), entry.paymentMethod, entry.bankName)
    )

    /** A receipt for [payment], one of the payments received later against [sale]. */
    fun duePayment(sale: Sale, payment: DuePayment): MoneyReceipt {
        val dueAfter = (payment.dueBefore - payment.amount).coerceAtLeast(0.0)
        val paidBefore = (sale.total - payment.dueBefore).coerceAtLeast(0.0)
        val stillDue = dueAfter > 0.009
        return MoneyReceipt(
            title = docStr(R.string.doc_payment_receipt),
            number = payment.receiptNo ?: "PAY-${payment.id}",
            createdAt = payment.createdAt,
            customerName = sale.customerName,
            staffName = payment.staffName,
            amountReceived = payment.received(),
            status = when {
                sale.isVoided -> docStr(R.string.doc_void)
                stillDue -> docStr(R.string.doc_balance_due_line, Money.format(dueAfter))
                else -> docStr(R.string.doc_bill_fully_paid)
            },
            statusIsDue = stillDue && !sale.isVoided,
            note = payment.note,
            kind = DocKind.DUE_RECEIPT,
            fields = mapOf(
                "for_bill" to sale.invoiceNo,
                "bill_date" to DateFmt.billFull(sale.createdAt),
                "paid_by" to paymentLabel(payment.paymentMethod, payment.bankName, onBill = true),
                "bill_total" to Money.format(sale.total),
                // After a return, part of the old due was cleared without being paid.
                "paid_before_label" to
                    if (sale.dueClearedByReturns() > 0) docStr(R.string.doc_paid_or_returned) else docStr(R.string.doc_paid_before),
                "paid_before" to Money.format(paidBefore),
                "due_before" to Money.format(payment.dueBefore),
                "received_now" to Money.format(payment.amount),
                "balance_due" to Money.format(dueAfter)
            ) + chargeFields(payment.charge, payment.received(), payment.paymentMethod, payment.bankName),
            voided = sale.isVoided
        )
    }
}

/** A money receipt through its design: on the thermal printer, as text, or on a full page. Call from the main thread. */
object MoneyReceiptRender {

    private fun renderer(context: Context, r: MoneyReceipt) = ReceiptRenderer(DocData.moneyReceipt(context, r))

    /** The saved design; one that shows no charge gets the lines when this receipt has one. */
    private fun template(context: Context, r: MoneyReceipt): ReceiptTemplate {
        val saved = TemplateStore.load(context, r.kind)
        if (r.fields["charge"].isNullOrBlank()) return saved
        return saved.withChargeLines(listOf("{{charge_label}}||{{charge}}", docStr(R.string.total_paid) + "||{{total_paid}}"))
    }

    /** The renderer and design for the on-screen preview. */
    fun forPreview(context: Context, r: MoneyReceipt): Pair<ReceiptRenderer, ReceiptTemplate> =
        renderer(context, r) to template(context, r)

    /** Plain text, for the share sheet (WhatsApp, SMS, …): the lines the design prints. */
    fun text(context: Context, r: MoneyReceipt): String =
        renderer(context, r).plainText(template(context, r))

    /**
     * ESC/POS bytes for a 58 mm / 80 mm Bluetooth thermal printer: the design, sent as a picture.
     * The receipt's data is built on the calling (main) thread, like [BillOutput.thermal]; the
     * drawing and the raster run off it.
     */
    suspend fun thermal(context: Context, r: MoneyReceipt): ByteArray {
        val renderer = renderer(context, r)
        val design = template(context, r)
        return withContext(Dispatchers.Default) { BillOutput.thermalBytes(renderer, design) }
    }

    /** Prints the design on a full page (any printer, or "Save as PDF"). */
    fun printA4(context: Context, r: MoneyReceipt) =
        BillOutput.printDesign(context, r.number, renderer(context, r), template(context, r))

    /** Writes the design as a PDF and opens the share sheet. */
    suspend fun sharePdf(context: Context, r: MoneyReceipt) =
        BillOutput.shareDesignPdf(context, r.number, renderer(context, r), template(context, r))
}
