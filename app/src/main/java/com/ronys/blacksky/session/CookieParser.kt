package com.ronys.blacksky.session

data class Cookie(val name: String, val value: String)

object CookieParser {

    fun parseCookies(raw: String?): List<Cookie> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(";").mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val name = trimmed.substring(0, eq).trim()
            if (name.isEmpty()) return@mapNotNull null
            Cookie(name, trimmed.substring(eq + 1).trim())
        }
    }

    fun extractUid(cookies: List<Cookie>): String? {
        val uid = extractCookie(cookies, "c_user")
        return uid?.takeIf { it.isNotEmpty() }
    }

    fun extractCookie(cookies: List<Cookie>, name: String): String? =
        cookies.firstOrNull { it.name == name }?.value
}
