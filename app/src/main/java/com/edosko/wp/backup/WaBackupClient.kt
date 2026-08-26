package com.edosko.wp.backup

import com.edosko.wp.auth.GpsAuthException
import com.edosko.wp.auth.GpsOAuthClient
import com.edosko.wp.model.BackupFileEntry
import com.edosko.wp.model.BackupInfo
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WaBackupClient(
    private var authToken: String,
    private val masterToken: String,
    private val androidId: String,
    private val gpsOAuth: GpsOAuthClient = GpsOAuthClient(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val BASE = "https://backup.googleapis.com/v1"
        private const val USER_AGENT = "EdoskoWP/2.6.1"
    }

    fun listBackups(): List<BackupInfo> {
        val result = mutableListOf<BackupInfo>()
        var pageToken: String? = null
        do {
            val path = buildString {
                append("$BASE/clients/wa/backups")
                if (pageToken != null) append("?pageToken=${URLEncoder.encode(pageToken, "UTF-8")}")
            }
            val json = getJson(path)
            val arr = json.optJSONArray("backups") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val name = item.getString("name")
                result.add(
                    BackupInfo(
                        name = name,
                        phoneNumber = name.substringAfterLast('/'),
                        updateTime = item.optString("updateTime", ""),
                        totalSizeBytes = item.optJSONObject("sizeBytes")?.optString("total")?.toLongOrNull()
                            ?: item.optLong("sizeBytes", 0),
                        chatSizeBytes = item.optJSONObject("sizeBytes")?.optString("chat")?.toLongOrNull() ?: 0
                    )
                )
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        return result
    }

    fun listFiles(backupName: String): List<BackupFileEntry> {
        val result = mutableListOf<BackupFileEntry>()
        var pageToken: String? = null
        do {
            val path = buildString {
                append("$BASE/$backupName/files")
                if (pageToken != null) append("?pageToken=${URLEncoder.encode(pageToken, "UTF-8")}")
            }
            val json = getJson(path)
            val arr = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val apiPath = item.getString("name")
                val parts = apiPath.split("/")
                val relative = if (parts.size > 5) parts.drop(5).joinToString("/") else apiPath
                result.add(
                    BackupFileEntry(
                        apiPath = apiPath,
                        relativePath = relative,
                        hash = item.optString("hash", ""),
                        size = item.optJSONObject("sizeBytes")?.optString("total")?.toLongOrNull()
                            ?: item.optLong("sizeBytes", 0)
                    )
                )
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)
        return result
    }

    fun downloadStream(apiPath: String): okhttp3.Response {
        val encoded = apiPath.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8") }
        val url = "$BASE/$encoded?alt=media"
        return getRequest(url, stream = true)
    }

    fun refreshAuthToken() {
        authToken = gpsOAuth.getAuthToken(masterToken, androidId)
    }

    private fun getJson(url: String): JSONObject {
        getRequest(url, stream = false).use { response ->
            if (response.code == 401) {
                refreshAuthToken()
                getRequest(url, stream = false).use { retry ->
                    val body = retry.body?.string() ?: "{}"
                    if (!retry.isSuccessful) throw WaBackupException("HTTP ${retry.code}: $body")
                    return JSONObject(body)
                }
            }
            val body = response.body?.string() ?: "{}"
            if (!response.isSuccessful) throw WaBackupException("HTTP ${response.code}: $body")
            return JSONObject(body)
        }
    }

    private fun getRequest(url: String, stream: Boolean): okhttp3.Response {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $authToken")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val response = client.newCall(request).execute()
        if (response.code == 401 && !stream) return response
        if (response.code == 401) {
            refreshAuthToken()
            val retry = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $authToken")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            response.close()
            return client.newCall(retry).execute()
        }
        return response
    }
}

class WaBackupException(message: String) : Exception(message)
