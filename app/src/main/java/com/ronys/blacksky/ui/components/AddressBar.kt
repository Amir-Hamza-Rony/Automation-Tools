package com.ronys.blacksky.ui.components

import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import com.ronys.blacksky.databinding.ActivityMainBinding
import com.ronys.blacksky.state.DEFAULT_HOME_URL
import java.util.Locale

class AddressBar(
    private val binding: ActivityMainBinding,
    private val webView: WebView,
    private val currentLite: () -> Boolean,
    private val onToggleLite: (Boolean) -> Unit
) {
    init {
        binding.btnBack.setOnClickListener { webView.goBack() }
        binding.btnForward.setOnClickListener { webView.goForward() }
        binding.btnHome.setOnClickListener {
            // Clear any transient popup/sub-view, then navigate home.
            webView.evaluateJavascript("try { window.open = null; } catch (e) {} void 0;", null)
            loadUrlWithLanguage(DEFAULT_HOME_URL)
        }
        binding.btnReload.setOnClickListener { webView.reload() }

        binding.btnLite.setOnClickListener {
            val newValue = !currentLite()
            onToggleLite(newValue)
        }

        binding.urlInput.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                v?.let { loadUrlWithLanguage(it.text.toString()) }
                true
            } else {
                false
            }
        }
    }

    /** Loads a URL with the device locale as the Accept-Language header. */
    private fun loadUrlWithLanguage(url: String) {
        val headers = mapOf("Accept-Language" to Locale.getDefault().toLanguageTag())
        webView.loadUrl(url, headers)
    }
}
