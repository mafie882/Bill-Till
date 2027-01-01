package com.billtill.app.ui.cart

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import com.billtill.app.data.OfferRules
import com.billtill.app.data.entity.Offer
import com.billtill.app.data.PayPart
import com.billtill.app.R
import com.billtill.app.i18n.str
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billtill.app.data.AdvanceMath
import com.billtill.app.data.ChargeCodec
import com.billtill.app.data.ChargeLine
import com.billtill.app.data.ChargeType
import com.billtill.app.data.ChargedLine
import com.billtill.app.data.HeldLineDto
import com.billtill.app.data.HeldOrderCodec
import com.billtill.app.data.Permission
import com.billtill.app.data.RateChange
import com.billtill.app.data.ResolvedCharge
import com.billtill.app.data.ReturnMath
import com.billtill.app.data.ReturnRequest
import com.billtill.app.data.entity.AdvanceOrder
import com.billtill.app.data.entity.HeldOrder
import com.billtill.app.data.entity.Product
import com.billtill.app.data.entity.Sale
import com.billtill.app.data.entity.StaffUser
import com.billtill.app.data.permissionSet
import com.billtill.app.data.SaleTotal
import com.billtill.app.data.money
import com.billtill.app.data.repository.PosRepository
import kotlinx.coroutines.launch
import kotlin.math.abs

data class CartLineUi(
    val product: Product?,
    val name: String,
    var quantity: Double,
    val unitPrice: Double,
    val unitCost: Double,
    val taxPercent: Double,
    var lineDiscount: Double = 0.0,
    val unit: String = "pcs",
    var note: String? = null,
    /** Set when this line was sourced from another shop nearby instead of this shop's own stock. */
    var sourcedFromShop: String? = null,
    /** What we owe that shop for this line, if a price is agreed. */
    var sourcedCost: Double? = null,
    /**
     * Set on lines the former Quote calculator made (kept for quotations and
     * held orders saved with it): the quantity and note describe one size.
     */
    val measured: Boolean = false,
    /** The offer behind [lineDiscount], for the cart to name. */
    val offerName: String? = null,
    /** The product's price, when the rate was changed; see SaleItem.listPrice. */
    val listPrice: Double? = null
) {
    val subtotal get() = money(quantity * unitPrice)
    val tax get() = money((subtotal - lineDiscount) * (taxPercent / 100.0))
    val total get() = subtotal - lineDiscount + tax
}

/**
 * A return that is waiting for the customer's new items. Nothing is saved, and
 * no stock moves, until checkout saves it together with the new sale.
 */
data class PendingExchange(
    val request: ReturnRequest,
    /** The bill the goods come from. */
    val invoiceNo: String,
    val credit: Double,
    /** The part of [credit] that clears an unpaid amount on that bill. */
    val dueCancelled: Double
) {
    /** What goes toward the new items. */
    val available: Double get() = (credit - dueCancelled).coerceAtLeast(0.0)

    /** What the customer still pays for new items costing [total]. */
    fun toPay(total: Double): Double = ReturnMath.split(credit, dueCancelled, total).toPay

    /** What goes back to the customer when the new items cost [total]. */
    fun giveBack(total: Double): Double = ReturnMath.split(credit, dueCancelled, total).cashBack
}

/** The advance picked at checkout: the order and what is held on it. */
data class PickedAdvance(
    val orderId: Long,
    val orderNo: String,
    val customerName: String,
    val held: Double
)

/**
 * Lives at NavGraph scope so Products, Cart and Checkout all share one cart.
 */
class CartViewModel(private val repository: PosRepository) : ViewModel() {

    private val rawLines = mutableStateOf<List<CartLineUi>>(emptyList())

    private var offers by mutableStateOf<List<Offer>>(emptyList())
    private var offersOn by mutableStateOf(false)
    private var offerTime by mutableStateOf(System.currentTimeMillis())

    /** The cart, each line carrying what today's offers take off it. */
    val lines: State<List<CartLineUi>> = derivedStateOf {
        rawLines.value.map { line ->
            val product = line.product
            val match = if (offersOn && product != null) {
                OfferRules.best(offers, product.uid, product.categoryId, line.quantity, line.unitPrice, offerTime)
            } else null
            // A discount saved with a held order or quotation is worked out again.
            line.copy(lineDiscount = match?.amount ?: 0.0, offerName = match?.offer?.name)
        }
    }

