package com.edosko.wp.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import java.io.File

object BackupFolderHelper {

    data class Stats(val fileCount: Int, val totalBytes: Long)

    private var cachedPath: String? = null
    private var cachedAtMs: Long = 0
    private var cachedStats: Stats? = null

    fun scan(dir: File, maxAgeMs: Long = 15_000): Stats? {
        if (!dir.isDirectory) return null
        val now = System.currentTimeMillis()
        if (cachedPath == dir.absolutePath && now - cachedAtMs < maxAgeMs && cachedStats != null) {
            return cachedStats
        }
        var count = 0
        var bytes = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) {
                count++
                bytes += file.length()
            }
        }
        val stats = Stats(count, bytes)
        cachedPath = dir.absolutePath
        cachedAtMs = now
        cachedStats = stats
        return stats
    }

    fun invalidateCache() {
        cachedPath = null
        cachedStats = null
        cachedAtMs = 0
    }

    fun adbHint(context: Context, dir: File): String {
        val filesRoot = context.getExternalFilesDir(null)?.absolutePath ?: return dir.absolutePath
        val relative = dir.absolutePath.removePrefix(filesRoot).trimStart('/')
        return "adb shell run-as ${context.packageName} ls -la files/$relative"
    }

    fun formatGb(bytes: Long): String =
        String.format("%.2f", bytes / (1024.0 * 1024.0 * 1024.0))

    fun parseRecentNames(raw: String): List<String> =
        raw.split('|').map { it.trim() }.filter { it.isNotBlank() }

    fun pushRecentName(raw: String, name: String, max: Int = 5): String {
        if (name.isBlank()) return raw
        val list = parseRecentNames(raw).toMutableList()
        list.remove(name)
        list.add(0, name)
        while (list.size > max) list.removeAt(list.size - 1)
        return list.joinToString("|")
    }

    fun copyPath(context: Context, dir: File, includeAdbHint: Boolean = true) {
        val text = buildString {
            append(dir.absolutePath)
            if (includeAdbHint) {
                append('\n')
                append(adbHint(context, dir))
            }
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("backup_path", text))
        Toast.makeText(context, context.getString(com.edosko.wp.R.string.backup_path_copied), Toast.LENGTH_SHORT).show()
    }
}
