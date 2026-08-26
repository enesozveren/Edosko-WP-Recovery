package com.edosko.wp.crypto

import java.io.ByteArrayInputStream
import java.io.ObjectInputStream
import java.security.MessageDigest

data class Key14Material(val aesKey: ByteArray, val serverSalt: ByteArray, val googleId: ByteArray)

class Key14Parser {
    fun parse(keyFile: ByteArray): Key14Material {
        val keyArray = if (keyFile.size >= 131 && keyFile[0] == 0.toByte()) {
            keyFile
        } else {
            readJavaSerializedKey(keyFile)
        }
        if (keyArray.size < 131) throw Crypt14Exception("Key file too short: ${keyArray.size}")
        val googleId = keyArray.copyOfRange(35, 51)
        val expectedDigest = MessageDigest.getInstance("SHA-256").digest(googleId)
        val actualDigest = keyArray.copyOfRange(51, 83)
        if (!expectedDigest.contentEquals(actualDigest)) {
            throw Crypt14Exception("Invalid key file SHA-256 of googleId")
        }
        return Key14Material(
            aesKey = keyArray.copyOfRange(99, keyArray.size.coerceAtMost(131)),
            serverSalt = keyArray.copyOfRange(3, 35),
            googleId = googleId
        )
    }

    private fun readJavaSerializedKey(data: ByteArray): ByteArray {
        ObjectInputStream(ByteArrayInputStream(data)).use { ois ->
            val obj = ois.readObject()
            return when (obj) {
                is ByteArray -> obj
                else -> throw Crypt14Exception("Unexpected key object type")
            }
        }
    }
}

class Crypt14Exception(message: String) : Exception(message)