    init {
        viewModelScope.launch { repository.observeOffers().collect { offers = it } }
    }

    /**
     * The held order now in the cart. Its saved row stays until the cart is
     * sold, held again, quoted or cleared, so closing the app can't lose it.
     */
    var resumedOrder by mutableStateOf<HeldOrder?>(null)
        private set

    private fun discardResumedOrder() {
        val order = resumedOrder ?: return
        resumedOrder = null
        viewModelScope.launch { repository.discardResumedOrder(order) }
    }

    /** Called when a screen changes: the switch or the date may have moved on. */
    fun refreshOffers(enabled: Boolean) {
        offersOn = enabled
        offerTime = System.currentTimeMillis()
    }

    /** What offers take off the whole cart. */
    val offerTotal get() = money(lines.value.sumOf { it.lineDiscount })

    /** The discount typed by hand; a bill amount offer is [billOffer], on top. */
    var orderDiscount by mutableStateOf(0.0)
    var customerName by mutableStateOf("")
    var customerId by mutableStateOf<Long?>(null)
    /** The number typed at checkout for a customer who isn't picked from the saved list. */
    var customerPhone by mutableStateOf("")
    var note by mutableStateOf("")
    var lastCompletedSaleId by mutableStateOf<Long?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    /** Set while the cart holds the new items of an exchange. */
    var exchange by mutableStateOf<PendingExchange?>(null)
        private set

    /** Set when the customer's advance is to come off this bill. */
    var advance by mutableStateOf<PickedAdvance?>(null)
        private set

    /** What could be picked, as last read for the checkout screen. */
    var openAdvances by mutableStateOf<List<Pair<AdvanceOrder, Double>>>(emptyList())
        private set

    fun refreshAdvances() {
        viewModelScope.launch {
            openAdvances = repository.openAdvances()
            val picked = advance ?: return@launch
            val now = openAdvances.firstOrNull { it.first.id == picked.orderId }
            advance = now?.let { picked.copy(held = it.second) }
        }
    }

    fun pickAdvance(order: AdvanceOrder, held: Double) {
        advance = PickedAdvance(order.id, order.orderNo, order.customerName, held)
        if (customerName.isBlank()) {
            customerName = order.customerName
            customerId = order.customerId
        }
    }

    fun removeAdvance() {
        advance = null
    }

    /** What the picked advance takes off a bill of [total]. */
    fun advanceOn(total: Double): Double = advance?.let { AdvanceMath.applied(it.held, total) } ?: 0.0

    /** True while a sale is being written, so a double tap can't save it twice. */
    var isSaving by mutableStateOf(false)
        private set

    fun startExchange(request: ReturnRequest, sale: Sale, credit: Double, dueCancelled: Double) {
        // A resumed held order goes back to the list, not thrown away.
        resumedOrder = null
        resetCart()
        errorMessage = null
        exchange = PendingExchange(request, sale.invoiceNo, credit, dueCancelled)
        customerName = sale.customerName.orEmpty()
        customerId = sale.customerId
    }

    fun cancelExchange() {
        exchange = null
        errorMessage = null
    }

    /** A return was just saved for [saleId]: an exchange still waiting on that bill no longer holds. */
    fun onBillReturned(saleId: Long) {
        if (exchange?.request?.saleId == saleId) cancelExchange()
    }

    /** Works the credit out again, in case the original bill changed since the exchange began. */
    fun refreshExchange() {
        val pending = exchange ?: return
        viewModelScope.launch {
            val quote = repository.quoteReturn(pending.request)
            if (quote == null) {
                errorMessage = EXCHANGE_CHANGED
            } else {
                exchange = pending.copy(
                    credit = quote.credit,
                    dueCancelled = ReturnMath.split(quote.credit, quote.sale.dueAmount).dueCancelled
                )
            }
        }
    }

    // True while the current cart is being built as a price-check
    // quotation rather than a real sale — see saveAsQuotation().
    var isQuotationMode by mutableStateOf(false)

    // Named extra charges — delivery fee, labour, transport, VAT, etc.
    // Each is either a percentage of the goods subtotal or a flat amount.
    var extraCharges by mutableStateOf<List<ChargeLine>>(emptyList())

