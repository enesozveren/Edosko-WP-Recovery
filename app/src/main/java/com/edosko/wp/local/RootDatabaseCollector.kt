package com.edosko.wp.local

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/** /data/data/com.whatsapp/databases — accessible only with root. */
class RootDatabaseCollector(private val context: Context) {

    private val databaseDirs = listOf(
        "/data/data/com.whatsapp/databases",
        "/data/data/com.whatsapp.w4b/databases"
    )

    fun collectCrypt14Files(): List<File> {
        if (!RootHelper.isRootAvailable()) return emptyList()

        val tempDir = File(context.cacheDir, "root_databases").also {
            if (it.exists()) it.deleteRecursively()
            it.mkdirs()
        }
        val copied = mutableListOf<File>()

        for (dir in databaseDirs) {
            val quotedDir = shellQuote(dir)
            val listResult = RootHelper.suCommand("ls -1 $quotedDir 2>/dev/null")
            if (!listResult.success) continue

            listResult.stdout.toString(Charsets.UTF_8)
                .lineSequence()
                .map { it.trim() }
                .filter { it.contains("crypt14", ignoreCase = true) }
                .forEach { name ->
                    val source = "$dir/$name"
                    val dest = File(tempDir, name)
                    if (dest.exists()) return@forEach
                    val cat = RootHelper.suCommand("cat ${shellQuote(source)}")
                    if (cat.success && cat.stdout.isNotEmpty()) {
                        FileOutputStream(dest).use { it.write(cat.stdout) }
                        if (dest.length() > 0) copied.add(dest)
                    }
                }
        }
        return copied.distinctBy { it.name }
    }

    private fun shellQuote(path: String): String =
        "'" + path.replace("'", "'\\''") + "'"
}
