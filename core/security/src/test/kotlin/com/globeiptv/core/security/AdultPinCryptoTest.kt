package com.globeiptv.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdultPinCryptoTest {

    @Test
    fun saltedPbkdf2VerifiesCorrectPinAndRejectsWrongPin() {
        val salt = PinHasher.generateSalt()
        val hash = PinHasher.hashPin("2580", salt)
        assertTrue(PinHasher.verifyPin("2580", salt, hash))
        assertFalse(PinHasher.verifyPin("1234", salt, hash))
    }
}
