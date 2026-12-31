package com.billtill.app.receipt

import com.billtill.app.data.ChargedLine
import com.billtill.app.data.money
import android.content.Context
import android.graphics.Bitmap
import com.billtill.app.R
import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeType
import com.billtill.app.data.HeldLineDto
import com.billtill.app.data.SettingsPrefs
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.DuePayment
import com.billtill.app.data.entity.MoneyIn
import com.billtill.app.data.entity.Quotation
import com.billtill.app.data.entity.Sale
import com.billtill.app.i18n.docStr
import com.billtill.app.util.DateFmt
import com.billtill.app.util.Money
import com.billtill.app.util.MoneyReceipt
import com.billtill.app.util.MoneyReceipts
import com.billtill.app.util.NumberToWords
import com.billtill.app.util.qtyText

/**
 * What a money receipt or a quotation prints, filled in for the bill designer's {{placeholders}}.
 * The sale bill has its own, in [BillData.of]. Build on the main thread (shared date formatters).
 */
object DocData {

    // "||" splits a line into left and right, so typed data must not contain it.
    private fun clean(s: String?) = s.orEmpty().replace("||", "|")
    private fun shown(on: Boolean, s: String?) = if (on) clean(s) else ""

    /** The shop's own lines, which every paper has. */
    private fun shop(context: Context): Map<String, String> = mapOf(
        "shop_name" to clean(SettingsPrefs.businessName(context)).ifBlank { "Bill Till" },
        "address" to shown(SettingsPrefs.showBusinessAddressOnBill(context), SettingsPrefs.businessAddress(context)),
        "phone" to shown(SettingsPrefs.showBusinessPhoneOnBill(context), SettingsPrefs.businessPhone(context)),
        "footer" to clean(SettingsPrefs.footerMessage(context))
    )

    private fun dates(millis: Long) = mapOf(
        "date" to DateFmt.billFull(millis),
        "date_only" to DateFmt.billDay(millis),
        "time" to DateFmt.billTime(millis)
    )

    fun moneyReceipt(context: Context, r: MoneyReceipt, logo: Bitmap? = BillData.loadLogo(context)): BillData {
        val customer = shown(SettingsPrefs.showCustomerNameOnBill(context), r.customerName)
        val values = shop(context) + dates(r.createdAt) + mapOf(
            "title" to clean(r.title),
            "receipt_no" to clean(r.number),
            "customer_name" to customer,
            "staff_name" to shown(SettingsPrefs.showStaffNameOnBill(context), r.staffName),
            "total_in_words" to shown(
                SettingsPrefs.showAmountInWordsOnBill(context),
                NumberToWords.amountInWords(r.amountReceived, onBill = true)
            ),
            "status" to clean(r.status),
            "note" to clean(r.note).trim()
        ) + r.fields.mapValues { clean(it.value) }
        // The status line is drawn one way when money is still owed and another when it is settled.
        val tags = buildSet {
            add(ShowWhen.ALWAYS)
            add(if (r.statusIsDue) ShowWhen.DUE else ShowWhen.PAID)
            if (customer.isNotBlank()) add(ShowWhen.HAS_CUSTOMER)
        }
        return BillData(values, emptyList(), emptyList(), logo, voided = r.voided, tags = tags)
    }

    fun quotation(
        context: Context,
        q: Quotation,
        lines: List<HeldLineDto>,
        extra: List<ChargeLine>,
        logo: Bitmap? = BillData.loadLogo(context)
    ): BillData {
        val subTotal = lines.sumOf { money(it.quantity * it.unitPrice) }
        val tax = lines.sumOf { money((money(it.quantity * it.unitPrice) - it.lineDiscount) * (it.taxPercent / 100.0)) }
        val extras = extra.map { clean(it.label) to it.resolve(subTotal, lines.map { line -> ChargedLine(line.name, line.quantity, money(line.quantity * line.unitPrice)) }) }
        // Offers on the lines and the order discount show as one discount.
        val discount = money(lines.sumOf { it.lineDiscount } + q.orderDiscount + (q.billOffer ?: 0.0))
        val total = (subTotal - discount + tax + extras.sumOf { it.second }).coerceAtLeast(0.0)
        val showNotes = SettingsPrefs.showItemNotesOnBill(context)
        val customer = clean(q.customerName)

        val values = shop(context) + dates(q.createdAt) + mapOf(
            "quote_no" to clean(q.quoteNo),
            "customer_name" to customer,
            "subtotal" to Money.format(subTotal),
            "discount" to if (discount > 0) "-" + Money.format(discount) else "",
            "tax" to if (tax > 0) Money.format(tax) else "",
            "grand_total" to Money.format(total),
            "total_in_words" to shown(SettingsPrefs.showAmountInWordsOnBill(context), NumberToWords.amountInWords(total, onBill = true)),
            "item_count" to lines.size.toString(),
            "total_qty" to lines.sumOf { it.quantity }.qtyText(),
            "note" to clean(q.note).trim()
        )
        val summary = buildList {
            add(docStr(R.string.subtotal) to Money.format(subTotal))
            if (discount > 0) add(docStr(R.string.discount) to "-" + Money.format(discount))
            add(docStr(R.string.tax) to Money.format(tax))
            extras.forEach { (label, amount) -> add(label to Money.format(amount)) }
        }
        val items = lines.map {
            BillData.Item(
                name = clean(it.name),
                detail = "${it.quantity.qtyText()}${clean(it.unit)} x ${Money.format(it.unitPrice)}",
                total = Money.format(money(it.quantity * it.unitPrice)),
                note = shown(showNotes, it.note).ifBlank { null },
                qty = "${it.quantity.qtyText()}${clean(it.unit)}",
                price = Money.format(it.unitPrice)
            )
        }
        val tags = buildSet {
            add(ShowWhen.ALWAYS)
            if (discount > 0) add(ShowWhen.HAS_DISCOUNT)
            if (customer.isNotBlank()) add(ShowWhen.HAS_CUSTOMER)
        }
        return BillData(values, items, summary, logo, tags = tags)
    }

