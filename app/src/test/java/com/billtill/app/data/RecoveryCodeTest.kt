package com.billtill.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryCodeTest {
    @Test fun aNewCodeIsThreeGroupsOfFourAndNothingIsStoredForIt() {
        val code = RecoveryCode.newCode()
        assertTrue(Regex("^[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}$").matches(code))
        assertNotEquals(code, RecoveryCode.newCode())
    }

    @Test fun theHashMatchesTheCodeWhateverTheCaseSpacesAndDashes() {
        val code = RecoveryCode.newCode()
        val stored = RecoveryCode.hashOf(code)
        assertTrue(RecoveryCode.matchesHash(stored, code))
        assertTrue(RecoveryCode.matchesHash(stored, code.lowercase().replace("-", " ")))
        assertTrue(RecoveryCode.matchesHash(stored, code.replace("-", "")))
    }

    @Test fun aWrongCodeOrNoStoredHashNeverMatches() {
        val stored = RecoveryCode.hashOf(RecoveryCode.newCode())
        assertFalse(RecoveryCode.matchesHash(stored, RecoveryCode.newCode()))
        assertFalse(RecoveryCode.matchesHash(null, RecoveryCode.newCode()))
        assertFalse(RecoveryCode.matchesHash("not-a-hash", "AAAA-BBBB-CCCC"))
        assertFalse(RecoveryCode.matchesHash("zz:zz", "AAAA-BBBB-CCCC"))
    }

    @Test fun theStoredHashNeverHoldsTheCode() {
        val code = RecoveryCode.newCode()
        val stored = RecoveryCode.hashOf(code)
        assertFalse(stored.uppercase().contains(code.replace("-", "")))
        assertEquals(2, stored.split(":").size)
        assertNotEquals(stored, RecoveryCode.hashOf(code)) // a fresh salt each time
    }
}
