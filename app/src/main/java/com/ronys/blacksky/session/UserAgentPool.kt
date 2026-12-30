package com.ronys.blacksky.session

object UserAgentPool {

    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 11; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"
    )

    private var index = 0

    fun next(): String {
        val ua = userAgents[index % userAgents.size]
        index = (index + 1) % userAgents.size
        return ua
    }

    fun rotate() {
        next()
    }

    fun available(): List<String> = userAgents.toList()
}
