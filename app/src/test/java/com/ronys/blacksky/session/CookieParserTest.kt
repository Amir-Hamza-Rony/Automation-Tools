package com.ronys.blacksky.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieParserTest {

    @Test
    fun parseSimpleCookieString() {
        val cookies = CookieParser.parseCookies("c_user=uid-123; session=abc; other=1")
        assertEquals(3, cookies.size)
        assertEquals(Cookie("c_user", "uid-123"), cookies[0])
        assertEquals(Cookie("session", "abc"), cookies[1])
        assertEquals(Cookie("other", "1"), cookies[2])
    }

    @Test
    fun parseNull() {
        assertTrue(CookieParser.parseCookies(null).isEmpty())
    }

    @Test
    fun parseBlank() {
        assertTrue(CookieParser.parseCookies("   ").isEmpty())
    }

    @Test
    fun extractUid() {
        val cookies = CookieParser.parseCookies("c_user=uid-123; session=abc")
        assertEquals("uid-123", CookieParser.extractUid(cookies))
    }

    @Test
    fun extractUidMissing() {
        val cookies = CookieParser.parseCookies("session=abc")
        assertNull(CookieParser.extractUid(cookies))
    }

    @Test
    fun extractUidEmptyValue() {
        val cookies = CookieParser.parseCookies("c_user=; session=abc")
        assertNull(CookieParser.extractUid(cookies))
    }

    @Test
    fun extractCookieByName() {
        val cookies = CookieParser.parseCookies("c_user=uid-123; session=abc")
        assertEquals("abc", CookieParser.extractCookie(cookies, "session"))
        assertEquals(null, CookieParser.extractCookie(cookies, "missing"))
    }
}
