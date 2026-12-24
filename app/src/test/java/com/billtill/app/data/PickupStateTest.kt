package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PickupStateTest {

    @Test fun anOrdinaryBillIsNotTracked() {
        assertEquals(PickupState.NOT_TRACKED, pickupStateOf(null, null, voided = false))
    }

    @Test fun leftInTheShopThenReceived() {
        assertEquals(PickupState.WAITING, pickupStateOf(true, null, voided = false))
        assertEquals(PickupState.RECEIVED, pickupStateOf(true, 1L, voided = false))
    }

    @Test fun aVoidedBillHasNothingToCollect() {
        assertEquals(PickupState.NOT_TRACKED, pickupStateOf(true, null, voided = true))
    }
}
