package com.billtill.app.receipt

import com.billtill.app.data.money
import com.billtill.app.data.entity.Refund
import com.billtill.app.data.moneyRefunded
import com.billtill.app.util.chargeLabel
import com.billtill.app.data.paymentParts
import com.billtill.app.i18n.docStr
import com.billtill.app.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.dueClearedByReturns
import com.billtill.app.data.moneyAtSale
import com.billtill.app.data.settledLabel
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.NumberToWords
import com.billtill.app.util.paymentLabel
import com.billtill.app.util.qtyText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything one bill prints, already formatted. Build it on the main thread
 * (it uses the shared date formatters); drawing it can happen anywhere.
 * A line's internal "sourced from" note is deliberately not carried over.
 */
class BillData(
    /** Placeholder name to text; blank means "nothing to show". */
    val values: Map<String, String>,
    val items: List<Item>,
    /** Subtotal, discount, tax, charges and round-off, under the items. */
    val summary: List<Pair<String, String>>,
    val logo: Bitmap?,
    /** A voided bill prints marked as such, whatever the design. */
    val voided: Boolean = false,
    /** Which "show only when" conditions this bill meets (see [BillRules]). */
    val tags: Set<ShowWhen> = setOf(ShowWhen.ALWAYS)
) {
    /** [qty] and [price] are the same figures as [detail], apart, for the items table's columns. */
    data class Item(
        val name: String,
        val detail: String,
        val total: String,
        val note: String?,
        val qty: String = "",
        val price: String = ""
    )

    /** Whether a block waiting for [condition] prints on this bill. */
    fun shows(condition: ShowWhen): Boolean = BillRules.shows(condition, tags)

    /**
     * Fills the placeholders. A line whose placeholders all come out blank is
     * dropped, so "Customer: {{customer_name}}" disappears without a customer.
     */
    fun resolve(content: String): String = content.split('\n').mapNotNull { line ->
        val known = PLACEHOLDER.findAll(line).map { it.groupValues[1] }.filter { it in values }.toList()
        if (known.isNotEmpty() && known.all { values[it].isNullOrBlank() }) null
        else PLACEHOLDER.replace(line) { values[it.groupValues[1]] ?: it.value }
    }.joinToString("\n")

    companion object {
        private val PLACEHOLDER = Regex("\\{\\{\\s*([a-z_]+)\\s*\\}\\}")

        /** Offered as chips in the designer's text editor. */
        val PLACEHOLDERS = listOf(
            "shop_name", "address", "phone", "invoice_no", "date", "customer_name", "staff_name",
            "grand_total", "total_in_words", "paid_amount", "due_amount", "qr_payload",
            "payments", "payment_method", "change", "refunded", "payment_status", "footer",
            "subtotal", "discount", "tax", "item_count", "total_qty", "date_only", "time", "note"
        )

        fun of(
            context: Context,
            sale: Sale,
            items: List<SaleItem>,
            duePayments: List<DuePayment>,
            logo: Bitmap? = loadLogo(context),
            /** The bill's returns; needed to tell an exchange from money handed back. */
            refunds: List<Refund> = emptyList()
        ): BillData {
            // "||" splits a line into left and right, so typed data must not contain it.
            fun clean(s: String?) = s.orEmpty().replace("||", "|")
            fun shown(on: Boolean, s: String?) = if (on) clean(s) else ""

            fun label(m: String, bank: String?) = clean(paymentLabel(m, bank, onBill = true))
            val method = sale.paymentParts(sale.amountPaid)
                .map { label(it.method, it.bankName) }.distinct().joinToString(" + ")
            val showNotes = SettingsPrefs.showItemNotesOnBill(context)
            val shopName = clean(SettingsPrefs.businessName(context)).ifBlank { "Bill Till" }

            val exchanged = sale.exchangeCredit ?: 0.0
            val atSale = sale.moneyAtSale(duePayments)
            val advance = sale.advanceCredit ?: 0.0
            val returnedIntoExchange = refunds.sumOf { it.exchangeCredit ?: 0.0 }
            val handedBack = sale.moneyRefunded(returnedIntoExchange)
            val showAtSale = atSale > 0.009 || (exchanged <= 0 && advance <= 0)
            val payments = buildList {
                if (exchanged > 0) add(docStr(R.string.doc_exchange_credit, clean(sale.exchangeForInvoice)) + "||" + Money.format(exchanged))
                if (advance > 0) add(docStr(R.string.doc_advance_used, clean(sale.advanceOrderNo)) + "||" + Money.format(advance))
                // A split bill has a line for each method.
                val wording = if (duePayments.isEmpty()) R.string.paid_method else R.string.paid_at_sale
                if (showAtSale) sale.paymentParts(atSale).forEach {
                    add(docStr(wording, label(it.method, it.bankName)) + "||" + Money.format(it.amount))
                }
                if (duePayments.isNotEmpty()) {
                    add(docStr(R.string.due_payments_received) + ":")
                    duePayments.forEach { p ->
                        add("  ${DateFmt.billDay(p.createdAt)}||${Money.format(p.amount)}")
                        val by = listOfNotNull(
                            paymentLabel(p.paymentMethod, p.bankName, onBill = true), p.receiptNo,
                            p.staffName?.let { docStr(R.string.received_by_name, it) }
                        )
                        add("    " + clean(by.joinToString(" ")))
                        p.charge?.takeIf { it > 0.0 }?.let {
                            add("    " + clean(chargeLabel(p.paymentMethod, p.bankName)) + "||" + Money.format(it))
                        }
                    }
                    add(docStr(R.string.total_paid) + "||" + Money.format(sale.amountPaid))
                }
                if (sale.dueClearedByReturns() > 0) {
                    add(docStr(R.string.due_cleared_return) + "||-" + Money.format(sale.dueClearedByReturns()))
                }
                if (returnedIntoExchange > 0.009) {
                    add(docStr(R.string.doc_return_used_exchange) + "||-" + Money.format(returnedIntoExchange))
                }
            }.joinToString("\n")

            // Offers on the lines and the order discount show as one discount, so
            // the item amounts add up to the subtotal printed above it.
            val discount = money(sale.discountAmount + items.sumOf { it.lineDiscount })

            val values = mapOf(
                "shop_name" to shopName,
                "address" to shown(SettingsPrefs.showBusinessAddressOnBill(context), SettingsPrefs.businessAddress(context)),
                "phone" to shown(SettingsPrefs.showBusinessPhoneOnBill(context), SettingsPrefs.businessPhone(context)),
                "invoice_no" to sale.invoiceNo,
                "date" to DateFmt.billFull(sale.createdAt),
                "customer_name" to shown(SettingsPrefs.showCustomerNameOnBill(context), sale.customerName),
                "staff_name" to shown(SettingsPrefs.showStaffNameOnBill(context), sale.staffName),
                "grand_total" to Money.format(sale.total),
                "total_in_words" to shown(SettingsPrefs.showAmountInWordsOnBill(context), NumberToWords.amountInWords(sale.total, onBill = true)),
                "paid_amount" to Money.format(sale.amountPaid),
                "due_amount" to if (sale.isPaid || sale.isVoided) "" else Money.format(sale.dueAmount),
                "qr_payload" to qrPayload(shopName, sale),
                "payments" to payments,
                "payment_method" to method,
                "change" to if (sale.changeDue > 0) Money.format(sale.changeDue) else "",
                "refunded" to if (handedBack > 0) "-" + Money.format(handedBack) else "",
                "payment_status" to when {
                    sale.isVoided -> docStr(R.string.doc_void)
                    sale.isPaid -> sale.settledLabel(onBill = true)
                    else -> ""
                },
                "footer" to clean(SettingsPrefs.footerMessage(context)),
                "subtotal" to Money.format(sale.subTotal),
                "discount" to if (discount > 0) "-" + Money.format(discount) else "",
                "tax" to if (sale.taxAmount > 0) Money.format(sale.taxAmount) else "",
                "item_count" to items.size.toString(),
                "total_qty" to items.sumOf { it.quantity }.qtyText(),
                "date_only" to DateFmt.billDay(sale.createdAt),
                "time" to DateFmt.billTime(sale.createdAt),
                // The additional information typed in the cart; blank for none.
                "note" to clean(sale.note).trim()
            )

            val tags = BillRules.tags(
                voided = sale.isVoided,
                paid = sale.isPaid,
                hasDiscount = discount > 0,
                hasRefund = sale.refundedAmount > 0,
                hasCustomer = values.getValue("customer_name").isNotBlank()
            )

            val summary = buildList {
                add(docStr(R.string.subtotal) to Money.format(sale.subTotal))
                if (discount > 0) add(docStr(R.string.discount) to "-" + Money.format(discount))
                add(docStr(R.string.tax) to Money.format(sale.taxAmount))
                ChargeCodec.decode(sale.extraChargesJson).forEach { add(clean(it.label) to Money.format(it.amount)) }
                if (sale.roundOffAdjustment != 0.0) {
                    val sign = if (sale.roundOffAdjustment > 0) "+" else ""
                    add(docStr(R.string.round_off) to sign + Money.format(sale.roundOffAdjustment))
                }
            }

            val lines = items.map {
                Item(
                    name = clean(it.productName),
                    detail = "${it.quantity.qtyText()}${clean(it.unit)} x ${Money.format(it.unitPrice)}",
                    total = Money.format(it.quantity * it.unitPrice),
                    note = shown(showNotes, it.note).ifBlank { null },
                    qty = "${it.quantity.qtyText()}${clean(it.unit)}",
                    price = Money.format(it.unitPrice)
                )
            }
            return BillData(values, lines, summary, logo, voided = sale.isVoided, tags = tags)
        }

        /** A made-up sale for the designer preview, with this shop's real details and settings. */
        fun sample(context: Context, logo: Bitmap? = loadLogo(context)): BillData = of(
            context,
            Sale(
                invoiceNo = "INV-000123-482", createdAt = System.currentTimeMillis(),
                subTotal = 1250.0, discountAmount = 50.0, total = 1200.0, amountPaid = 1000.0,
                dueAmount = 200.0, isPaid = false, customerName = docStr(R.string.doc_sample_customer), staffName = docStr(R.string.doc_sample_staff),
                note = docStr(R.string.additional_info)
            ),
            listOf(
                SaleItem(saleId = 0, productId = null, productName = docStr(R.string.doc_sample_item), quantity = 2.0, unitPrice = 500.0, note = docStr(R.string.doc_sample_item_note)),
                SaleItem(saleId = 0, productId = null, productName = docStr(R.string.doc_sample_item_other), quantity = 1.0, unitPrice = 250.0)
            ),
            emptyList(),
            logo
        )

        private fun qrPayload(shopName: String, sale: Sale): String {
            val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(sale.createdAt))
            val total = String.format(Locale.US, "%.2f", sale.total)
            val due = String.format(Locale.US, "%.2f", sale.dueAmount)
            val status = if (sale.isVoided) "VOID" else "Due $due"
            return "$shopName\n${sale.invoiceNo}\n$date\nTotal $total\n$status"
        }

        /** The shop logo, scaled down and turned upright, or null if none is set. */
        fun loadLogo(context: Context): Bitmap? {
            val path = SettingsPrefs.businessLogoPath(context) ?: return null
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1152) sample *= 2
                val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return null
                val degrees = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (degrees == 0f) bitmap else Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true
                )
            }.getOrNull()
        }
    }
}
