package com.edosko.wp.crypto

import java.io.File
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class Crypt15HeaderParser {
    fun parse(encrypted: ByteArray): Crypt14Header {
        if (encrypted.isEmpty()) throw Crypt14Exception("Empty crypt15 file")
        var offset = 0
        val protobufSize = encrypted[offset].toInt() and 0xFF
        offset += 1
        if (offset < encrypted.size && encrypted[offset] == 1.toByte()) offset += 1
        val protobufBytes = encrypted.copyOfRange(offset, offset + protobufSize)
        val iv = extractIv(protobufBytes)
        val jidSuffix = extractJidSuffix(protobufBytes)
        return Crypt14Header(iv, jidSuffix)
    }

    private fun extractIv(proto: ByteArray): ByteArray {
        var i = 0
        while (i < proto.size) {
            val tag = proto[i].toInt() and 0xFF
            val wireType = tag and 0x07
            i++
            if (wireType == 2 && i < proto.size) {
                val len = proto[i].toInt() and 0xFF
                i++
                if (len == 16 && i + 16 <= proto.size) {
                    return proto.copyOfRange(i, i + 16)
                }
                i += len
            } else if (wireType == 0) {
                while (i < proto.size && proto[i] != 0.toByte()) i++
            } else {
                break
            }
        }
        throw Crypt14Exception("crypt15 IV bulunamadi")
    }

    private fun extractJidSuffix(proto: ByteArray): String {
        val text = proto.toString(Charsets.ISO_8859_1)
        return Regex("\\d{2}").findAll(text).map { it.value }.lastOrNull() ?: "??"
    }
}

class Crypt15Decryptor(
    private val keyParser: Key15Parser = Key15Parser(),
    private val headerParser: Crypt15HeaderParser = Crypt15HeaderParser()
) {
    fun decrypt(keyFile: File, crypt15File: File, outputDb: File): Crypt14Header {
        val aesKey = keyParser.parse(keyFile.readBytes())
        val encrypted = crypt15File.readBytes()
        val header = headerParser.parse(encrypted)
        val headerSize = computeHeaderSize(encrypted)
        val payload = encrypted.copyOfRange(headerSize, encrypted.size)
        val decrypted = decryptPayload(aesKey, header.iv, payload)
        val finalBytes = tryDecompress(decrypted)
        outputDb.parentFile?.mkdirs()
        outputDb.writeBytes(finalBytes)
        return header
    }

    private fun computeHeaderSize(data: ByteArray): Int {
        var offset = 1
        if (offset < data.size && data[offset] == 1.toByte()) offset += 1
        val protobufSize = data[0].toInt() and 0xFF
        return 1 + (if (data.getOrNull(1) == 1.toByte()) 1 else 0) + protobufSize
    }

    private fun decryptPayload(aesKey: ByteArray, iv: ByteArray, payload: ByteArray): ByteArray {
        if (payload.size < 32) throw Crypt14Exception("Payload too short")
        val checksum = payload.copyOfRange(payload.size - 16, payload.size)
        val authTag = payload.copyOfRange(payload.size - 32, payload.size - 16)
        val encryptedData = payload.copyOfRange(0, payload.size - 32)

        val md = java.security.MessageDigest.getInstance("MD5")
        md.update(encryptedData)
        md.update(authTag)
        val isMultifile = !md.digest().contentEquals(checksum)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))

        return if (isMultifile) {
            val part1 = cipher.update(encryptedData) ?: ByteArray(0)
            val part2 = cipher.doFinal(checksum) ?: ByteArray(0)
            part1 + part2
        } else {
            cipher.doFinal(encryptedData + authTag) ?: throw Crypt14Exception("crypt15 decrypt failed")
        }
    }

    private fun tryDecompress(data: ByteArray): ByteArray {
        return try {
            val inflater = Inflater()
            inflater.setInput(data)
            val buffer = ByteArray(data.size * 4)
            val count = inflater.inflate(buffer)
            inflater.end()
            buffer.copyOf(count)
        } catch (_: Exception) {
            data
        }
    }

    fun findCrypt15Files(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".crypt15", ignoreCase = true) }.toList()
}
