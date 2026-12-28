package com.billtill.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class MoneyReceiptTest {
    /** The open receipt is saved while the phone is turned: it must really serialize, or the app crashes. */
    @Test fun anOpenReceiptCanBeSavedAndReadBack() {
        val receipt = MoneyReceipt(
            title = "T", number = "IN-000001", createdAt = 1L, customerName = null, staffName = null,
            amountReceived = 5.0, status = "S", fields = mapOf("a" to "1") + mapOf("b" to "", "c" to "")
        )
        val shown: Pair<MoneyReceipt, String?> = receipt to null
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(shown) }
        val back = ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use { it.readObject() }
        assertEquals(shown, back)
    }
}