    /**
     * A made-up [kind] paper for the designer, with this shop's real details and settings. With no
     * [scenario] every line has something in it, so every block shows while editing.
     */
    fun sample(context: Context, kind: DocKind, scenario: PreviewScenario?, logo: Bitmap?): BillData {
        val bangla = scenario == PreviewScenario.BANGLA
        val now = System.currentTimeMillis()
        val customer = docStr(if (bangla) R.string.doc_sample_bn_customer else R.string.doc_sample_customer)
        val staff = docStr(if (bangla) R.string.doc_sample_bn_staff else R.string.doc_sample_staff)
        val item = docStr(if (bangla) R.string.doc_sample_bn_item else R.string.doc_sample_item)
        val other = docStr(if (bangla) R.string.doc_sample_bn_item_other else R.string.doc_sample_item_other)
        // The plain "Sample" look is the short one; editing and the balance look have every line.
        val short = scenario == PreviewScenario.SAMPLE

        return when (kind) {
            DocKind.ADVANCE_RECEIPT -> moneyReceipt(
                context,
                MoneyReceipts.advanceOrder(
                    AdvanceOrder(
                        orderNo = "ADV-000045", customerName = customer, itemsDescription = "$item, $other",
                        totalEstimate = if (short) 0.0 else 3000.0, advanceAmount = 1000.0,
                        note = docStr(R.string.additional_info), createdAt = now,
                        paymentMethod = "Mobile payment", charge = if (short) null else 18.5
                    )
                ),
                logo
            )

            DocKind.DUE_RECEIPT -> {
                val dueBefore = 1400.0
                val sale = Sale(
                    invoiceNo = "INV-000123-482", createdAt = now - 3 * 86_400_000L, subTotal = 2400.0, total = 2400.0,
                    amountPaid = 1000.0, dueAmount = dueBefore, isPaid = false, customerName = customer
                )
                val payment = DuePayment(
                    saleId = 0, receiptNo = "PAY-000012", amount = if (short) dueBefore else 500.0, dueBefore = dueBefore,
                    paymentMethod = "Mobile payment", note = docStr(R.string.additional_info), staffName = staff, createdAt = now,
                    charge = if (short) null else 9.25
                )
                moneyReceipt(context, MoneyReceipts.duePayment(sale, payment), logo)
            }

            DocKind.MONEY_IN_RECEIPT -> moneyReceipt(
                context,
                MoneyReceipts.moneyIn(
                    MoneyIn(
                        amount = 1500.0, receivedFrom = customer, phone = "01700-000000", reason = item,
                        paymentMethod = if (short) "Cash" else "Mobile payment", note = docStr(R.string.additional_info),
                        staffName = staff, createdAt = now, charge = if (short) null else 27.75
                    )
                ),
                logo
            )

            DocKind.QUOTATION -> quotation(
                context,
                Quotation(
                    quoteNo = "QT-000012", linesJson = "", orderDiscount = 50.0, customerName = customer,
                    note = docStr(R.string.additional_info), createdAt = now
                ),
                listOf(
                    HeldLineDto(null, item, 2.0, 500.0, 0.0, 5.0, 0.0, note = docStr(R.string.doc_sample_item_note)),
                    HeldLineDto(null, other, 1.0, 250.0, 0.0, 0.0, 0.0)
                ),
                listOf(ChargeLine(docStr(R.string.doc_sample_charge), ChargeType.FIXED, 60.0)),
                logo
            )

            DocKind.SALE_BILL -> BillData.sample(context, logo)
        }
    }
}
