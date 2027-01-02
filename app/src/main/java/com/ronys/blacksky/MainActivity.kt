package com.ronys.blacksky

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewDatabase
import android.webkit.ValueCallback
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
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var webView: WebView
    private lateinit var viewModel: MainViewModel
    private lateinit var prefsStore: PrefsStore
    private lateinit var statusBanner: StatusBanner
    private var isLite = false

    // Brief debounce/in-progress guard for the Clear action only.
    private var isClearing = false
    private var lastClearAt = 0L

    // Read-only probe result for navigator.userAgentData.platform.
    private var userAgentDataPlatform: String = "unavailable"

    // Desktop mode (wide viewport / desktop UA).
    private var isDesktop = false

    // Accept-Language for request/navigation state. WebSettings has no
    // Accept-Language API on this platform, so the header is applied
    // per request via loadUrl(url, headers).
    private var currentAcceptLanguage: String = Locale.getDefault().toLanguageTag()

    // Handler used to schedule the Clear fallback timeout.
    private val uiHandler = Handler(Looper.getMainLooper())

    // Pending Clear fallback runnable (cancelled once the reset completes).
    private var clearFallback: Runnable? = null

    // Timestamp of the last pull-to-refresh, for the refresh cooldown.
    private var lastRefreshAt = 0L

    // Tracks whether a pull-to-refresh reload is in progress, so a
    // refresh already in progress does not queue a duplicate reload.
    private var isRefreshLoadInProgress = false

    // Safety fallback runnable for the swipe-refresh spinner.
    private var swipeRefreshFallback: Runnable? = null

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
        AddressBar(binding, webView, { isLite }, { enabled -> applyLite(enabled) }, { url ->
            applyLockedWebViewState()
            loadUrlWithLanguage(url)
        })

        observeViewModel()

        applyDesktopModeState()
        probeUserAgentData()
        setupSwipeRefresh()
        loadUrlWithLanguage(DEFAULT_HOME_URL)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Cancel the swipe-refresh spinner safety fallback.
        cancelSwipeRefreshFallback()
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
        // Apply the locked WebView state for the current Desktop mode
        // (viewport flags, coherent UA, zoom policy, Accept-Language sync).
        applyLockedWebViewState()
    }

    /**
     * Applies the current Desktop mode viewport flags and the matching
     * User-Agent (desktop Edge UA when Desktop is on, locked FIXED_EDGE
     * otherwise; Desktop OFF strictly preserves the locked profile UA,
     * zero rotation). Also re-applies the zoom policy and keeps the
     * Accept-Language synchronized.
     * Does not touch any UI.
     */
    private fun applyLockedWebViewState() {
        webView.settings.useWideViewPort = isDesktop
        webView.settings.loadWithOverviewMode = isDesktop
        // Coherent UA for the active mode: the desktop Edge UA when
        // Desktop is ON, the locked FIXED_EDGE UA (zero rotation) when
        // Desktop is OFF.
        webView.settings.setUserAgentString(UserAgentPool.userAgentFor(isDesktop))
        // Re-apply the zoom policy so pinch / mouse-wheel zoom stays
        // available (e.g. after language changes or page loads).
        applyZoomSettings()
        // Keep the Accept-Language in sync for request/navigation state.
        syncAcceptLanguage()
    }

    /**
     * Zoom policy: pinch and mouse-wheel/trackpad zoom are enabled,
     * using the built-in (in-WebView) zoom controls only. displayZoomControls
     * is false so no floating zoom buttons are shown over the UI.
     */
    private fun applyZoomSettings() {
        webView.settings.setSupportZoom(true)
        webView.settings.builtInZoomControls = true
        webView.settings.displayZoomControls = false
    }

    /** The Accept-Language header value for WebView URL loads. */
    private fun acceptLanguageHeader(): String = currentAcceptLanguage

    /** Re-reads the device locale and syncs the Accept-Language. */
    private fun syncAcceptLanguage() {
        currentAcceptLanguage = Locale.getDefault().toLanguageTag()
    }

    /** Loads a URL with the current Accept-Language header. */
    private fun loadUrlWithLanguage(url: String) {
        // Re-apply the locked state (viewport flags, UA and zoom policy)
        // before loading, so the zoom settings are never lost.
        applyLockedWebViewState()
        val headers = mapOf("Accept-Language" to acceptLanguageHeader())
        webView.loadUrl(url, headers)
    }

    /** Wires pull-to-refresh on the SwipeRefreshLayout wrapping the WebView. */
    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setOnRefreshListener {
            // A refresh already in progress must not queue a duplicate reload.
            if (isRefreshLoadInProgress) return@setOnRefreshListener
            val now = System.currentTimeMillis()
            if (now - lastRefreshAt < REFRESH_COOLDOWN_MS) return@setOnRefreshListener
            lastRefreshAt = now
            val currentUrl = webView.url
            val target = if (currentUrl.isNullOrBlank()) DEFAULT_HOME_URL else currentUrl.toString()
            // Mark the reload as in progress and arm the safety fallback
            // that stops the spinner if the reload never finishes.
            isRefreshLoadInProgress = true
            scheduleSwipeRefreshSpinnerFallback()
            binding.swipeRefresh.isRefreshing = true
            applyLockedWebViewState()
            loadUrlWithLanguage(target)
        }
        binding.swipeRefresh.setOnChildScrollUpCallback { parent, child -> webView.scrollY > 0 }
    }

    /** Cancels the swipe-refresh spinner safety fallback, if any. */
    private fun cancelSwipeRefreshFallback() {
        val f = swipeRefreshFallback
        swipeRefreshFallback = null
        if (f != null) uiHandler.removeCallbacks(f)
    }

    /**
     * Schedules the safety fallback that stops the SwipeRefreshLayout
     * spinner after [SWIPE_REFRESH_FALLBACK_TIMEOUT_MS] ms if the
     * triggered reload never completes.
     */
    private fun scheduleSwipeRefreshSpinnerFallback() {
        cancelSwipeRefreshFallback()
        val f = Runnable {
            runOnUiThread {
                // Safety net: if the spinner is still refreshing, stop it.
                if (binding.swipeRefresh.isRefreshing) {
                    stopSwipeRefreshSpinner()
                }
            }
        }
        swipeRefreshFallback = f
        uiHandler.postDelayed(f, SWIPE_REFRESH_FALLBACK_TIMEOUT_MS)
    }

    /**
     * Stops the SwipeRefreshLayout spinner (e.g. after page loading
     * completes) and cancels the safety fallback.
     */
    private fun stopSwipeRefreshSpinner() {
        binding.swipeRefresh.isRefreshing = false
        cancelSwipeRefreshFallback()
        isRefreshLoadInProgress = false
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
            isLite = { isLite },
            // Re-apply the locked state (viewport flags, UA and zoom policy)
            // after each page load so the settings survive language changes,
            // and stop the pull-to-refresh spinner once the load finishes.
            onPageFinished = {
                applyLockedWebViewState()
                stopSwipeRefreshSpinner()
            },
            // On load errors, also stop the pull-to-refresh spinner.
            onPageError = { stopSwipeRefreshSpinner() }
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
            "copy_uid" -> copyUid()
            "cookie" -> copyCookies()
            "clear" -> clearSession()
            "names" -> copyName()
            "desktop" -> toggleDesktopMode()
        }
    }

    // ---------------------------------------------------------------------
    // Navigation
    // ---------------------------------------------------------------------

    private fun navigateHome() {
        // Close any transient popup/sub-view, then load the home URL with the
        // current Accept-Language.
        webView.evaluateJavascript("try { window.open = null; } catch (e) {}", null)
        loadUrlWithLanguage(DEFAULT_HOME_URL)
    }

    // ---------------------------------------------------------------------
    // Copy actions
    // ---------------------------------------------------------------------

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

    // ---------------------------------------------------------------------
    // 2FA (TOTP) dialog
    // ---------------------------------------------------------------------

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

    // ---------------------------------------------------------------------
    // Clear session (race-free full reset)
    // ---------------------------------------------------------------------

    private fun clearSession() {
        // Brief debounce/in-progress guard: ignore repeat taps while a reset is
        // running or within the debounce window, so accidental double taps
        // cannot race. Every other action stays immediate.
        val now = System.currentTimeMillis()
        if (isClearing || now - lastClearAt < CLEAR_DEBOUNCE_MS) return
        isClearing = true
        lastClearAt = now
        requestCookieReset()
    }

    private fun requestCookieReset() {
        // Fallback in case the removeAllCookies callback never fires:
        // force the reset (and release the lock) after a timeout.
        val fallback = Runnable {
            runOnUiThread {
                if (isClearing) {
                    applyClearReset()
                }
            }
        }
        uiHandler.removeCallbacks(fallback)
        uiHandler.postDelayed(fallback, CLEAR_FALLBACK_TIMEOUT_MS)
        clearFallback = fallback
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(object : ValueCallback<Boolean> {
                override fun onReceiveValue(value: Boolean) {
                    try {
                        // removeAllCookies has returned; flush pending cookie removals.
                        cookieManager.flush()
                    } finally {
                        runOnUiThread {
                            applyClearReset()
                        }
                    }
                }
            })
        } catch (t: Throwable) {
            // Never leave the isClearing lock stuck.
            releaseClearLock()
        }
    }

    /** Always releases the isClearing lock and cancels any fallback. */
    private fun releaseClearLock() {
        isClearing = false
        val f = clearFallback
        clearFallback = null
        if (f != null) {
            uiHandler.removeCallbacks(f)
        }
    }

    /** Runs on the UI thread after cookies are removed and flushed. */
    private fun applyClearReset() {
        // Only run if a clear is actually in progress; a superseded call
        // (e.g., the fallback firing after the real callback path) is a no-op.
        if (!isClearing) return
        try {
            // Deep storage reset: clears WebView web storage (localStorage/sessionStorage, Web SQL).
            WebStorage.getInstance().deleteAllData()
            // Drop the cache and history.
            webView.clearCache(true)
            webView.clearHistory()
            // Clear app-level WebView form/session state.
            clearWebViewFormState()
            // Re-apply the locked WebView state for the current mode
            // (viewport flags, UA and zoom policy).
            applyLockedWebViewState()
            val summary = clearedStatus()
            statusBanner.set(summary)
            viewModel.setStatusLine(summary)
            // Restart cleanly with the current Accept-Language.
            loadUrlWithLanguage(DEFAULT_HOME_URL)
        } finally {
            // Always release the lock, on every exit path.
            releaseClearLock()
        }
    }

    /** Clears WebView form data (per-WebView and the app-level WebViewDatabase). */
    private fun clearWebViewFormState() {
        webView.clearFormData()
        val context = webView.context ?: return
        WebViewDatabase.getInstance(context).clearFormData()
    }

    // ---------------------------------------------------------------------
    // Menu
    // ---------------------------------------------------------------------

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
            0 -> navigateHome()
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
        text.append("\n")
        text.append(logUaDiagnostics())
        val textView = TextView(this)
        textView.text = text.toString()
        AlertDialog.Builder(this).setView(textView).show()
    }

    // ---------------------------------------------------------------------
    // Diagnostics
    // ---------------------------------------------------------------------

    /**
     * Safe diagnostics: reports the active UA, platform, language, userAgentData,
     * timezone and viewport/DPR. No Canvas, font or WebRTC probing/overrides.
     */
    private fun logUaDiagnostics(): String {
        val ua = webView.settings.userAgentString ?: ""
        val platform = "${Build.MANUFACTURER} ${Build.MODEL}"
        val language = acceptLanguageHeader()
        val userAgentData = userAgentDataPlatform
        val timezone = TimeZone.getDefault().id
        val viewport = "${webView.width}x${webView.height}"
        val density = resources.displayMetrics.density
        val diag = "UA_CHECK userAgent=$ua platform=$platform language=$language " +
            "userAgentData=$userAgentData timezone=$timezone viewport=$viewport dpr=$density " +
            "desktopMode=$isDesktop"
        Log.d("UA_CHECK", diag)
        return diag
    }

    /** Read-only probe of navigator.userAgentData.platform (no JS injection). */
    private fun probeUserAgentData() {
        webView.evaluateJavascript(
            "JSON.stringify(navigator.userAgentData ? navigator.userAgentData.platform : null)",
            object : ValueCallback<String> {
                override fun onReceiveValue(value: String?) {
                    if (value.isNullOrBlank() || value == "null") return
                    userAgentDataPlatform = value.trim().trim('"')
                }
            }
        )
    }

    // ---------------------------------------------------------------------
    // Names / Password / Get Number
    // ---------------------------------------------------------------------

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
    // Desktop mode
    // ---------------------------------------------------------------------

    private fun toggleDesktopMode() {
        setDesktopMode(!isDesktop)
    }

    private fun setDesktopMode(enabled: Boolean) {
        isDesktop = enabled
        prefsStore.setString(DESKTOP_KEY, enabled.toString())
        val currentUrl = webView.url
        applyLockedWebViewState()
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
        // Emit updated UA_CHECK diagnostics (includes desktopMode state).
        logUaDiagnostics()
    }

    private fun applyDesktopModeState() {
        applyLockedWebViewState()
        binding.actionDesktop.text =
            if (isDesktop) getString(R.string.action_desktop_on) else getString(R.string.action_desktop_off)
        if (isDesktop) {
            statusBanner.set(getString(R.string.status_desktop_on))
        }
        // Emit updated UA_CHECK diagnostics (includes desktopMode state).
        logUaDiagnostics()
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
            ua.contains("Edg/") || ua.contains("EdgA/") -> {
                val version = Regex("(?:EdgA|Edg)/(\\d+)").find(ua)?.groupValues?.get(1) ?: "unknown"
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
        private const val SMS_NUMBER_KEY = "sms_number"
        private const val CLEAR_DEBOUNCE_MS = 500L
        private const val CLEAR_FALLBACK_TIMEOUT_MS = 10_000L
        private const val REFRESH_COOLDOWN_MS = 500L
        private const val SWIPE_REFRESH_FALLBACK_TIMEOUT_MS = 8000L
        private const val DESKTOP_KEY = "desktop_mode"
    }
}
