package com.ronys.blacksky

import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.ronys.blacksky.databinding.ActivityMainBinding
import com.ronys.blacksky.infra.ClipboardHelper
import com.ronys.blacksky.infra.PrefsStore
import com.ronys.blacksky.session.CookieParser
import com.ronys.blacksky.session.SessionCleaner
import com.ronys.blacksky.tools.IdentityGenerator
import com.ronys.blacksky.tools.SmsProvider
import com.ronys.blacksky.tools.StubSmsProvider
import com.ronys.blacksky.tools.TotpGenerator
import com.ronys.blacksky.ui.components.AddressBar
import com.ronys.blacksky.ui.components.ControlGrid
import com.ronys.blacksky.ui.components.StatusBanner
import com.ronys.blacksky.ui.web.CustomChromeClient
import com.ronys.blacksky.ui.web.CustomWebViewClient
import com.ronys.blacksky.ui.web.WebEventSink
import com.ronys.blacksky.state.DEFAULT_HOME_URL
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var webView: WebView
    private lateinit var viewModel: MainViewModel
    private lateinit var prefsStore: PrefsStore
    private lateinit var statusBanner: StatusBanner
    private var isLite = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefsStore = PrefsStore(this)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        webView = binding.webview
        isLite = prefsStore.isLiteMode()
        configureWebSettings()
        setupWebViewClient()
        webView.webChromeClient = CustomChromeClient(webView)

        statusBanner = StatusBanner(binding.statusBanner)
        ControlGrid(binding) { action -> onAction(action) }
        AddressBar(binding, webView, { isLite }, { enabled -> applyLite(enabled) })

        observeViewModel()

        webView.loadUrl(DEFAULT_HOME_URL)
    }

    // ---------------------------------------------------------------------
    // WebView setup
    // ---------------------------------------------------------------------

    private fun configureWebSettings() {
        webView.settings.javaScriptEnabled = true
        webView.settings.loadsImagesAutomatically = !isLite
        webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
        webView.settings.domStorageEnabled = true
    }

    private fun setupWebViewClient() {
        webView.webViewClient = CustomWebViewClient(
            events = object : WebEventSink {
                override fun onUrlChanged(url: String) {
                    viewModel.updateUrl(url)
                    val status = "• Ready • " + deviceSummary()
                    viewModel.setStatusLine(status)
                }

                override fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
                    viewModel.updateNavigation(canGoBack, canGoForward)
                    binding.btnBack.isEnabled = canGoBack
                    binding.btnForward.isEnabled = canGoForward
                }
            },
            isLite = { isLite }
        )
    }

    // ---------------------------------------------------------------------
    // MVVM observation
    // ---------------------------------------------------------------------

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.state.collect { state ->
                statusBanner.set(state.statusLine)
                if (state.currentUrl.isNotBlank()) {
                    binding.urlInput.setText(state.currentUrl)
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Action handling
    // ---------------------------------------------------------------------

    private fun onAction(action: String) {
        when (action) {
            "fb" -> webView.loadUrl("https://www.facebook.com")
            "copy_uid" -> copyUid()
            "cookie" -> copyCookies()
            "2fa" -> showTotpDialog()
            "clear" -> clearSession()
            "menu" -> showMenu()
            "names" -> copyName()
            "password" -> copyPassword()
            "get_number" -> getNumber()
        }
    }

    private fun copyUid() {
        val url = webView.url ?: return
        val raw = CookieManager.getInstance().getCookie(url)
        val cookies = CookieParser.parseCookies(raw)
        val uid = CookieParser.extractUid(cookies)
        if (uid.isNullOrBlank()) {
            toast("No UID cookie found")
            return
        }
        ClipboardHelper.copy(this, uid)
        toast("UID copied")
    }

    private fun copyCookies() {
        val url = webView.url ?: run { toast("No page loaded"); return }
        val raw = CookieManager.getInstance().getCookie(url)
        val cookies = CookieParser.parseCookies(raw)
        if (cookies.isEmpty()) {
            toast("No cookies found")
            return
        }
        val text = cookies.joinToString("; ") { "${it.name}=${it.value}" }
        ClipboardHelper.copy(this, text)
        toast("Cookies copied")
    }

    private fun showTotpDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_totp, null)
        val secretInput = dialogView.findViewById<EditText>(R.id.totp_secret_input)
        val codeView = dialogView.findViewById<TextView>(R.id.totp_code)
        val secret = secretInput.text.toString().trim()
        if (!TotpGenerator.isValidSecret(secret)) {
            toast("Enter a TOTP secret")
            return
        }
        prefsStore.setTotpSecret(secret, secret)
        val code = TotpGenerator.generate(secret)
        codeView.text = getString(R.string.totp_current_code, code)
        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Refresh") { _, _ ->
                codeView.text = getString(R.string.totp_current_code, TotpGenerator.generate(secret))
            }
            .setNegativeButton("Close") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun clearSession() {
        val cleaner = SessionCleaner(webView)
        cleaner.clear {
            runOnUiThread {
                val summary = "• Cleared • " + deviceSummary()
                statusBanner.set(summary)
                viewModel.setStatusLine(summary)
                webView.loadUrl(DEFAULT_HOME_URL)
            }
        }
    }

    private fun showMenu() {
        val popup = PopupMenu(this, binding.root)
        popup.menuInflater.inflate(R.menu.menu_popup, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_toggle_lite -> {
                    toggleLite()
                    true
                }
                R.id.menu_clear -> {
                    clearSession()
                    true
                }
                R.id.menu_about -> {
                    toast("Black Sky v1.0")
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun copyName() {
        val name = IdentityGenerator.randomName()
        ClipboardHelper.copy(this, name)
        toast("Name copied")
    }

    private fun copyPassword() {
        val password = IdentityGenerator.randomPassword()
        ClipboardHelper.copy(this, password)
        toast("Password copied")
    }

    private fun getNumber() {
        val provider: SmsProvider = StubSmsProvider()
        val number = provider.fetchNumber()
        if (number != null) {
            toast(getString(R.string.toast_number, number))
        } else {
            toast("No number available")
        }
    }

    // ---------------------------------------------------------------------
    // Lite mode
    // ---------------------------------------------------------------------

    private fun applyLite(enabled: Boolean) {
        isLite = enabled
        prefsStore.setLiteMode(enabled)
        webView.settings.loadsImagesAutomatically = !enabled
        binding.btnLite.text = if (enabled) "Lite: ON" else "Lite: OFF"
        viewModel.setLiteMode(enabled)
    }

    private fun toggleLite() {
        applyLite(!isLite)
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private fun deviceSummary(): String {
        val model = Build.MODEL
        val ua = webView.settings.userAgentString
        val match = Regex("Chrome/(\\d+)").find(ua)
        val chrome = match?.groupValues?.get(1) ?: "unknown"
        return "$model (Chrome $chrome)"
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