    /**
     * The difference between the computed total and what the customer is
     * actually being charged — e.g. rounding ৳328 down to ৳325, or
     * accepting a few taka less. Set directly, or via [roundTo]. It belongs
     * to the total it was typed or rounded against: while the cart comes to
     * something else it doesn't apply.
     */
    var roundOffAdjustment: Double
        get() = if (abs(rawTotal - roundOffFor) < 0.005) roundOffValue else 0.0
        set(value) {
            roundOffFor = rawTotal
            roundOffValue = value
        }
    private var roundOffValue by mutableStateOf(0.0)
    private var roundOffFor by mutableStateOf(0.0)

    fun addExtraCharge(charge: ChargeLine) {
        extraCharges = extraCharges + charge
    }

    fun removeExtraCharge(index: Int) {
        extraCharges = extraCharges.filterIndexed { i, _ -> i != index }
    }

    /** Rounds the pre-round-off total to the nearest [step] (e.g. 5 or 10) and records the difference. */
    fun roundTo(step: Int) {
        val raw = rawTotal
        val rounded = SaleTotal.roundedTo(raw, step) ?: return
        roundOffAdjustment = rounded - raw
    }

    fun clearRoundOff() {
        roundOffAdjustment = 0.0
    }

    // Local, on-device staff session (optional, off by default — see
    // SettingsPrefs.requireStaffPin). Never an internet account.
    var loggedInStaffId by mutableStateOf<Long?>(null)
    /**
     * Changes when the screens left open belong to someone else: the next
     * person to unlock, or an admin who has just lost that role. The nav graph
     * then starts again from the Sell screen.
     */
    var navSession by mutableStateOf(0L)
        private set

    /**
     * A number no earlier run of the app has used. Screens are saved under it, and
     * Android hands them back after closing the app in the background: a count
     * starting again from 0 would give them to whoever unlocks next.
     */
    fun startNavSession() {
        navSession = System.nanoTime()
    }
    /** An admin's PIN has opened the admin part of Settings on this login. */
    var settingsPinUnlocked by mutableStateOf(false)

    /** Goes up to lock Settings again: the screen is rebuilt, its dialogs closed. */
    var settingsRelocks by mutableStateOf(0)

    var loggedInStaffName by mutableStateOf<String?>(null)
    var loggedInStaffRole by mutableStateOf<String?>(null)
    var loggedInStaffPermissions by mutableStateOf<Set<String>>(emptySet())
    // createdAt, alongside the id, tells this account apart from a different
    // person who got the same id from a restored backup.
    private var loggedInStaffCreatedAt: Long? = null

    /**
     * Whether the PIN lock is on right now. Kept up to date by the nav graph,
     * which watches the setting, so turning the lock on or off (or a restore
     * changing it) takes effect straight away rather than at the next start.
     */
    var requireStaffPin by mutableStateOf(false)

    fun logInStaff(staff: StaffUser) {
        loggedInStaffId = staff.id
        loggedInStaffName = staff.name
        loggedInStaffRole = staff.role
        loggedInStaffPermissions = staff.permissionSet()
        loggedInStaffCreatedAt = staff.createdAt
    }

    fun logOutStaff() {
        // The next person to log in may not be allowed to refund.
        exchange = null
        advance = null
        loggedInStaffId = null
        loggedInStaffName = null
        loggedInStaffRole = null
        loggedInStaffPermissions = emptySet()
        loggedInStaffCreatedAt = null
    }

    /**
     * Keeps the logged-in account in step with the staff table: an admin's
     * change to its role or permissions applies at once, and an account that
     * was deleted, switched off, or replaced by a restore is logged out.
     */
    fun syncLoggedInStaff(allStaff: List<StaffUser>) {
        val id = loggedInStaffId ?: return
        val me = allStaff.firstOrNull { it.id == id && it.createdAt == loggedInStaffCreatedAt }
        if (me == null || !me.isActive) {
            logOutStaff()
        } else if (me.name != loggedInStaffName || me.role != loggedInStaffRole ||
            me.permissionSet() != loggedInStaffPermissions
        ) {
            if (loggedInStaffRole == "ADMIN" && me.role != "ADMIN") startNavSession()
            logInStaff(me)
        }
    }

    /** [hasPermission] for the PIN lock's current state. */
    fun can(key: String): Boolean = hasPermission(requireStaffPin, key)

