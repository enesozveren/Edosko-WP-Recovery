package com.edosko.wp.export

import com.edosko.wp.local.ZipBuilder
import com.edosko.wp.model.RecoveryState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecoveryPackageExporter {

    fun export(state: RecoveryState, exportRoot: File, includeDriveSample: Boolean = false, includeFullMedia: Boolean = true): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val packageDir = File(exportRoot, "edosko-recovery_$stamp")
        packageDir.mkdirs()

        File(packageDir, "report.txt").writeText(buildReport(state))

        if (state.mergedDbPath.isNotBlank()) {
            val db = File(state.mergedDbPath)
            if (db.exists()) {
                val dest = File(packageDir, "databases").also { it.mkdirs() }
                db.copyTo(File(dest, "msgstore.db"), overwrite = true)
            }
        }

        if (state.htmlPath.isNotBlank()) {
            val html = File(state.htmlPath)
            if (html.exists()) {
                val exp = File(packageDir, "export").also { it.mkdirs() }
                html.copyTo(File(exp, "index.html"), overwrite = true)
                val media = File(html.parentFile, "media")
                if (media.exists()) {
                    media.copyRecursively(File(exp, "media"), overwrite = true)
                }
            }
        }

        if (state.localDatabasesZip.isNotBlank()) {
            val zip = File(state.localDatabasesZip)
            if (zip.exists()) {
                val dest = File(packageDir, "local/databases.zip")
                dest.parentFile?.mkdirs()
                zip.copyTo(dest, overwrite = true)
            }
        }

        // Security: WhatsApp key is never added to the zip (sharing risk).

        if (state.backupOutputDir.isNotBlank()) {
            val backup = File(state.backupOutputDir)
            if (backup.exists()) {
                val driveDest = File(packageDir, "drive-backup")
                driveDest.mkdirs()
                val databases = backup.walkTopDown().filter {
                    it.isFile && (it.name.endsWith(".crypt14", true) || it.name.endsWith(".crypt15", true))
                }.firstOrNull()?.parentFile
                if (databases != null) {
                    databases.copyRecursively(File(driveDest, "Databases"), overwrite = true)
                }
                if (includeFullMedia) {
                    backup.walkTopDown()
                        .filter { it.isFile && it.parentFile?.name?.contains("Media", ignoreCase = true) == true }
                        .forEach { src ->
                            val rel = src.relativeTo(backup).path.replace('\\', '/')
                            val dest = File(driveDest, rel)
                            dest.parentFile?.mkdirs()
                            if (!dest.exists()) src.copyTo(dest, overwrite = false)
                        }
                } else if (includeDriveSample) {
                    backup.walkTopDown()
                        .filter { it.isFile && it.parentFile?.name?.contains("Media") == true }
                        .take(50)
                        .forEach { src ->
                            val rel = src.relativeTo(backup).path.replace('\\', '/')
                            val dest = File(driveDest, rel)
                            dest.parentFile?.mkdirs()
                            src.copyTo(dest, overwrite = true)
                        }
                }
                File(driveDest, "README.txt").writeText(
                    "Tam yedek: ${backup.absolutePath}\nZip icinde Databases + ${if (includeFullMedia) "tum Media" else "ornek medya"}."
                )
            }
        }

        val zipOut = File(exportRoot.parentFile ?: exportRoot, "edosko-recovery_$stamp.zip")
        ZipBuilder.createZipFromDirectory(packageDir, zipOut)
        return zipOut
    }

    private fun buildReport(state: RecoveryState): String = buildString {
        appendLine("Edosko WP — Kurtarma Raporu")
        appendLine("Email: ${state.email}")
        appendLine("Android ID: ${state.androidId.take(4)}****")
        appendLine("Yedek: ${state.backupName}")
        appendLine("Indirilen: ${state.downloadedFiles}/${state.totalFiles} dosya")
        appendLine("Key: ${if (state.keyPath.isNotBlank()) "var (zip'e eklenmedi)" else "yok"}")
        appendLine("Merged DB: ${state.mergedDbPath}")
        appendLine("HTML: ${state.htmlPath}")
        if (state.accountWarnings.isNotBlank()) appendLine("Uyarilar:\n${state.accountWarnings}")
        if (state.lastError.isNotBlank()) appendLine("Son hata: ${state.lastError}")
    }
}
