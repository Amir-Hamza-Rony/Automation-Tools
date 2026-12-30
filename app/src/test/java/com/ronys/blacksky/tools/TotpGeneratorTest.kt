package com.ronys.blacksky.tools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpGeneratorTest {

    private val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    @Test
    fun rfc6238Sha1SixDigitVectors() {
        assertEquals("287082", TotpGenerator.generate(secret, 59, 6))
        assertEquals("081804", TotpGenerator.generate(secret, 1111111109, 6))
        assertEquals("005924", TotpGenerator.generate(secret, 1234567890, 6))
        assertEquals("279037", TotpGenerator.generate(secret, 2000000000, 6))
    }

    @Test
    fun rfc6238Sha1EightDigitVectors() {
        assertEquals("94287082", TotpGenerator.generate(secret, 59, 8))
        assertEquals("07081804", TotpGenerator.generate(secret, 1111111109, 8))
        assertEquals("89005924", TotpGenerator.generate(secret, 1234567890, 8))
        assertEquals("69279037", TotpGenerator.generate(secret, 2000000000, 8))
    }

    @Test
    fun decodeBase32() {
        val bytes = TotpGenerator.decodeBase32(secret)
        assertArrayEquals("12345678901234567890".toByteArray(), bytes)
    }

    @Test
    fun validSecretDetection() {
        assertTrue(TotpGenerator.isValidSecret(secret))
        assertFalse(TotpGenerator.isValidSecret("not-base32!!"))
        assertFalse(TotpGenerator.isValidSecret(null))
    }

    @Test
    fun generatedCodeIsSixDigits() {
        val code = TotpGenerator.generate(secret, 59, 6)
        assertEquals(6, code.length)
    }
}
