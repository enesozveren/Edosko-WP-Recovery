package com.edosko.wp.crypto

import java.io.ByteArrayInputStream
import java.io.ObjectInputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil

/** crypt15 / E2E backup key (32-byte root → derived AES key). */
class Key15Parser {

    fun parse(keyFile: ByteArray): ByteArray {
        val root = readRootKey(keyFile)
        if (root.size != 32) throw Crypt14Exception("crypt15 root key 32 byte olmali: ${root.size}")
        return deriveBackupKey(root)
    }

    fun parseHex(hex: String): ByteArray {
        val clean = hex.trim().replace(" ", "")
        if (clean.length != 64) throw Crypt14Exception("Hex key 64 karakter (32 byte) olmali")
        val root = clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return deriveBackupKey(root)
    }

    private fun readRootKey(data: ByteArray): ByteArray {
        if (data.size == 32) return data
        return try {
            ObjectInputStream(ByteArrayInputStream(data)).use { ois ->
                when (val obj = ois.readObject()) {
                    is ByteArray -> obj
                    else -> throw Crypt14Exception("Beklenmeyen key formati")
                }
            }
        } catch (e: Exception) {
            if (data.size >= 32) data.copyOfRange(0, 32) else throw Crypt14Exception("Key okunamadi: ${e.message}")
        }
    }

    /** wa-crypt-tools encryption loop — backup encryption, 32-byte output. */
    fun deriveBackupKey(rootKey: ByteArray): ByteArray {
        val message = "backup encryption".toByteArray(Charsets.UTF_8)
        val privateSeed = ByteArray(32)
        val privateKey = hmacSha256(privateSeed, rootKey)
        var data = ByteArray(0)
        var output = ByteArray(0)
        val outputBytes = 32
        val permutations = ceil(outputBytes / 32.0).toInt()
        var i = 1
        while (i < permutations + 1) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(privateKey, "HmacSHA256"))
            mac.update(data)
            mac.update(message)
            mac.update(i.toByte())
            data = mac.doFinal()
            val bytesToWrite = minOf(outputBytes - output.size, data.size)
            output += data.copyOfRange(0, bytesToWrite)
            i++
        }
        return output.copyOf(outputBytes)
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(data)
        return mac.doFinal()
    }
}
