package com.ronys.blacksky.tools

interface SmsProvider {
    fun fetchNumber(): String?
}

class StubSmsProvider : SmsProvider {
    override fun fetchNumber(): String? = null
}

class ConfigurableSmsProvider(private val number: String?) : SmsProvider {
    override fun fetchNumber(): String? = number
}
