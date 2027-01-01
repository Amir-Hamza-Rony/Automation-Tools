package com.ronys.blacksky.ui.components

import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import com.ronys.blacksky.databinding.ActivityMainBinding
import com.ronys.blacksky.state.DEFAULT_HOME_URL

class AddressBar(
    private val binding: ActivityMainBinding,
    private val webView: WebView,
    private val currentLite: () -> Boolean,
    private val onToggleLite: (Boolean) -> Unit,
    private val onLoadUrl: (String) -> Unit
) {
    init {
        binding.btnBack.setOnClickListener { webView.goBack() }
        binding.btnForward.setOnClickListener { webView.goForward() }
        binding.btnHome.setOnClickListener { onLoadUrl(DEFAULT_HOME_URL) }
        binding.btnReload.setOnClickListener {
            val currentUrl = webView.url
            if (currentUrl.isNullOrBlank()) {
                onLoadUrl(DEFAULT_HOME_URL)
            } else {
                onLoadUrl(currentUrl.toString())
            }
        }

        binding.btnLite.setOnClickListener {
            val newValue = !currentLite()
            onToggleLite(newValue)
        }

        binding.urlInput.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                v?.let { onLoadUrl(it.text.toString()) }
                true
            } else {
                false
            }
        }
    }
}
