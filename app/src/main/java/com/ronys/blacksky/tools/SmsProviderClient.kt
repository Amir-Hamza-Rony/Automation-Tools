package com.ronys.blacksky.tools

interface SmsProvider {
    fun fetchNumber(): String?
}

class StubSmsProvider : SmsProvider {
    override fun fetchNumber(): String = "555-0100"
}
