package com.ronys.blacksky

import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.EditText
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
import com.ronys.blacksky.session.UserAgentPool
import com.ronys.blacksky.tools.ConfigurableSmsProvider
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
        webView.settings.databaseEnabled = false
        webView.settings.setSaveFormData(false)
        webView.settings.setSavePassword(false)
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
            "fb" -> webView.loadUrl(DEFAULT_HOME_URL)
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
        val url = webView.url ?: run { toast(getString(R.string.toast_no_url)); return }
        val raw = CookieManager.getInstance().getCookie(url)
        val cookies = CookieParser.parseCookies(raw)
        val uid = CookieParser.extractUid(cookies)
        if (uid == null || uid.isBlank()) {
            toast(getString(R.string.toast_no_uid))
            return
        }
        ClipboardHelper.copy(this, uid)
        toast(getString(R.string.toast_uid_copied))
    }

    private fun copyCookies() {
        val url = webView.url ?: run { toast(getString(R.string.toast_no_url)); return }
        val raw = CookieManager.getInstance().getCookie(url)
        if (raw == null || raw.isBlank()) {
            toast(getString(R.string.toast_no_cookies))
            return
        }
        ClipboardHelper.copy(this, raw)
        toast(getString(R.string.toast_cookies_copied))
    }

    private fun showTotpDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_totp, null)
        val secretInput = dialogView.findViewById<EditText>(R.id.totp_secret_input)
        val codeView = dialogView.findViewById<TextView>(R.id.totp_code)
        prefsStore.getTotpSecret(TOTP_SECRET_KEY)?.let { secretInput.setText(it) }
        val secret = secretInput.text.toString().trim()
        if (TotpGenerator.isValidSecret(secret)) {
            prefsStore.setTotpSecret(TOTP_SECRET_KEY, secret)
        }
        updateTotpCode(secretInput, codeView)
        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Refresh") { _, _ -> updateTotpCode(secretInput, codeView) }
            .setNegativeButton("Close") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun updateTotpCode(secretInput: EditText, codeView: TextView) {
        val secret = secretInput.text.toString().trim()
        codeView.text = if (TotpGenerator.isValidSecret(secret)) {
            getString(R.string.totp_current_code, TotpGenerator.generate(secret))
        } else {
            getString(R.string.totp_invalid_secret)
        }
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
        val options = arrayOf(
            getString(R.string.menu_option_home),
            getString(R.string.menu_option_ua),
            getString(R.string.menu_option_about),
            getString(R.string.menu_option_reset)
        )
        AlertDialog.Builder(this)
            .setItems(options) { _, which -> handleMenuSelection(which) }
            .show()
    }

    private fun handleMenuSelection(which: Int) {
        when (which) {
            0 -> webView.loadUrl(DEFAULT_HOME_URL)
            1 -> showUaList()
            2 -> toast(getString(R.string.about_blacksky))
            3 -> clearSession()
        }
    }

    private fun showUaList() {
        val currentUa = webView.settings.userAgentString
        val uas = UserAgentPool.available()
        val text = StringBuilder()
        text.append(getString(R.string.ua_current)).append(": ").append(currentUa)
        text.append("\n")
        text.append(getString(R.string.ua_available)).append(":")
        uas.forEach { text.append("\n").append(it) }
        val textView = TextView(this)
        textView.text = text.toString()
        AlertDialog.Builder(this).setView(textView).show()
    }

    private fun copyName() {
        val name = IdentityGenerator.randomName()
        ClipboardHelper.copy(this, name)
        toast(getString(R.string.toast_name_copied))
    }

    private fun copyPassword() {
        val password = IdentityGenerator.randomPassword()
        ClipboardHelper.copy(this, password)
        toast(getString(R.string.toast_password_copied))
    }

    private fun getNumber() {
        val configured = prefsStore.getString(SMS_NUMBER_KEY, null)
        val provider: SmsProvider = if (configured == null || configured.isBlank()) {
            StubSmsProvider()
        } else {
            ConfigurableSmsProvider(configured)
        }
        val number = provider.fetchNumber()
        if (number == null || number.isBlank()) {
            toast(getString(R.string.toast_not_configured))
            return
        }
        ClipboardHelper.copy(this, number)
        toast(getString(R.string.toast_number, number))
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

    companion object {
        private const val TOTP_SECRET_KEY = "totp_secret"
        private const val SMS_NUMBER_KEY = "sms_number"
    }
}
