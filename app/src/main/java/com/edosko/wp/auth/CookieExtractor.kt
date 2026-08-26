package com.edosko.wp.auth

import android.content.Context
import android.webkit.CookieManager
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class CookieExtractor {
    fun extractOAuthToken(): String? {
        val cookies = CookieManager.getInstance().getCookie("https://accounts.google.com")
            ?: CookieManager.getInstance().getCookie("https://google.com")
            ?: return null
        return cookies.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("oauth_token=") }
            ?.substringAfter("oauth_token=")
            ?.takeIf { it.isNotBlank() }
    }
}

class TokenStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "edosko_wp_tokens",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveMasterToken(email: String, masterToken: String, androidId: String) {
        prefs.edit()
            .putString("email", email)
            .putString("master_token", masterToken)
            .putString("android_id", androidId)
            .apply()
    }

    fun getEmail(): String? = prefs.getString("email", null)
    fun getMasterToken(): String? = prefs.getString("master_token", null)
    fun getAndroidId(): String? = prefs.getString("android_id", null)

    fun hasValidSession(): Boolean =
        !getMasterToken().isNullOrBlank() && !getAndroidId().isNullOrBlank()

    fun clearSession() {
        prefs.edit().clear().apply()
    }
}
