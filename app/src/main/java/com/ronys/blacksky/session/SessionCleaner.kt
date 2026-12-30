package com.ronys.blacksky.session

import android.webkit.WebView
import android.webkit.WebViewDatabase
import android.webkit.ValueCallback
import android.webkit.CookieManager

class SessionCleaner(private val webView: WebView?) {

    fun clear(onComplete: () -> Unit) {
        CookieManager.getInstance().removeAllCookies(object : ValueCallback<Boolean> {
            override fun onReceiveValue(value: Boolean) {
                wipeWebStorage()
                webView?.clearCache(true)
                webView?.clearHistory()
                webView?.clearFormData()
                clearFormDataStore()
                rotateUserAgent()
                onComplete()
            }
        })
    }

    private fun wipeWebStorage() {
        if (webView == null) return
        webView.evaluateJavascript(
            "try{window.localStorage.clear();}catch(e){}try{window.sessionStorage.clear();}catch(e){};void 0;",
            null
        )
    }

    private fun clearFormDataStore() {
        val context = webView?.context ?: return
        WebViewDatabase.getInstance(context).clearFormData()
    }

    private fun rotateUserAgent() {
        val view = webView ?: return
        view.settings.setUserAgentString(UserAgentPool.next())
    }
}
