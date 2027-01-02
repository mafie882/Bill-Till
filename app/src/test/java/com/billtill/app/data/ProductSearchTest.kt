package com.billtill.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductSearchTest {
    private fun finds(query: String, nickname: String?) =
        ProductSearch.matches(query, "1 inch Angle", nickname, "P-1", null)

    @Test
    fun banglaAndEnglishDigitsFindTheSameNickname() {
        assertTrue(finds("1a3", "১A৩"))
        assertTrue(finds("১A৩", "1A3"))
    }

    @Test
    fun stillFindsByNameAndSku() {
        assertTrue(finds("angle", null))
        assertTrue(finds("p-1", null))
        assertFalse(finds("flatbar", "1A3"))
    }

    @Test
    fun exactNicknameIsTheWholeOne() {
        assertTrue(ProductSearch.isExactNickname(" s ", "S"))
        assertTrue(ProductSearch.isExactNickname("১a৩", "1A3"))
        assertFalse(ProductSearch.isExactNickname("1A", "1A3"))
        assertFalse(ProductSearch.isExactNickname("", null))
    }
}
