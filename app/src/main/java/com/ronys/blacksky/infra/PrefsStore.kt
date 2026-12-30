@file:Suppress("DEPRECATION")

package com.ronys.blacksky.infra

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

@Suppress("DEPRECATION")
class PrefsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secretPrefs: SharedPreferences? = createSecretPrefs(context)

    fun isLiteMode(): Boolean = prefs.getBoolean(LITE_KEY, false)

    fun setLiteMode(enabled: Boolean) {
        prefs.edit().putBoolean(LITE_KEY, enabled).apply()
    }

    fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    fun setString(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }

    fun getTotpSecret(key: String): String? = secretPrefs?.getString(key, null)

    fun setTotpSecret(key: String, secret: String?) {
        val store = secretPrefs
        if (store == null) {
            // Fallback (should not happen on API 24+ where Keystore is available)
            setString("secret_" + key, secret)
            return
        }
        if (secret == null) {
            store.edit().remove(key).apply()
        } else {
            store.edit().putString(key, secret).apply()
        }
    }

    @Suppress("DEPRECATION")
    private fun createSecretPrefs(context: Context): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(context).build()
            EncryptedSharedPreferences.create(
                context,
                SECRET_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "blacksky_prefs"
        private const val SECRET_PREFS_NAME = "blacksky_totp_secrets"
        private const val LITE_KEY = "lite_mode"
    }
}

