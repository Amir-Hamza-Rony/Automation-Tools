package com.ronys.blacksky.session

import android.content.Context
import android.webkit.WebSettings

object UserAgentPool {

    enum class ProfileMode { FIXED_EDGE, FIXED_DEFAULT }

    // Large built-in mobile UA pool (15+ realistic devices/browsers).
    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 10; SM-G975F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 11; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; Galaxy S23) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 9; Moto G Power) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 8.0; SM-G960F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/113.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 12; SM-A515F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Linux; Android 7.0; SM-G925F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/90.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
        "Mozilla/5.0 (iPad; CPU OS 16_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.0 Mobile/15E148 Safari/604.1",
        "Mozilla/5.0 (Android 10; Mobile; rv:121.0) Gecko/121.0 Firefox/121.0",
        "Mozilla/5.0 (Android 13; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0",
        "Mozilla/5.0 (Android 14; Mobile; rv:130.0) Gecko/130.0 Firefox/130.0",
        "Mozilla/5.0 (Linux; Android 6.0; Moto C) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/80.0.0.0 Mobile Safari/537.36"
    )

    // UA used when Desktop Mode is enabled: a coherent desktop Edge UA
    // (Windows + Chrome + the Edg token; no Mobile token).
    private const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36 Edg/133.0.0.0"

    // Fixed Edge Mobile UA (Android Microsoft Edge, EdgA/...).
    private const val FIXED_EDGE_USER_AGENT = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36 EdgA/133.0.0.0"

    // The active profile mode; FIXED_EDGE is the default.
    var profileMode: ProfileMode = ProfileMode.FIXED_EDGE

    private var appContext: Context? = null

    /**
     * Returns the UA for the active profile mode.
     * In the fixed modes (FIXED_EDGE / FIXED_DEFAULT) the returned UA
     * never changes, so rotation is disabled.
     */
    fun currentUserAgent(): String {
        return when (profileMode) {
            ProfileMode.FIXED_EDGE -> FIXED_EDGE_USER_AGENT
            ProfileMode.FIXED_DEFAULT -> {
                val context = appContext
                if (context == null) FIXED_EDGE_USER_AGENT else defaultDeviceUa(context)
            }
        }
    }

    /**
     * Returns the UA that matches the given Desktop mode state:
     * Desktop ON -> the desktop Edge UA; Desktop OFF -> the locked
     * FIXED_EDGE profile UA (zero rotation).
     */
    fun userAgentFor(isDesktop: Boolean): String =
        if (isDesktop) desktopUserAgent() else currentUserAgent()

    /**
     * Returns the next UA from the pool. Rotation is disabled in the
     * fixed modes (FIXED_EDGE / FIXED_DEFAULT).
     */
    fun next(): String = currentUserAgent()

    fun rotate() {
        next()
    }

    fun available(): List<String> = userAgents.toList()

    fun desktopUserAgent(): String = DESKTOP_USER_AGENT

    fun fixedEdgeUserAgent(): String = FIXED_EDGE_USER_AGENT

    fun defaultDeviceUa(context: Context): String {
        appContext = context.applicationContext
        return WebSettings.getDefaultUserAgent(context)
    }
}
