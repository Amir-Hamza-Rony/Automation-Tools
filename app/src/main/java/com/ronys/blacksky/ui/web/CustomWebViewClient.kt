package com.ronys.blacksky.ui.web

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

interface WebEventSink {
    fun onUrlChanged(url: String)
    fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean)
    fun onPageFinished()
    fun onReceivedError()
}

class CustomWebViewClient(
    private val events: WebEventSink,
    private val isLite: () -> Boolean
) : WebViewClient() {

    override fun onPageStarted(view: WebView, url: String, bitmap: Bitmap?) {
        events.onUrlChanged(url)
    }

    override fun onPageFinished(view: WebView, url: String) {
        events.onUrlChanged(url)
        events.onPageFinished()
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        events.onReceivedError()
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (isLite() && isBlockedHost(request.url.toString())) return true
        return false
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (isLite() && isBlockedHost(request.url.toString())) return null
        return super.shouldInterceptRequest(view, request)
    }

    private fun isBlockedHost(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return false
        return blockedHosts.any { host == it || host.endsWith(".$it") }
    }

    companion object {
        private val blockedHosts = setOf(
            "youtube.com",
            "youtube-nocookie.com",
            "googlevideo.com",
            "doubleclick.net",
            "googletagmanager.com",
            "google-analytics.com"
        )
    }
}