    /**
     * True if there's no reason to restrict [key] right now: no staff PIN
     * is required at all (single-person shop), the logged-in account is an
     * admin, or that specific permission was granted to this cashier.
     */
    fun hasPermission(requireStaffPin: Boolean, key: String): Boolean =
        !requireStaffPin || loggedInStaffRole == "ADMIN" || loggedInStaffPermissions.contains(key)

    val subTotal get() = money(lines.value.sumOf { it.subtotal })
    val taxTotal get() = lines.value.sumOf { it.tax }
    /** The lines as the charges on chosen items see them. */
    val chargedLines get() = lines.value.map { ChargedLine(it.name, it.quantity, it.subtotal) }
    fun chargeAmount(charge: ChargeLine): Double = charge.resolve(subTotal, chargedLines)
    val extraChargesTotal get() = extraCharges.sumOf { chargeAmount(it) }

    private val billMatch
        get() = if (offersOn) OfferRules.bestOnBill(offers, money(subTotal - offerTotal), offerTime) else null

    /** What the running bill amount offer takes off, and its name. */
    val billOffer get() = billMatch?.amount ?: 0.0
    val billOfferName get() = billMatch?.offer?.name

    /** The manual discount as it applies to the cart now: never more than offers have left. */
    val appliedDiscount get() = SaleTotal.discount(orderDiscount, subTotal - offerTotal - billOffer)

    /** Everything off the bill as a whole, as it is saved: the offer and the manual discount. */
    private val billDiscount get() = money(billOffer + appliedDiscount)

    /** Total before any manual round-off / "accept a bit less" adjustment. */
    val rawTotal get() = money((subTotal - offerTotal - billDiscount + taxTotal + extraChargesTotal).coerceAtLeast(0.0))
    val grandTotal get() = money((rawTotal + roundOffAdjustment).coerceAtLeast(0.0))
    val itemCount get() = lines.value.sumOf { it.quantity }

    fun addProduct(product: Product, quantity: Double = 1.0) {
        val existing = rawLines.value.toMutableList()
        // A line sourced from another shop isn't our stock, so ours never adds onto it.
        val idx = existing.indexOfFirst {
            it.product?.id == product.id && !it.measured && it.sourcedFromShop == null
        }
        if (idx >= 0) {
            val line = existing[idx]
            existing[idx] = line.copy(quantity = line.quantity + quantity)
        } else {
            existing.add(
                CartLineUi(
                    product = product,
                    name = product.name,
                    quantity = quantity,
                    unitPrice = product.sellPrice,
                    unitCost = product.costPrice,
                    taxPercent = product.taxPercent,
                    unit = product.unit
                )
            )
        }
        rawLines.value = existing
    }

    fun setQuantity(index: Int, quantity: Double) {
        val existing = rawLines.value.toMutableList()
        if (index in existing.indices) {
            if (quantity <= 0) {
                existing.removeAt(index)
            } else {
                existing[index] = existing[index].copy(quantity = quantity)
            }
            rawLines.value = existing
            dropChargesWithoutItem()
            if (existing.isEmpty()) onCartEmptied()
        }
    }

    /** Charges this line another rate for this bill only; the product keeps its price. */
    fun setRate(index: Int, rate: Double) {
        if (!can(Permission.GIVE_DISCOUNTS) || rate <= 0) return
        val existing = rawLines.value.toMutableList()
        if (index in existing.indices) {
            val line = existing[index]
            // A deleted product has no price now, so the line's first one stands in.
            val usual = line.product?.sellPrice ?: line.listPrice ?: line.unitPrice
            existing[index] = line.copy(unitPrice = money(rate), listPrice = RateChange.listPrice(usual, rate))
            rawLines.value = existing
        }
    }

    /** A free-text description printed under this line on the receipt (size, spec, custom note, etc). */
    fun setLineNote(index: Int, note: String) {
        val existing = rawLines.value.toMutableList()
        if (index in existing.indices) {
            existing[index] = existing[index].copy(note = note.ifBlank { null })
            rawLines.value = existing
        }
    }

    /** Records that this line's stock came from another shop nearby rather than our own, when ours ran out. */
    fun setLineSourcedFrom(index: Int, shopName: String, cost: Double?) {
        val existing = rawLines.value.toMutableList()
        if (index in existing.indices) {
            val shop = shopName.trim().ifBlank { null }
            existing[index] = existing[index].copy(
                sourcedFromShop = shop,
                sourcedCost = cost?.takeIf { shop != null && it > 0.0 }
            )
            rawLines.value = existing
        }
    }

