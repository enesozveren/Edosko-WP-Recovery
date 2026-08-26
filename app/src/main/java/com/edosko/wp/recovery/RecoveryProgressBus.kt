package com.edosko.wp.recovery

import com.edosko.wp.model.StepStatus
import java.util.concurrent.ConcurrentHashMap

data class DownloadProgressSnapshot(
    val downloadedFiles: Int,
    val totalFiles: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val lastFile: String?
)

object RecoveryProgressBus {
    private val steps = ConcurrentHashMap<String, Pair<StepStatus, String>>()

    @Volatile
    var downloadProgress: DownloadProgressSnapshot? = null

    fun clear() {
        steps.clear()
        downloadProgress = null
    }

    fun updateStep(id: String, status: StepStatus, detail: String) {
        steps[id] = status to detail
    }

    fun updateDownload(
        downloaded: Int,
        total: Int,
        bytes: Long,
        totalBytes: Long,
        lastFile: String?
    ) {
        downloadProgress = DownloadProgressSnapshot(downloaded, total, bytes, totalBytes, lastFile)
    }

    fun snapshotSteps(): Map<String, Pair<StepStatus, String>> = HashMap(steps)
}
