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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
import java.util.Locale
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

        // Enable edge-to-edge so system bar insets are applied to the root view.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { v, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            WindowInsetsCompat.CONSUMED
        }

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
        AddressBar(binding, webView, { isLite }, { enabled -> applyLite(enabled) })

        binding.swipeRefresh.setOnRefreshListener {
            if (webView.scrollY == 0) refreshPage()
        }

        observeViewModel()

        applyDesktopModeState()
        loadUrlWithLanguage(DEFAULT_HOME_URL)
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
        // Lock the session UA to the active fixed profile (until Clear or a Desktop toggle).
        applyCurrentUserAgent()
    }

    /** Applies the currently selected profile's User-Agent to the WebView settings. */
    private fun applyCurrentUserAgent() {
        webView.settings.setUserAgentString(UserAgentPool.currentUserAgent())
    }

    /** The Accept-Language header value for WebView URL loads. */
    private fun acceptLanguageHeader(): String = Locale.getDefault().toLanguageTag()

    /** Loads a URL with the device locale as the Accept-Language header. */
    private fun loadUrlWithLanguage(url: String) {
        val headers = mapOf("Accept-Language" to acceptLanguageHeader())
        webView.loadUrl(url, headers)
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

                override fun onPageFinished() {
                    binding.swipeRefresh.isRefreshing = false
                }

                override fun onReceivedError() {
                    binding.swipeRefresh.isRefreshing = false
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
            "names" -> copyName()
            "desktop" -> toggleDesktopMode()
        }
    }

    // ---------------------------------------------------------------------
    // Home / refresh navigation
    // ---------------------------------------------------------------------

    private fun navigateHome() {
        // Close any transient popup/overlay, then load the Facebook home page.
        webView.evaluateJavascript("try { window.open = null; } catch (e) {} void 0;", null)
        loadUrlWithLanguage(DEFAULT_HOME_URL)
    }

    private fun refreshPage() {
        val currentUrl = webView.url
        if (currentUrl.isNullOrBlank()) {
            loadUrlWithLanguage(DEFAULT_HOME_URL)
        } else {
            applyCurrentUserAgent()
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
                applyCurrentUserAgent()
                loadUrlWithLanguage(DEFAULT_HOME_URL)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Names
    // ---------------------------------------------------------------------

    private fun copyName() {
        val name = IdentityGenerator.randomName()
        ClipboardHelper.copy(this, name)
        toast(getString(R.string.toast_name_copied))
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
        if (enabled) {
            webView.settings.setUserAgentString(UserAgentPool.desktopUserAgent())
        } else {
            applyCurrentUserAgent()
        }
        binding.actionDesktop.text =
            if (enabled) getString(R.string.action_desktop_on) else getString(R.string.action_desktop_off)
        statusBanner.set(
            if (enabled) getString(R.string.status_desktop_on) else getString(R.string.status_desktop_off)
        )
        if (currentUrl != null && currentUrl.isNotBlank()) {
            loadUrlWithLanguage(currentUrl)
        } else {
            loadUrlWithLanguage(DEFAULT_HOME_URL)
        }
    }

    private fun applyDesktopModeState() {
        webView.settings.useWideViewPort = isDesktop
        webView.settings.loadWithOverviewMode = isDesktop
        if (isDesktop) {
            webView.settings.setUserAgentString(UserAgentPool.desktopUserAgent())
        } else {
            applyCurrentUserAgent()
        }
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
        val tag = when {
            ua.contains("EdgA/") -> {
                val version = Regex("EdgA/(\\d+)").find(ua)?.groupValues?.get(1) ?: "unknown"
                "Edge $version"
            }
            ua.contains("Windows") -> "Desktop"
            else -> {
                val version = Regex("Chrome/(\\d+)").find(ua)?.groupValues?.get(1) ?: "unknown"
                "Chrome $version"
            }
        }
        return "$model ($tag)"
    }

    private fun readyStatus(): String = "• Ready • " + deviceSummary()
    private fun clearedStatus(): String = "• Cleared • " + deviceSummary()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TOTP_SECRET_KEY = "totp_secret"
        private const val DESKTOP_KEY = "desktop_mode"
    }
}
