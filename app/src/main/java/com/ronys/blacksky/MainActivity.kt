package com.ronys.blacksky

import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Button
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
import com.ronys.blacksky.tools.IdentityGenerator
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
    private var isDesktop = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefsStore = PrefsStore(this)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        webView = binding.webview
        isLite = prefsStore.isLiteMode()
        isDesktop = prefsStore.getString(DESKTOP_KEY, null)?.toBoolean() ?: false
        configureWebSettings()
        setupWebViewClient()
        webView.webChromeClient = CustomChromeClient(webView)

        statusBanner = StatusBanner(binding.statusBanner)
        ControlGrid(binding) { action -> onAction(action) }
        binding.actionPassword.setOnLongClickListener {
            showPasswordCustomDialog()
            true
        }
        AddressBar(binding, webView, { isLite }, { enabled -> applyLite(enabled) })

        observeViewModel()

        applyDesktopModeState()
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
        webView.settings.useWideViewPort = false
        webView.settings.loadWithOverviewMode = false
    }

    private fun setupWebViewClient() {
        webView.webViewClient = CustomWebViewClient(
            events = object : WebEventSink {
                override fun onUrlChanged(url: String) {
                    viewModel.updateUrl(url)
                    val status = readyStatus()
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
            "home" -> navigateHome()
            "copy_uid" -> copyUid()
            "cookie" -> copyCookies()
            "2fa" -> showTotpDialog()
            "clear" -> clearSession()
            "refresh" -> refreshPage()
            "names" -> copyName()
            "password" -> copyPassword()
            "desktop" -> toggleDesktopMode()
        }
    }

    // ---------------------------------------------------------------------
    // Home / refresh navigation
    // ---------------------------------------------------------------------

    private fun navigateHome() {
        // Close any transient popup/overlay, then load the Facebook home page.
        webView.evaluateJavascript("try { window.open = null; } catch (e) {} void 0;", null)
        webView.loadUrl(DEFAULT_HOME_URL)
    }

    private fun refreshPage() {
        val currentUrl = webView.url
        if (currentUrl.isNullOrBlank()) {
            webView.loadUrl(DEFAULT_HOME_URL)
        } else {
            webView.reload()
        }
        toast(getString(R.string.toast_reloaded))
    }

    // ---------------------------------------------------------------------
    // Copy actions
    // ---------------------------------------------------------------------

    private fun copyUid() {
        val uid = findCookieUid()
        if (uid.isNullOrBlank()) {
            toast(getString(R.string.toast_no_uid))
            return
        }
        ClipboardHelper.copy(this, uid)
        toast(getString(R.string.toast_uid_copied))
    }

    private fun copyCookies() {
        val raw = cookieCandidateUrls()
            .asSequence()
            .mapNotNull { url -> CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() } }
            .firstOrNull()
        if (raw == null) {
            toast(getString(R.string.toast_no_cookies))
            return
        }
        ClipboardHelper.copy(this, raw)
        toast(getString(R.string.toast_cookies_copied))
    }

    private fun findCookieUid(): String? {
        for (url in cookieCandidateUrls()) {
            val raw = CookieManager.getInstance().getCookie(url) ?: continue
            if (raw.isBlank()) continue
            val uid = CookieParser.extractUid(CookieParser.parseCookies(raw))
            if (!uid.isNullOrBlank()) return uid
        }
        return null
    }

    /** URLs that may hold the Facebook session cookies. */
    private fun cookieCandidateUrls(): List<String> {
        val urls = mutableListOf<String>()
        webView.url?.let { if (it.isNotBlank()) urls.add(it) }
        urls.add(DEFAULT_HOME_URL)
        urls.add("https://www.facebook.com")
        return urls.distinct()
    }

    // ---------------------------------------------------------------------
    // 2FA (TOTP) dialog
    // ---------------------------------------------------------------------

    private fun showTotpDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_totp, null)
        val secretInput = dialogView.findViewById<EditText>(R.id.totp_secret_input)
        val codeView = dialogView.findViewById<TextView>(R.id.totp_code)
        val copyButton = dialogView.findViewById<Button>(R.id.totp_copy_button)
        prefsStore.getTotpSecret(TOTP_SECRET_KEY)?.let { secretInput.setText(it) }
        val secret = normalizeTotpSecret(secretInput.text.toString())
        if (TotpGenerator.isValidSecret(secret)) {
            prefsStore.setTotpSecret(TOTP_SECRET_KEY, secret)
        }
        updateTotpCode(secretInput, codeView)
        copyButton.setOnClickListener {
            val secret = normalizeTotpSecret(secretInput.text.toString())
            if (TotpGenerator.isValidSecret(secret)) {
                val code = codeView.text.toString()
                if (code.isNotBlank()) {
                    ClipboardHelper.copy(this, code)
                    toast(getString(R.string.totp_copied))
                }
            }
        }
        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Refresh") { _, _ -> updateTotpCode(secretInput, codeView) }
            .setNegativeButton("Close") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun updateTotpCode(secretInput: EditText, codeView: TextView) {
        val secret = normalizeTotpSecret(secretInput.text.toString())
        codeView.text = if (TotpGenerator.isValidSecret(secret)) {
            getString(R.string.totp_current_code, TotpGenerator.generate(secret))
        } else {
            getString(R.string.totp_invalid_secret)
        }
    }

    /** Base32 secrets may contain spaces or hyphens; normalize before use. */
    private fun normalizeTotpSecret(secret: String): String =
        secret.replace(" ", "").replace("-", "").trim()

    // ---------------------------------------------------------------------
    // Clear session (race-free full reset)
    // ---------------------------------------------------------------------

    private fun clearSession() {
        val cleaner = SessionCleaner(webView)
        cleaner.clear {
            runOnUiThread {
                val summary = clearedStatus()
                statusBanner.set(summary)
                viewModel.setStatusLine(summary)
                webView.loadUrl(DEFAULT_HOME_URL)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Names / Passwords
    // ---------------------------------------------------------------------

    private fun copyName() {
        val name = IdentityGenerator.randomName()
        ClipboardHelper.copy(this, name)
        toast(getString(R.string.toast_name_copied))
    }

    private fun copyPassword() {
        val custom = prefsStore.getString(PASSWORD_KEY, null)
        if (custom.isNullOrBlank()) {
            showPasswordCustomDialog()
            return
        }
        ClipboardHelper.copy(this, custom)
        toast(getString(R.string.toast_password_copied))
    }

    private fun showPasswordCustomDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_password, null)
        val input = dialogView.findViewById<EditText>(R.id.password_custom_input)
        prefsStore.getString(PASSWORD_KEY, null)?.let { input.setText(it) }
        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.password_dialog_set_custom)) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) {
                    prefsStore.setString(PASSWORD_KEY, value)
                    toast(getString(R.string.toast_password_copied))
                }
            }
            .setNegativeButton(getString(R.string.password_dialog_cancel)) { dialog, _ -> dialog.dismiss() }
            .show()
    }

    // ---------------------------------------------------------------------
    // Desktop mode
    // ---------------------------------------------------------------------

    private fun toggleDesktopMode() {
        setDesktopMode(!isDesktop)
    }

    private fun setDesktopMode(enabled: Boolean) {
        isDesktop = enabled
        prefsStore.setString(DESKTOP_KEY, enabled.toString())
        val currentUrl = webView.url
        webView.settings.useWideViewPort = enabled
        webView.settings.loadWithOverviewMode = enabled
        webView.settings.setUserAgentString(
            if (enabled) UserAgentPool.desktopUserAgent() else UserAgentPool.next()
        )
        binding.actionDesktop.text =
            if (enabled) getString(R.string.action_desktop_on) else getString(R.string.action_desktop_off)
        statusBanner.set(
            if (enabled) getString(R.string.status_desktop_on) else getString(R.string.status_desktop_off)
        )
        if (currentUrl != null && currentUrl.isNotBlank()) {
            webView.loadUrl(currentUrl)
        } else {
            webView.loadUrl(DEFAULT_HOME_URL)
        }
    }

    private fun applyDesktopModeState() {
        webView.settings.useWideViewPort = isDesktop
        webView.settings.loadWithOverviewMode = isDesktop
        webView.settings.setUserAgentString(
            if (isDesktop) UserAgentPool.desktopUserAgent() else UserAgentPool.next()
        )
        binding.actionDesktop.text =
            if (isDesktop) getString(R.string.action_desktop_on) else getString(R.string.action_desktop)
        if (isDesktop) {
            statusBanner.set(getString(R.string.status_desktop_on))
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

    private fun readyStatus(): String = "• Ready • " + deviceSummary()
    private fun clearedStatus(): String = "• Cleared • " + deviceSummary()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TOTP_SECRET_KEY = "totp_secret"
        private const val PASSWORD_KEY = "custom_password"
        private const val DESKTOP_KEY = "desktop_mode"
    }
}
