package com.edosko.wp.crypto

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class Crypt14Header(val iv: ByteArray, val jidSuffix: String)

class Crypt14HeaderParser {
    fun parse(encrypted: ByteArray): Crypt14Header {
        if (encrypted.isEmpty()) throw Crypt14Exception("Empty crypt14 file")
        var offset = 0
        val protobufSize = encrypted[offset].toInt() and 0xFF
        offset += 1
        if (offset < encrypted.size && encrypted[offset] == 1.toByte()) offset += 1
        val protobufBytes = encrypted.copyOfRange(offset, offset + protobufSize)
        offset += protobufSize
        val iv = extractIvFromProtobuf(protobufBytes)
        val jidSuffix = extractJidSuffix(protobufBytes)
        return Crypt14Header(iv, jidSuffix)
    }

    private fun extractIvFromProtobuf(proto: ByteArray): ByteArray {
        val idx = indexOfField(proto, 0x12)
        if (idx >= 0 && idx + 2 < proto.size) {
            val len = proto[idx + 1].toInt() and 0xFF
            if (idx + 2 + len <= proto.size) {
                return proto.copyOfRange(idx + 2, idx + 2 + len)
            }
        }
        throw Crypt14Exception("Could not parse IV from crypt14 header")
    }

    private fun extractJidSuffix(proto: ByteArray): String {
        val text = proto.toString(Charsets.ISO_8859_1)
        val digits = Regex("\\d{2}").findAll(text).map { it.value }.toList()
        return digits.lastOrNull() ?: "??"
    }

    private fun indexOfField(data: ByteArray, tag: Int): Int {
        for (i in 0 until data.size - 1) {
            if (data[i] == tag.toByte()) return i
        }
        return -1
    }
}

class Crypt14Decryptor(
    private val keyParser: Key14Parser = Key14Parser(),
    private val headerParser: Crypt14HeaderParser = Crypt14HeaderParser()
) {
    fun decrypt(keyFile: File, crypt14File: File, outputDb: File): Crypt14Header {
        val keyMaterial = keyParser.parse(keyFile.readBytes())
        val encrypted = crypt14File.readBytes()
        val header = headerParser.parse(encrypted)
        val headerSize = computeHeaderSize(encrypted)
        val payload = encrypted.copyOfRange(headerSize, encrypted.size)
        val decrypted = decryptPayload(keyMaterial.aesKey, header.iv, payload)
        outputDb.parentFile?.mkdirs()
        outputDb.writeBytes(decrypted)
        return header
    }

    private fun computeHeaderSize(data: ByteArray): Int {
        var offset = 1
        if (offset < data.size && data[offset] == 1.toByte()) offset += 1
        val protobufSize = data[0].toInt() and 0xFF
        return 1 + (if (data[1] == 1.toByte()) 1 else 0) + protobufSize
    }

    private fun decryptPayload(aesKey: ByteArray, iv: ByteArray, payload: ByteArray): ByteArray {
        if (payload.size < 32) throw Crypt14Exception("Payload too short")
        val checksum = payload.copyOfRange(payload.size - 16, payload.size)
        val authTag = payload.copyOfRange(payload.size - 32, payload.size - 16)
        val encryptedData = payload.copyOfRange(0, payload.size - 32)

        val md = MessageDigest.getInstance("MD5")
        md.update(encryptedData)
        md.update(authTag)
        val isMultifile = !md.digest().contentEquals(checksum)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(aesKey, "AES")
        val gcmSpec = GCMParameterSpec(128, iv)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)

        return if (isMultifile) {
            val part1 = cipher.update(encryptedData) ?: ByteArray(0)
            val part2 = cipher.doFinal(checksum) ?: ByteArray(0)
            part1 + part2
        } else {
            cipher.doFinal(encryptedData + authTag) ?: throw Crypt14Exception("Decrypt failed")
        }
    }

    fun findCrypt14Files(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".crypt14", ignoreCase = true) }.toList()
}
