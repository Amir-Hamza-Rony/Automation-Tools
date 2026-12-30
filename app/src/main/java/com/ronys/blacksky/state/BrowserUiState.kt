package com.ronys.blacksky.state

const val DEFAULT_HOME_URL = "https://m.facebook.com"

data class BrowserUiState(
    val currentUrl: String = DEFAULT_HOME_URL,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val liteMode: Boolean = false,
    val statusLine: String = "• Ready • ",
    val deviceSummary: String = "",
    val cookies: List<String> = emptyList()
)
