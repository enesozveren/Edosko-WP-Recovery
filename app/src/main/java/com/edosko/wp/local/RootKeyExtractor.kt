package com.edosko.wp.local

import java.io.File
import java.io.FileOutputStream

class RootKeyExtractor {

    data class ExtractResult(
        val success: Boolean,
        val sourcePath: String? = null,
        val message: String = ""
    )

    private val keyPaths = listOf(
        "/data/data/com.whatsapp/files/key",
        "/data/data/com.whatsapp.w4b/files/key",
        "/data/data/com.whatsapp/files/encrypted_backup.key",
        "/data/data/com.whatsapp.w4b/files/encrypted_backup.key"
    )

    fun tryExtract(outputFile: File): Boolean = tryExtractDetailed(outputFile).success

    fun tryExtractDetailed(outputFile: File): ExtractResult {
        if (!RootHelper.isRootAvailable()) {
            return ExtractResult(false, message = "Root/su erisimi yok")
        }
        outputFile.parentFile?.mkdirs()
        for (path in keyPaths) {
            if (copyWithSu(path, outputFile)) {
                return ExtractResult(true, path, "Key alindi")
            }
        }
        return ExtractResult(false, message = "Key dosyasi bulunamadi (WhatsApp kurulu mu?)")
    }

    private fun copyWithSu(sourcePath: String, outFile: File): Boolean {
        if (outFile.exists()) outFile.delete()
        val quoted = shellQuote(sourcePath)
        val result = RootHelper.suCommand("cat $quoted")
        if (!result.success || result.stdout.isEmpty()) return false
        FileOutputStream(outFile).use { it.write(result.stdout) }
        return outFile.length() > 0
    }

    private fun shellQuote(path: String): String =
        "'" + path.replace("'", "'\\''") + "'"
}
