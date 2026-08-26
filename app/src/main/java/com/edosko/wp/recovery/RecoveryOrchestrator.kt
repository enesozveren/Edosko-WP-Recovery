package com.edosko.wp.recovery

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.edosko.wp.R
import com.edosko.wp.auth.GpsOAuthClient
import com.edosko.wp.auth.TokenStore
import com.edosko.wp.backup.DownloadProgressBridge
import com.edosko.wp.backup.DownloadRepository
import com.edosko.wp.backup.DownloadService
import com.edosko.wp.backup.WaBackupClient
import com.edosko.wp.crypto.Crypt14Exception
import com.edosko.wp.crypto.KeyValidator
import com.edosko.wp.crypto.WhatsappDbDecryptor
import com.edosko.wp.export.HtmlChatExporter
import com.edosko.wp.export.RecoveryPackageExporter
import com.edosko.wp.local.DatabaseScanner
import com.edosko.wp.local.RootDatabaseCollector
import com.edosko.wp.local.RootKeyExtractor
import com.edosko.wp.local.SafDatabaseCollector
import com.edosko.wp.local.ZipBuilder
import com.edosko.wp.media.MediaLinkResolver
import com.edosko.wp.merge.IncrementalDbMerger
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.model.StepStatus
import com.edosko.wp.util.AppPaths
import com.edosko.wp.util.BackupFolderHelper
import com.edosko.wp.util.DeviceInfoHelper
import com.edosko.wp.util.RecoveryFlowHelper
import com.edosko.wp.util.RecoveryStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecoveryOrchestrator(
    private val context: Context,
    private val onStepUpdate: (stepId: String, status: StepStatus, detail: String) -> Unit,
    private val onDownloadProgress: (Int, Int, Long, Long, String?) -> Unit
) {
    private val tokenStore = TokenStore(context)
    private val gpsOAuth = GpsOAuthClient()
    private val dbDecryptor = WhatsappDbDecryptor()
    private val merger = IncrementalDbMerger()
    private val htmlExporter = HtmlChatExporter()
    private val packageExporter = RecoveryPackageExporter()
    private val mediaResolver = MediaLinkResolver()

    suspend fun run(state: RecoveryState) = withContext(Dispatchers.IO) {
        try {
            state.lastError = ""
            val downloadComplete = isDownloadComplete(state)
            val resumingDownload = isPartialDownload(state)

            if (resumingDownload || downloadComplete) {
                markDone("master_token", context.getString(R.string.step_continue))
                markDone(
                    "list_backups",
                    state.backupName.ifBlank { context.getString(R.string.step_saved_backup) }
                )
            } else {
                step("master_token") {
                    if (!tokenStore.hasValidSession()) {
                        throw Exception(context.getString(R.string.err_no_master_token))
                    }
                    gpsOAuth.getAuthToken(tokenStore.getMasterToken()!!, state.androidId)
                    "OK"
                }
            }

            val authToken = gpsOAuth.getAuthToken(tokenStore.getMasterToken()!!, state.androidId)
            val client = WaBackupClient(authToken, tokenStore.getMasterToken()!!, state.androidId)

            val backupPhone = if (state.backupPhone.isNotBlank()) {
                state.backupPhone
            } else if (resumingDownload || downloadComplete) {
                state.backupName.substringAfterLast('/').also { state.backupPhone = it }
            } else {
                step("list_backups") {
                    val backups = client.listBackups()
                    if (backups.isEmpty()) throw Exception(context.getString(R.string.err_no_backups))
                    state.backupName = backups.first().name
                    state.backupPhone = backups.first().phoneNumber
                    backups.first().phoneNumber
                }
            }

            val outputDir = resolveOutputDir(state, backupPhone)
            state.backupOutputDir = outputDir.absolutePath
            notifyDownloadProgress(state)

            startDownloadServiceIfNeeded()

            if (!downloadComplete) {
                if (resumingDownload) {
                    onStepUpdate(
                        "download",
                        StepStatus.RUNNING,
                        context.getString(
                            R.string.step_download_progress,
                            state.downloadedFiles,
                            state.totalFiles
                        )
                    )
                    notifyDownloadProgress(state)
                }
                step("download") {
                    if (!DeviceInfoHelper.isWifiConnected(context)) {
                        throw Exception(context.getString(R.string.wifi_required))
                    }
                    if (!DeviceInfoHelper.hasEnoughStorage(context)) {
                        throw Exception(context.getString(R.string.err_insufficient_storage))
                    }
                    val files = if (state.backupName.isNotBlank()) {
                        client.listFiles(state.backupName)
                    } else {
                        throw Exception(context.getString(R.string.err_no_backup_name))
                    }
                    state.totalFiles = files.size
                    state.totalBytes = files.sumOf { it.size }
                    val repo = DownloadRepository(context, client, outputDir) { d, t, b, tb, lastFile ->
                        state.downloadedFiles = d
                        state.totalFiles = t
                        state.downloadedBytes = b
                        state.totalBytes = tb
                        if (lastFile != null) {
                            state.recentDownloadNames = BackupFolderHelper.pushRecentName(
                                state.recentDownloadNames,
                                lastFile
                            )
                            BackupFolderHelper.invalidateCache()
                        }
                        onDownloadProgress(d, t, b, tb, lastFile)
                        RecoveryStateStore.save(context, state)
                    }
                    repo.downloadAll(files)
                    context.getString(R.string.step_files_count, files.size)
                }
            } else {
                markDone("download", context.getString(R.string.step_files_complete, state.totalFiles))
                notifyDownloadProgress(state)
            }

            runPostDownloadPipeline(state, outputDir, backupPhone, requireKey = false)
            RecoveryStateStore.save(context, state)
        } catch (e: Exception) {
            state.lastError = e.message ?: context.getString(R.string.err_unknown)
            RecoveryStateStore.save(context, state)
            throw e
        } finally {
            DownloadProgressBridge.stop(context)
        }
    }

    /** Download complete — decrypt and export with key only (no network required). */
    suspend fun runDecryptOnly(state: RecoveryState) = withContext(Dispatchers.IO) {
        try {
            state.lastError = ""
            if (!RecoveryFlowHelper.hasBackupOnDisk(state)) {
                throw Exception(context.getString(R.string.err_no_crypt_in_folder))
            }
            if (!RecoveryFlowHelper.hasValidKey(state)) {
                throw Exception(context.getString(R.string.err_key_required))
            }

            val backupPhone = resolveBackupPhone(state, fromSaved = true)
            val outputDir = resolveOutputDir(state, backupPhone)
            state.backupOutputDir = outputDir.absolutePath

            markDone("master_token", context.getString(R.string.step_skipped_local))
            markDone(
                "list_backups",
                state.backupName.ifBlank { context.getString(R.string.step_local_backup) }
            )
            markDone(
                "download",
                context.getString(
                    R.string.step_files_local,
                    state.downloadedFiles,
                    state.totalFiles
                )
            )
            notifyDownloadProgress(state)

            runPostDownloadPipeline(state, outputDir, backupPhone, requireKey = true)
            RecoveryStateStore.save(context, state)
        } catch (e: Exception) {
            state.lastError = e.message ?: context.getString(R.string.err_unknown)
            RecoveryStateStore.save(context, state)
            throw e
        }
    }

    private suspend fun runPostDownloadPipeline(
        state: RecoveryState,
        outputDir: File,
        backupPhone: String,
        requireKey: Boolean
    ) {
        step("local_db") {
            val files = mutableListOf<File>()
            val scan = DatabaseScanner(context).scan()
            files.addAll(scan.files)
            if (files.isEmpty()) {
                files.addAll(RootDatabaseCollector(context).collectCrypt14Files())
            }
            if (state.databasesTreeUri.isNotBlank()) {
                files.addAll(
                    SafDatabaseCollector(context).collectFromTreeUri(Uri.parse(state.databasesTreeUri))
                )
            }
            val distinct = files.distinctBy { it.name }
            if (distinct.isNotEmpty()) {
                val zip = File(AppPaths.workRoot(context), "local_databases.zip")
                ZipBuilder.createZip(distinct, zip)
                state.localDatabasesZip = zip.absolutePath
                val source = scan.sourceDir?.name ?: "SAF"
                "${distinct.size} dosya ($source)"
            } else {
                stepSkipped("local_db", context.getString(R.string.step_local_db_skipped))
                context.getString(R.string.step_skipped)
            }
        }

        val keyFile = resolveKeyFile(state)
        if (keyFile != null && keyFile.exists()) {
            KeyValidator.validate(keyFile)
            val workDir = File(AppPaths.workRoot(context), "decrypted").also { it.mkdirs() }
            val warnings = mutableListOf<String>()

            step("decrypt") {
                val cryptFiles = dbDecryptor.findEncryptedDbFiles(outputDir)
                var okCount = 0
                for (cf in cryptFiles) {
                    try {
                        val suffix = when (cf.format) {
                            com.edosko.wp.crypto.EncryptedDbFormat.CRYPT14 -> ".crypt14"
                            com.edosko.wp.crypto.EncryptedDbFormat.CRYPT15 -> ".crypt15"
                        }
                        val out = File(workDir, cf.file.name.removeSuffix(suffix))
                        val header = dbDecryptor.decrypt(keyFile, cf, out)
                        if (!KeyValidator.phoneSuffixMatches(backupPhone, header.jidSuffix)) {
                            warnings.add("${cf.file.name}: hesap …${header.jidSuffix}, yedek …${backupPhone.takeLast(2)}")
                        }
                        okCount++
                    } catch (e: Crypt14Exception) {
                        warnings.add("${cf.file.name}: ${e.message}")
                    }
                }
                if (okCount == 0) throw Exception(context.getString(R.string.err_no_db_decrypted))
                state.accountWarnings = warnings.joinToString("\n")
                "$okCount DB"
            }

            step("merge") {
                val main = workDir.listFiles()?.firstOrNull { it.name == "msgstore.db" }
                    ?: workDir.listFiles()?.firstOrNull {
                        it.name.startsWith("msgstore") && !it.name.contains("increment")
                    }
                if (main == null) throw Exception(context.getString(R.string.err_msgstore_not_found))
                val increments = workDir.listFiles()?.filter { it.name.contains("increment") }.orEmpty()
                val merged = File(workDir, "merged_msgstore.db")
                if (increments.isNotEmpty()) merger.merge(main, increments, merged)
                else main.copyTo(merged, overwrite = true)
                state.mergedDbPath = merged.absolutePath
                context.getString(R.string.step_merged)
            }

            step("export") {
                val exportDir = AppPaths.exportRoot(context)
                val mediaDir = File(exportDir, "media").also { it.mkdirs() }
                val html = File(exportDir, "index.html")
                val merged = File(state.mergedDbPath)
                val links = mediaResolver.resolveMessages(merged, outputDir)
                mediaResolver.copyLinkedMedia(links, outputDir, mediaDir)
                htmlExporter.export(merged, mediaDir, html, links)
                state.htmlPath = html.absolutePath
                val zip = packageExporter.export(state, exportDir, includeDriveSample = false, includeFullMedia = true)
                state.exportZipPath = zip.absolutePath
                context.getString(R.string.step_html_zip)
            }
        } else {
            if (requireKey) throw Exception(context.getString(R.string.err_key_not_found))
            stepSkipped("decrypt", context.getString(R.string.home_no))
            stepSkipped("merge", context.getString(R.string.home_no))
            step("export") {
                val zip = packageExporter.export(state, AppPaths.exportRoot(context), includeDriveSample = false, includeFullMedia = false)
                state.exportZipPath = zip.absolutePath
                context.getString(R.string.step_raw_package)
            }
        }
    }

    private fun notifyDownloadProgress(state: RecoveryState) {
        onDownloadProgress(
            state.downloadedFiles,
            state.totalFiles,
            state.downloadedBytes,
            state.totalBytes,
            null
        )
    }

    private fun startDownloadServiceIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(Intent(context, DownloadService::class.java))
        } else {
            context.startService(Intent(context, DownloadService::class.java))
        }
    }

    private fun isPartialDownload(state: RecoveryState): Boolean =
        state.backupName.isNotBlank() &&
            state.totalFiles > 0 &&
            state.downloadedFiles in 0 until state.totalFiles

    private fun isDownloadComplete(state: RecoveryState): Boolean =
        RecoveryFlowHelper.isDownloadComplete(state)

    private fun markDone(id: String, detail: String) {
        onStepUpdate(id, StepStatus.DONE, detail)
    }

    private fun resolveBackupPhone(state: RecoveryState, fromSaved: Boolean): String {
        if (state.backupPhone.isNotBlank()) return state.backupPhone
        if (fromSaved && state.backupName.isNotBlank()) {
            return state.backupName.substringAfterLast('/').also { state.backupPhone = it }
        }
        return state.backupPhone
    }

    private fun resolveOutputDir(state: RecoveryState, backupPhone: String): File {
        val existing = state.backupOutputDir.takeIf { it.isNotBlank() }?.let { File(it) }
        if (existing != null && existing.isDirectory) return existing
        return File(
            AppPaths.backupsRoot(context),
            "${backupPhone}_${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}"
        )
    }

    private fun resolveKeyFile(state: RecoveryState): File? {
        onStepUpdate("root_key", StepStatus.RUNNING, "")
        val keyOut = File(AppPaths.workRoot(context), "key")
        return when {
            state.keyPath.isNotBlank() && File(state.keyPath).exists() -> {
                onStepUpdate("root_key", StepStatus.DONE, context.getString(R.string.root_key_ready_selected))
                File(state.keyPath)
            }
            RootKeyExtractor().tryExtract(keyOut) -> {
                state.keyPath = keyOut.absolutePath
                onStepUpdate("root_key", StepStatus.DONE, context.getString(R.string.root_key_from_root))
                keyOut
            }
            else -> {
                onStepUpdate("root_key", StepStatus.SKIPPED, context.getString(R.string.home_no))
                null
            }
        }
    }

    private inline fun <T> step(id: String, block: () -> T): T {
        onStepUpdate(id, StepStatus.RUNNING, "")
        return try {
            val result = block()
            onStepUpdate(id, StepStatus.DONE, result.toString())
            result
        } catch (e: Exception) {
            onStepUpdate(id, StepStatus.FAILED, e.message ?: context.getString(R.string.status_failed))
            throw e
        }
    }

    private fun stepSkipped(id: String, detail: String) {
        onStepUpdate(id, StepStatus.SKIPPED, detail)
    }
}