    fun removeLine(index: Int) {
        val existing = rawLines.value.toMutableList()
        if (index in existing.indices) {
            existing.removeAt(index)
            rawLines.value = existing
            dropChargesWithoutItem()
            if (existing.isEmpty()) onCartEmptied()
        }
    }

    /** A charge on chosen items goes when the last of them leaves the cart. */
    private fun dropChargesWithoutItem() {
        val names = rawLines.value.map { it.name }.toSet()
        extraCharges = extraCharges.mapNotNull { it.keptFor(names) }
    }

    /** A discount and a round-off were agreed for these goods, not for whatever comes next. */
    private fun onCartEmptied() {
        discardResumedOrder()
        advance = null
        orderDiscount = 0.0
        extraCharges = emptyList()
        clearRoundOff()
    }

    /** Empties the cart for good: a held order that was in it is finished with. */
    fun clearCart() {
        discardResumedOrder()
        resetCart()
    }

    private fun resetCart() {
        rawLines.value = emptyList()
        orderDiscount = 0.0
        customerName = ""
        customerId = null
        customerPhone = ""
        note = ""
        extraCharges = emptyList()
        roundOffAdjustment = 0.0
        isQuotationMode = false
        advance = null
    }

    /**
     * Saves the current cart as a [com.billtill.app.data.entity.Quotation] —
     * a price check for someone who's just asking, not buying. Never
     * touches stock, payments, or staff attribution. Clears the cart
     * afterwards, same as completing a real sale.
     */
    fun saveAsQuotation(onDone: () -> Unit = {}) {
        if (lines.value.isEmpty()) {
            errorMessage = str(R.string.nothing_to_quote)
            return
        }
        val dtoLines = lines.value.map {
            HeldLineDto(
                productId = it.product?.id,
                name = it.name,
                quantity = it.quantity,
                unitPrice = it.unitPrice,
                unitCost = it.unitCost,
                taxPercent = it.taxPercent,
                lineDiscount = it.lineDiscount,
                unit = it.unit,
                note = it.note,
                sourcedFromShop = it.sourcedFromShop,
                sourcedCost = it.sourcedCost,
                measured = it.measured,
                listPrice = it.listPrice
            )
        }
        viewModelScope.launch {
            val quoteNo = "QUO-" + System.currentTimeMillis().toString().takeLast(8)
            repository.saveQuotation(
                com.billtill.app.data.entity.Quotation(
                    quoteNo = quoteNo,
                    linesJson = HeldOrderCodec.encode(dtoLines),
                    orderDiscount = appliedDiscount,
                    billOffer = billOffer.takeIf { it > 0.0 },
                    customerName = customerName.ifBlank { null },
                    note = note.trim().ifBlank { null },
                    createdAt = System.currentTimeMillis(),
                    extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encodeLines(extraCharges),
                    customerId = customerId
                )
            )
            clearCart()
            onDone()
        }
    }

