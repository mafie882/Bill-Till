package com.billtill.app.data

import com.billtill.app.data.entity.Refund
import com.billtill.app.data.entity.RefundItem
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.SaleItem

/*
 * A bill's money in its three parts: sales (the goods alone), VAT and extra
 * charges (delivery, bKash, labour, …). Only the goods are sales and profit
 * (the owner's rule). Plain Kotlin, so it is unit-tested.
 */

fun Sale.chargesAmount(): Double = money(ChargeCodec.decode(extraChargesJson).sumOf { it.amount })

/** What the goods themselves sold for: after the discount and round-off, without VAT and charges. */
fun Sale.goodsAmount(): Double = money(total - taxAmount - chargesAmount())

/** A round-off taking off more than this is a discount in the figures (owner's rule, 26 Dec). */
const val ROUND_OFF_DISCOUNT_ABOVE = 10.0

/**
 * The part of this bill's round-off that counts as a discount: all of it when it
 * took off more than [ROUND_OFF_DISCOUNT_ABOVE], otherwise nothing. Adding to a
 * bill is never a discount. Only the reports read it this way; the saved bill
 * and its print keep the round-off.
 */
fun Sale.roundOffAsDiscount(): Double {
    val off = money(-roundOffAdjustment)
    return if (off > ROUND_OFF_DISCOUNT_ABOVE) off else 0.0
}

/** The order discount, plus a round-off too big to be one. */
fun Sale.discountGiven(): Double = money(discountAmount + roundOffAsDiscount())

/** The round-off the reports show as round-off. */
fun Sale.roundOffShown(): Double = money(roundOffAdjustment + roundOffAsDiscount())

/** The VAT and charges one return gave back; the rest of its credit is goods. */
data class ReturnParts(val vat: Double = 0.0, val charges: Double = 0.0)

/**
 * [refund]'s parts, worked from its bill. [refunds] are all the returns on the
 * bill. Returning everything gives back exactly the bill's VAT and charges.
 */
fun returnParts(
    sale: Sale,
    items: List<SaleItem>,
    refunds: List<Refund>,
    refund: Refund,
    returned: List<RefundItem>
): ReturnParts {
    val lines = items.map { BillLine(it.id, it.quantity, it.unitPrice, it.lineDiscount, it.taxPercent) }
    val billCharges = sale.chargesAmount()
    val paidForGoods = ReturnMath.goodsPaid(lines, sale.discountAmount, billCharges, sale.total)
    fun lineTax(line: BillLine) = (line.quantity * line.unitPrice - line.lineDiscount) * line.taxPercent / 100.0
    var gross = 0.0
    var tax = 0.0
    for (line in lines) {
        if (line.quantity <= 0.0) continue
        val share = returned.filter { it.saleItemId == line.itemId }.sumOf { it.quantity } / line.quantity
        gross += line.gross * share
        tax += lineTax(line) * share
    }
    val allGross = lines.sumOf { it.gross }
    val value = if (allGross > 0.0) ReturnMath.round2(paidForGoods * gross / allGross) else 0.0

    // The running figure of charges given back; this return's part is what it added.
    val before = refunds.filter { it.id < refund.id }.maxOfOrNull { it.chargesBackToDate ?: 0.0 } ?: 0.0
    val added = (refund.chargesBackToDate?.let { it - before } ?: (refund.amount - value))
        .coerceIn(0.0, refund.amount.coerceAtLeast(0.0))
    // That figure carries the charges' share of any round-off; scale it to the charges as billed.
    val chargesShare = sale.total - paidForGoods
    val charges = if (chargesShare > 0.005) money(added * billCharges / chargesShare) else 0.0

    val allTax = lines.sumOf { lineTax(it) }
    val goodsCredit = refund.amount - added
    val vat = if (allTax > 0.0 && value > 0.0) money(sale.taxAmount * (tax / allTax) * (goodsCredit / value)) else 0.0
    return ReturnParts(vat, charges)
}

/**
 * [returned] with each amount worked from what its line sold for, after the
 * line's offer. The saved amount is the full price, so this also puts right
 * returns already recorded.
 */
fun atSoldPrice(returned: List<RefundItem>, sold: List<SaleItem>): List<RefundItem> {
    val byId = sold.associateBy { it.id }
    return returned.map { item ->
        val line = byId[item.saleItemId]
        if (line == null || line.quantity <= 0.0) item
        else item.copy(amount = money((line.quantity * line.unitPrice - line.lineDiscount) * (item.quantity / line.quantity)))
    }
}

/** What one unit of a sold line cost: what is owed for it when it came from another shop. */
fun soldUnitCost(shop: String?, sourcedCost: Double?, quantity: Double, ownCost: Double): Double =
    if (!shop.isNullOrBlank() && sourcedCost != null && sourcedCost > 0.0 && quantity > 0.0) sourcedCost / quantity
    else ownCost
