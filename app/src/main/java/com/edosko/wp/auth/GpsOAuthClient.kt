package com.edosko.wp.auth

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class GpsOAuthClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val AUTH_URL = "https://android.googleapis.com/auth"
        private const val EXCHANGE_CLIENT_SIG = "38918a453d07199354f8b19af05ec6562ced5788"
        private const val WA_CLIENT_SIG = "38a0f7d505fe18fec64fbf343ecaaaf310dbd799"
    }

    @Throws(GpsAuthException::class)
    fun exchangeToken(email: String, oauthToken: String, androidId: String): String {
        val body = FormBody.Builder()
            .add("accountType", "HOSTED_OR_GOOGLE")
            .add("Email", email)
            .add("has_permission", "1")
            .add("add_account", "1")
            .add("ACCESS_TOKEN", "1")
            .add("Token", oauthToken)
            .add("service", "ac2dm")
            .add("source", "android")
            .add("androidId", androidId)
            .add("device_country", "us")
            .add("operatorCountry", "us")
            .add("lang", "en")
            .add("sdk_version", "17")
            .add("google_play_services_version", "240913000")
            .add("client_sig", EXCHANGE_CLIENT_SIG)
            .add("callerSig", EXCHANGE_CLIENT_SIG)
            .add("droidguard_results", "dummy123")
            .build()

        val response = postAuth(body)
        if ("Error" in response) {
            throw GpsAuthException(response["Error"] ?: "exchange_token failed")
        }
        return response["Token"] ?: throw GpsAuthException("Token missing in response")
    }

    @Throws(GpsAuthException::class)
    fun getAuthToken(masterToken: String, androidId: String): String {
        val body = FormBody.Builder()
            .add("accountType", "HOSTED_OR_GOOGLE")
            .add("has_permission", "1")
            .add("Token", masterToken)
            .add("service", "oauth2:https://www.googleapis.com/auth/drive.appdata")
            .add("source", "android")
            .add("androidId", androidId)
            .add("app", "com.whatsapp")
            .add("client_sig", WA_CLIENT_SIG)
            .add("device_country", "us")
            .add("operatorCountry", "us")
            .add("lang", "en")
            .add("sdk_version", "17")
            .add("google_play_services_version", "240913000")
            .build()

        val response = postAuth(body)
        if ("Error" in response) {
            throw GpsAuthException(response["Error"] ?: "get_auth_token failed")
        }
        return response["Auth"] ?: throw GpsAuthException("Auth missing in response")
    }

    private fun postAuth(body: FormBody): Map<String, String> {
        val request = Request.Builder()
            .url(AUTH_URL)
            .post(body)
            .header("User-Agent", "GoogleAuth/1.4")
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful && text.isBlank()) {
                throw GpsAuthException("HTTP ${response.code}")
            }
            return parseKeyValueResponse(text)
        }
    }

    private fun parseKeyValueResponse(text: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (line in text.lines()) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                result[line.substring(0, idx)] = line.substring(idx + 1)
            }
        }
        return result
    }
}

class GpsAuthException(message: String) : Exception(message)
