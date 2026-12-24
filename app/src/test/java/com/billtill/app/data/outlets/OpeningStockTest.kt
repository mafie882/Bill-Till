package com.billtill.app.data.outlets

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningStockTest {
    @Test fun openingStockStaysOutOfTheSharedCount() {
        val moves = listOf(
            SharedStock.Move(1L, 1L, 10.0, SharedStock.REASON_OPENING),
            SharedStock.Move(1L, 2L, -3.0, "Sale")
        )
        assertEquals(mapOf(1L to -3.0), SharedStock.netByProduct(moves))
    }
}