    /** Loads a saved quotation back into the active cart so it can be turned into a real sale. */
    fun loadQuotationIntoCart(quotation: com.billtill.app.data.entity.Quotation, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val dtoLines = HeldOrderCodec.decode(quotation.linesJson)
            val restored = dtoLines.map { dto ->
                val product = dto.productId?.let { repository.getProduct(it) }
                CartLineUi(
                    product = product,
                    name = dto.name,
                    quantity = dto.quantity,
                    unitPrice = dto.unitPrice,
                    unitCost = dto.unitCost,
                    taxPercent = dto.taxPercent,
                    lineDiscount = dto.lineDiscount,
                    unit = dto.unit,
                    note = dto.note,
                    sourcedFromShop = dto.sourcedFromShop,
                    sourcedCost = dto.sourcedCost,
                    measured = dto.measured,
                    listPrice = dto.listPrice
                )
            }
            // A resumed held order this replaces goes back to the held list.
            resumedOrder = null
            rawLines.value = restored
            // Another customer's goods must not be paid for by the waiting return.
            exchange = null
            advance = null
            orderDiscount = quotation.orderDiscount
            customerName = quotation.customerName ?: ""
            customerId = quotation.customerId
            customerPhone = ""
            note = quotation.note ?: ""
            extraCharges = ChargeCodec.decodeLines(quotation.extraChargesJson)
            roundOffAdjustment = 0.0
            isQuotationMode = false
            onDone()
        }
    }

    /** Snapshots the current cart into [com.billtill.app.data.entity.HeldOrder] and clears it. */
    fun holdCurrentOrder(label: String, onDone: () -> Unit = {}) {
        if (lines.value.isEmpty()) return
        val dtoLines = lines.value.map {
            HeldLineDto(
                productId = it.product?.id,
                name = it.name,
                quantity = it.quantity,
                unitPrice = it.unitPrice,
                unitCost = it.unitCost,
                taxPercent = it.taxPercent,
                lineDiscount = it.lineDiscount,
                unit = it.unit,
                note = it.note,
                sourcedFromShop = it.sourcedFromShop,
                sourcedCost = it.sourcedCost,
                measured = it.measured,
                listPrice = it.listPrice
            )
        }
        val order = HeldOrder(
            label = label.ifBlank { str(R.string.parked_order) },
            linesJson = HeldOrderCodec.encode(dtoLines),
            orderDiscount = appliedDiscount,
            billOffer = billOffer.takeIf { it > 0.0 },
            customerName = customerName.ifBlank { null },
            note = note.trim().ifBlank { null },
            createdAt = System.currentTimeMillis(),
            extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encodeLines(extraCharges),
            customerId = customerId
        )
        viewModelScope.launch {
            repository.holdOrder(order)
            clearCart()
            onDone()
        }
    }

    /**
     * Loads a held order back into the active cart (replacing whatever is
     * in it — the caller should confirm with the user first if the cart is
     * not already empty). The saved row is kept (and hidden from the list)
     * until the cart is dealt with, see [resumedOrder].
     */
    fun resumeHeldOrder(order: HeldOrder, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val dtoLines = HeldOrderCodec.decode(order.linesJson)
            val restored = dtoLines.map { dto ->
                val product = dto.productId?.let { repository.getProduct(it) }
                CartLineUi(
                    product = product,
                    name = dto.name,
                    quantity = dto.quantity,
                    unitPrice = dto.unitPrice,
                    unitCost = dto.unitCost,
                    taxPercent = dto.taxPercent,
                    lineDiscount = dto.lineDiscount,
                    unit = dto.unit,
                    note = dto.note,
                    sourcedFromShop = dto.sourcedFromShop,
                    sourcedCost = dto.sourcedCost,
                    measured = dto.measured,
                    listPrice = dto.listPrice
                )
            }
            rawLines.value = restored
            // Another customer's goods must not be paid for by the waiting return.
            exchange = null
            advance = null
            orderDiscount = order.orderDiscount
            customerName = order.customerName ?: ""
            customerId = order.customerId
            customerPhone = ""
            note = order.note ?: ""
            extraCharges = ChargeCodec.decodeLines(order.extraChargesJson)
            roundOffAdjustment = 0.0
            resumedOrder = order
            onDone()
        }
    }

    /**
     * @param amountPaid the money handed over now. In an exchange that is on
     * top of the returned goods' credit.
     * @param allowDue when false (the default), paying less than the total
     * is rejected as a mistake. When true (the cashier explicitly marked
     * this sale as "Due / credit"), an underpayment is accepted and the
     * shortfall is recorded as [com.billtill.app.data.entity.Sale.dueAmount].
     */
    fun checkout(
        amountPaid: Double,
        paymentMethod: String,
        allowDue: Boolean = false,
        bankName: String? = null,
        pickupLater: Boolean = false,
        /** The other payments of a split bill; [amountPaid] already holds them. */
        split: List<PayPart> = emptyList(),
        /** The charges for paying by bKash, a bank and so on; [amountPaid] already holds them. */
        paymentCharges: List<ResolvedCharge> = emptyList()
    ) {
        if (isSaving) return
        if (lines.value.isEmpty()) {
            errorMessage = str(R.string.cart_empty)
            return
        }
        val pending = exchange
        if (pending != null && !can(Permission.PROCESS_REFUNDS)) {
            errorMessage = str(R.string.exchange_needs_permission)
            return
        }
        val picked = advance.takeIf { pending == null }
        if (picked != null && !can(Permission.MANAGE_CREDIT_DUE)) {
            errorMessage = str(R.string.advance_needs_permission)
            return
        }
        val billTotal = money(grandTotal + paymentCharges.sumOf { it.amount })
        val applied = if (picked != null) advanceOn(billTotal) else 0.0
        val toPay = pending?.toPay(billTotal) ?: money(billTotal - applied)
        if (!allowDue && amountPaid < toPay - 0.005) {
            errorMessage = str(R.string.paid_less_than_due)
            return
        }
        // Money still owed after this bill needs a name to collect it from.
        // The same margin as PosRepository.completeSale uses to call a bill due.
        if (allowDue && toPay - amountPaid > 0.009 && customerName.isBlank()) {
            errorMessage = str(R.string.due_needs_name)
            return
        }
        isSaving = true
        viewModelScope.launch {
            try {
                val repoLines = lines.value.map {
                    PosRepository.CartLine(
                        product = it.product,
                        name = it.name,
                        quantity = it.quantity,
                        unitPrice = it.unitPrice,
                        unitCost = it.unitCost,
                        taxPercent = it.taxPercent,
                        lineDiscount = it.lineDiscount,
                        unit = it.unit,
                        note = it.note,
                        sourcedFromShop = it.sourcedFromShop,
                        sourcedCost = it.sourcedCost,
                        listPrice = it.listPrice
                    )
                }
                val resolvedCharges = extraCharges.map { ResolvedCharge(it.label, chargeAmount(it)) } + paymentCharges
                // Only counts while nobody is picked: a picked customer has their own.
                val typedPhone = customerPhone.trim().ifBlank { null }.takeIf { customerId == null }
                val saleId = if (picked != null) {
                    repository.completeAdvanceSale(
                        advanceOrderId = picked.orderId,
                        expectedApplied = applied,
                        lines = repoLines,
                        discountAmount = billDiscount,
                        moneyReceived = amountPaid,
                        allowDue = allowDue,
                        paymentMethod = paymentMethod,
                        bankName = bankName?.ifBlank { null },
                        customerName = customerName.ifBlank { null },
                        note = note.trim().ifBlank { null },
                        customerId = customerId,
                        staffId = loggedInStaffId,
                        staffName = loggedInStaffName,
                        extraCharges = resolvedCharges,
                        roundOffAdjustment = roundOffAdjustment,
                        pickupLater = pickupLater,
                        split = split,
                        customerPhone = typedPhone
                    )
                } else if (pending == null) {
                    repository.completeSale(
                        lines = repoLines,
                        discountAmount = billDiscount,
                        amountPaid = amountPaid,
                        paymentMethod = paymentMethod,
                        customerName = customerName.ifBlank { null },
                        note = note.trim().ifBlank { null },
                        customerId = customerId,
                        staffId = loggedInStaffId,
                        staffName = loggedInStaffName,
                        extraCharges = resolvedCharges,
                        roundOffAdjustment = roundOffAdjustment,
                        bankName = bankName?.ifBlank { null },
                        pickupLater = pickupLater,
                        split = split,
                        customerPhone = typedPhone
                    )
                } else {
                    repository.completeExchange(
                        request = pending.request,
                        lines = repoLines,
                        discountAmount = billDiscount,
                        moneyReceived = amountPaid,
                        allowDue = allowDue,
                        paymentMethod = paymentMethod,
                        bankName = bankName?.ifBlank { null },
                        customerName = customerName.ifBlank { null },
                        note = note.trim().ifBlank { null },
                        customerId = customerId,
                        staffId = loggedInStaffId,
                        staffName = loggedInStaffName,
                        extraCharges = resolvedCharges,
                        roundOffAdjustment = roundOffAdjustment,
                        pickupLater = pickupLater,
                        payment = split,
                        customerPhone = typedPhone
                    )
                }
                if (saleId == null) {
                    errorMessage = if (picked != null) str(R.string.advance_changed) else EXCHANGE_CHANGED
                    if (picked != null) refreshAdvances()
                } else {
                    exchange = null
                    lastCompletedSaleId = saleId
                    clearCart()
                }
            } finally {
                isSaving = false
            }
        }
    }

    private companion object {
        val EXCHANGE_CHANGED: String get() = str(R.string.exchange_bill_changed)
    }
}
