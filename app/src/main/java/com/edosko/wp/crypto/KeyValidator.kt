package com.edosko.wp.crypto

import java.io.File

object KeyValidator {

    fun validate(keyFile: File): Key14Material {
        if (!keyFile.exists() || keyFile.length() == 0L) {
            throw Crypt14Exception("Key dosyasi bos veya yok")
        }
        return Key14Parser().parse(keyFile.readBytes())
    }

    /** Whether crypt14 header jidSuffix (last 2 digits) matches the backup phone number. */
    fun phoneSuffixMatches(backupPhone: String, jidSuffix: String): Boolean {
        if (jidSuffix == "??" || backupPhone.length < 2) return true
        return backupPhone.takeLast(2) == jidSuffix
    }
}
