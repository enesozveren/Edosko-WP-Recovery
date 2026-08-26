package com.edosko.wp.backup

import android.content.Context
import com.edosko.wp.model.BackupFileEntry
import com.edosko.wp.util.WifiMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.min

class DownloadRepository(
    private val context: Context,
    private val client: WaBackupClient,
    private val outputDir: File,
    private val onProgress: (downloaded: Int, total: Int, bytes: Long, totalBytes: Long, lastFile: String?) -> Unit
) {
    companion object {
        private const val WORKERS = 4
        private const val MAX_RETRIES = 5
    }

    suspend fun downloadAll(files: List<BackupFileEntry>) = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val totalBytes = files.sumOf { it.size }
        val pending = files.filter { !isAlreadyDownloaded(it) }
        var completed = files.size - pending.size
        var downloadedBytes = files.sumOf { entry ->
            val f = File(outputDir, entry.relativePath)
            if (isAlreadyDownloaded(entry)) f.length() else 0L
        }
        onProgress(completed, files.size, downloadedBytes, totalBytes, null)

        if (pending.isEmpty()) return@withContext

        val semaphore = Semaphore(WORKERS)
        coroutineScope {
            pending.map { entry ->
                async {
                    semaphore.withPermit {
                        ensureActive()
                        downloadWithRetry(entry)
                    }.also { bytes ->
                        synchronized(this@DownloadRepository) {
                            completed++
                            downloadedBytes += bytes
                            onProgress(completed, files.size, downloadedBytes, totalBytes, entry.relativePath)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun isAlreadyDownloaded(entry: BackupFileEntry): Boolean {
        val localFile = File(outputDir, entry.relativePath)
        if (!localFile.exists() || entry.hash.isBlank()) return false
        return md5(localFile) == entry.hash
    }

    private fun downloadWithRetry(entry: BackupFileEntry): Long {
        val localFile = File(outputDir, entry.relativePath)
        if (isAlreadyDownloaded(entry)) return localFile.length()
        localFile.parentFile?.mkdirs()
        var attempt = 0
        var lastError: Exception? = null
        while (attempt < MAX_RETRIES) {
            try {
                WifiMonitor.requireWifi(context)
                client.downloadStream(entry.apiPath).use { response ->
                    if (!response.isSuccessful) {
                        throw WaBackupException("HTTP ${response.code} for ${entry.relativePath}")
                    }
                    response.body?.byteStream()?.use { input ->
                        localFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                if (entry.hash.isNotBlank() && md5(localFile) != entry.hash) {
                    localFile.delete()
                    throw WaBackupException("MD5 mismatch ${entry.relativePath}")
                }
                return localFile.length()
            } catch (e: Exception) {
                lastError = e as? Exception ?: Exception(e)
                attempt++
                Thread.sleep(min(1000L * attempt, 10000L))
            }
        }
        throw lastError ?: WaBackupException("Download failed: ${entry.relativePath}")
    }

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
