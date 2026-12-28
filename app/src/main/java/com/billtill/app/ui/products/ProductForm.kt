package com.billtill.app.ui.products

import com.billtill.app.R
import com.billtill.app.i18n.str
import com.billtill.app.util.toAmountOrNull

/**
 * Why the edit screen's form can't be saved, in words for the user, or null if
 * it can. An empty optional field is fine; one that isn't a number is not,
 * because it would otherwise be saved as 0 (or not saved at all) without a word.
 * Pass "" for a field that isn't being edited.
 */
internal fun productFormProblem(
    name: String,
    sellPrice: String,
    costPrice: String,
    taxPercent: String,
    stockQty: String,
    lowStockThreshold: String
): String? {
    fun notANumber(text: String) = text.isNotBlank() && text.toAmountOrNull()?.isFinite() != true
    fun needsNumber(label: String) = str(R.string.field_needs_number, label.removeSuffix("*"))
    fun negative(text: String) = (text.toAmountOrNull() ?: 0.0) < 0.0
    val price = sellPrice.toAmountOrNull()
    return when {
        name.isBlank() -> str(R.string.product_needs_name)
        notANumber(sellPrice) -> needsNumber(str(R.string.sell_price))
        price == null || price <= 0.0 -> str(R.string.product_needs_price)
        notANumber(costPrice) || negative(costPrice) -> needsNumber(str(R.string.cost_price))
        notANumber(taxPercent) || negative(taxPercent) -> needsNumber(str(R.string.tax_percent))
        notANumber(stockQty) -> needsNumber(str(R.string.stock_on_hand))
        negative(stockQty) -> str(R.string.stock_below_zero)
        notANumber(lowStockThreshold) -> needsNumber(str(R.string.low_stock_alert_at))
        else -> null
    }
}
