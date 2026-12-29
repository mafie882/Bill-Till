package com.billtill.app.data

import com.billtill.app.data.CheckoutCustomer.Result
import com.billtill.app.data.outlets.CustomerMerge.Known
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckoutCustomerTest {
    private fun known(id: Long, name: String, phone: String? = null) = Known(id, name, phone, null, null)
    private fun resolve(name: String?, phone: String?, vararg saved: Known) =
        CheckoutCustomer.resolve(name, phone, saved.toList())

    @Test
    fun aNewNameIsSavedWithItsNumber() {
        assertEquals(Result.New("Rahim", "01711123456"), resolve(" Rahim ", "01711123456 "))
        assertEquals(Result.New("Rahim", null), resolve("Rahim", "", known(1, "Karim")))
    }

    @Test
    fun noNameSavesNothing() {
        assertEquals(Result.Unlinked, resolve("  ", "01711123456"))
        assertEquals(Result.Unlinked, resolve(null, null))
    }

    @Test
    fun aSavedNumberWinsOverTheTypedName() {
        assertEquals(Result.Saved(1), resolve("Rahim bhai", "+8801711123456", known(1, "Rahim", "01711-123456")))
    }

    @Test
    fun aSharedNumberPrefersTheSameName() {
        assertEquals(
            Result.Saved(2),
            resolve("karim", "01711123456", known(1, "Rahim", "01711123456"), known(2, "Karim", "01711123456"))
        )
    }

    @Test
    fun aSavedNameIsNotAddedTwice() {
        assertEquals(Result.Saved(1), resolve("rahim", null, known(1, "Rahim", "01711123456")))
        assertEquals(Result.Unlinked, resolve("Rahim", null, known(1, "Rahim"), known(2, "Rahim")))
    }

    @Test
    fun aMissingNumberIsFilledIn() {
        assertEquals(Result.Saved(1, "01711123456"), resolve("Rahim", "01711123456", known(1, "Rahim")))
    }

    @Test
    fun aDifferentNumberIsADifferentPerson() {
        assertEquals(
            Result.New("Rahim", "01822000000"),
            resolve("Rahim", "01822000000", known(1, "Rahim", "01711123456"))
        )
    }
}
