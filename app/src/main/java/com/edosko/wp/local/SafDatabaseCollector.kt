package com.edosko.wp.local

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream

class SafDatabaseCollector(private val context: Context) {

    fun collectFromTreeUri(treeUri: Uri): List<File> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val tempDir = File(context.cacheDir, "saf_databases").also {
            if (it.exists()) it.deleteRecursively()
            it.mkdirs()
        }
        val copied = mutableListOf<File>()
        collectCrypt14(root, tempDir, copied)
        return copied
    }

    private fun collectCrypt14(dir: DocumentFile, tempDir: File, out: MutableList<File>) {
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                collectCrypt14(child, tempDir, out)
            } else if (child.isFile) {
                val name = child.name ?: continue
                if (!name.contains("crypt14", ignoreCase = true)) continue
                val dest = File(tempDir, name)
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                if (dest.length() > 0) out.add(dest)
            }
        }
    }
}
