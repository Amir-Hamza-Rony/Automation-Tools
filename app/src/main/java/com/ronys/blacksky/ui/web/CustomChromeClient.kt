package com.ronys.blacksky.ui.web

import android.os.Message
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.EditText
import androidx.appcompat.app.AlertDialog

class CustomChromeClient(private val webView: WebView) : WebChromeClient() {

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val popup = WebView(view.context)
        popup.settings.javaScriptEnabled = view.settings.javaScriptEnabled
        popup.settings.loadsImagesAutomatically = view.settings.loadsImagesAutomatically
        popup.settings.cacheMode = view.settings.cacheMode
        // Keep the popup on the same locked UA and zoom policy as the
        // parent WebView (no stale/default UA leaking into popups).
        popup.settings.setUserAgentString(view.settings.userAgentString)
        popup.settings.setSupportZoom(view.settings.supportZoom())
        popup.settings.setBuiltInZoomControls(view.settings.builtInZoomControls)
        popup.settings.setDisplayZoomControls(view.settings.displayZoomControls)
        popup.webViewClient = view.webViewClient
        popup.webChromeClient = this
        popup.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        // The popup WebView has been created and configured.
        resultMsg.sendToTarget()
        return true
    }

    override fun onCloseWindow(webView: WebView) {
        (webView.parent as? ViewGroup)?.removeView(webView)
    }

    override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
        AlertDialog.Builder(view.context)
            .setTitle("Notice")
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> result.confirm() }
            .show()
        return true
    }

    override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
        AlertDialog.Builder(view.context)
            .setTitle("Confirm")
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> result.confirm() }
            .setNegativeButton("Cancel") { _, _ -> result.cancel() }
            .show()
        return true
    }

    override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean {
        val input = EditText(view.context)
        if (!defaultValue.isNullOrBlank()) {
            input.setText(defaultValue)
        }
        AlertDialog.Builder(view.context)
            .setTitle("Prompt")
            .setMessage(message)
            .setView(input)
            .setPositiveButton("OK") { _, _ -> result.confirm(input.text.toString()) }
            .setNegativeButton("Cancel") { _, _ -> result.cancel() }
            .show()
        return true
    }
}
