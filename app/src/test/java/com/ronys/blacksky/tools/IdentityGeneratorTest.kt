package com.ronys.blacksky.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityGeneratorTest {

    @Test
    fun randomNameIsNotEmpty() {
        val names = IdentityGenerator.randomNames(5)
        assertEquals(5, names.size)
        names.forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun randomPasswordIsStrong() {
        val password = IdentityGenerator.randomPassword(16)
        assertEquals(16, password.length)
        assertTrue(password.any { it.isUpperCase() })
        assertTrue(password.any { it.isLowerCase() })
        assertTrue(password.any { it.isDigit() })
        assertTrue(password.any { "!@#$%^&*".contains(it) })
    }

    @Test
    fun randomPasswordMinimumLength() {
        assertEquals(8, IdentityGenerator.randomPassword(8).length)
    }
}
