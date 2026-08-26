package com.edosko.wp.local

import android.content.Context
import android.os.Environment
import java.io.File

data class DatabaseScanResult(
    val files: List<File>,
    val sourceDir: File?
) {
    val count: Int get() = files.size
    val found: Boolean get() = files.isNotEmpty()
}

class DatabaseScanner(private val context: Context) {

    fun scan(): DatabaseScanResult {
        val files = findCrypt14Files()
        val sourceDir = files.firstOrNull()?.parentFile?.takeIf { it.isDirectory }
        return DatabaseScanResult(files, sourceDir)
    }

    fun findCrypt14Files(): List<File> {
        val results = mutableListOf<File>()
        for (dir in candidateDirs()) {
            if (!dir.isDirectory) continue
            dir.listFiles()
                ?.filter { it.isFile && isCrypt14Database(it.name) }
                ?.let { results.addAll(it) }
        }
        return results.distinctBy { it.absolutePath }
    }

    private fun isCrypt14Database(name: String): Boolean =
        name.endsWith(".crypt14", ignoreCase = true) ||
            name.equals("msgstore.db.crypt14", ignoreCase = true) ||
            name.contains("msgstore", ignoreCase = true) && name.contains("crypt14", ignoreCase = true)

    private fun candidateDirs(): List<File> {
        val paths = linkedSetOf<String>()

        val storageRoots = mutableListOf<String>()
        Environment.getExternalStorageDirectory()?.absolutePath?.let { storageRoots.add(it) }
        storageRoots.add("/storage/emulated/0")
        storageRoots.add("/sdcard")

        context.getExternalFilesDirs(null)?.forEach { dir ->
            dir?.absolutePath
                ?.substringBefore("/Android/")
                ?.takeIf { it.isNotBlank() }
                ?.let { storageRoots.add(it) }
        }

        val relativePaths = listOf(
            "Android/media/com.whatsapp/WhatsApp/Databases",
            "Android/media/com.whatsapp.w4b/WhatsApp/Databases",
            "WhatsApp/Databases",
            "WhatsApp Business/Databases",
            "Documents/WhatsApp/Databases"
        )

        for (root in storageRoots.distinct()) {
            for (relative in relativePaths) {
                paths.add("$root/$relative")
            }
        }

        return paths.map { File(it) }.distinctBy { it.absolutePath }
    }
}
