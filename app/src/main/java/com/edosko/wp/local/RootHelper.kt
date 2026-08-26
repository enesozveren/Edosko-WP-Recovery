package com.edosko.wp.local

object RootHelper {

    data class RootStatus(
        val available: Boolean,
        val detail: String
    )

    fun checkRootAccess(): RootStatus {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val stdout = process.inputStream.bufferedReader().readText().trim()
            val stderr = process.errorStream.bufferedReader().readText().trim()
            val code = process.waitFor()
            when {
                code == 0 && stdout.contains("uid=0") ->
                    RootStatus(true, "root (uid=0)")
                code == 0 ->
                    RootStatus(false, "su yanit verdi ama root yok")
                stderr.contains("denied", ignoreCase = true) ->
                    RootStatus(false, "Magisk/su izni reddedildi")
                else ->
                    RootStatus(false, stderr.ifBlank { "su calismadi (kod $code)" })
            }
        } catch (_: Exception) {
            RootStatus(false, "su bulunamadi")
        }
    }

    fun isRootAvailable(): Boolean = checkRootAccess().available

    fun suCommand(command: String): SuResult {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            val stdout = process.inputStream.readBytes()
            val stderr = process.errorStream.bufferedReader().readText().trim()
            val code = process.waitFor()
            SuResult(code == 0, stdout, stderr)
        } catch (e: Exception) {
            SuResult(false, ByteArray(0), e.message ?: "su hatasi")
        }
    }

    data class SuResult(
        val success: Boolean,
        val stdout: ByteArray,
        val stderr: String
    )
}
