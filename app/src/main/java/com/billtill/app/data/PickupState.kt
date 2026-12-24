package com.billtill.app.data

/** Where the goods of a bill are, as far as the app was told. */
enum class PickupState {
    /** Taken at the sale, or nothing was recorded. */
    NOT_TRACKED,
    /** Paid or billed, but the goods are still in the shop. */
    WAITING,
    /** Left in the shop and since handed to the customer. */
    RECEIVED
}

/** A voided bill has no goods to hand over. */
fun pickupStateOf(pending: Boolean?, pickedUpAt: Long?, voided: Boolean): PickupState = when {
    voided -> PickupState.NOT_TRACKED
    pickedUpAt != null -> PickupState.RECEIVED
    pending == true -> PickupState.WAITING
    else -> PickupState.NOT_TRACKED
}
