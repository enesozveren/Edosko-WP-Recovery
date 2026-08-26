package com.edosko.wp.util

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import com.edosko.wp.model.RecoveryState
import java.io.File

object DeviceInfoHelper {

    fun getAndroidId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "?"

    fun buildDeviceInfo(): String = buildString {
        appendLine("Marka: ${Build.BRAND}")
        appendLine("Model: ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    }.trim()

    fun getFreeSpaceGb(context: Context): Double {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val stat = StatFs(dir.absolutePath)
        return stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
    }

    fun hasEnoughStorage(context: Context, minGb: Double = 10.0): Boolean =
        getFreeSpaceGb(context) >= minGb

    fun isWifiConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
    }
}

object RecoveryStateStore {
    private const val PREFS = "edosko_wp_recovery"
    private const val LAST_PREFS = "edosko_wp_last_recovery"

    fun save(context: Context, state: RecoveryState) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        state.toJsonMap().forEach { (k, v) -> editor.putString(k, v) }
        editor.apply()
    }

    fun load(context: Context): RecoveryState? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains("email")) return null
        val map = prefs.all.mapNotNull { (k, v) ->
            if (v is String) k to v else null
        }.toMap()
        return RecoveryState.fromMap(map)
    }

    fun saveLastCompleted(context: Context, state: RecoveryState) {
        val prefs = context.getSharedPreferences(LAST_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        state.toJsonMap().forEach { (k, v) -> editor.putString(k, v) }
        editor.apply()
    }

    fun loadLastCompleted(context: Context): RecoveryState? {
        val prefs = context.getSharedPreferences(LAST_PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains("email")) return null
        val map = prefs.all.mapNotNull { (k, v) ->
            if (v is String) k to v else null
        }.toMap()
        return RecoveryState.fromMap(map)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun clearLastCompleted(context: Context) {
        context.getSharedPreferences(LAST_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun clearAll(context: Context) {
        clear(context)
        clearLastCompleted(context)
    }
}

object AppPaths {
    fun backupsRoot(context: Context): File =
        File(context.getExternalFilesDir(null), "backups").also { it.mkdirs() }

    fun exportRoot(context: Context): File =
        File(context.getExternalFilesDir(null), "export").also { it.mkdirs() }

    fun workRoot(context: Context): File =
        File(context.getExternalFilesDir(null), "work").also { it.mkdirs() }
}
