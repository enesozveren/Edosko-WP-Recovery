package com.edosko.wp.crypto

import java.io.File

enum class EncryptedDbFormat { CRYPT14, CRYPT15 }

data class EncryptedDbFile(val file: File, val format: EncryptedDbFormat)

/** Unified crypt14 + crypt15 decryption. */
class WhatsappDbDecryptor(
    private val crypt14: Crypt14Decryptor = Crypt14Decryptor(),
    private val crypt15: Crypt15Decryptor = Crypt15Decryptor(),
    private val key14Parser: Key14Parser = Key14Parser(),
    private val key15Parser: Key15Parser = Key15Parser()
) {
    fun findEncryptedDbFiles(dir: File): List<EncryptedDbFile> {
        val result = mutableListOf<EncryptedDbFile>()
        dir.walkTopDown().forEach { f ->
            if (!f.isFile) return@forEach
            when {
                f.name.endsWith(".crypt14", ignoreCase = true) ->
                    result.add(EncryptedDbFile(f, EncryptedDbFormat.CRYPT14))
                f.name.endsWith(".crypt15", ignoreCase = true) ->
                    result.add(EncryptedDbFile(f, EncryptedDbFormat.CRYPT15))
            }
        }
        return result
    }

    fun decrypt(keyFile: File, encrypted: EncryptedDbFile, outputDb: File): Crypt14Header {
        return when (encrypted.format) {
            EncryptedDbFormat.CRYPT14 -> crypt14.decrypt(keyFile, encrypted.file, outputDb)
            EncryptedDbFormat.CRYPT15 -> {
                try {
                    crypt15.decrypt(keyFile, encrypted.file, outputDb)
                } catch (e: Exception) {
                    // Key14 path may still be crypt15 — try decrypt15
                    crypt14.decrypt(keyFile, encrypted.file, outputDb)
                }
            }
        }
    }

    fun detectKeyFormat(keyFile: File): String {
        val bytes = keyFile.readBytes()
        return try {
            key14Parser.parse(bytes)
            "crypt14"
        } catch (_: Exception) {
            try {
                key15Parser.parse(bytes)
                "crypt15"
            } catch (_: Exception) {
                "unknown"
            }
        }
    }
}
