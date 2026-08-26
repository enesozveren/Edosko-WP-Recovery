package com.edosko.wp.recovery

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.edosko.wp.SessionHolder
import com.edosko.wp.backup.DownloadProgressBridge
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.util.RecoveryStateStore
import kotlinx.coroutines.CancellationException

class RecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val mode = inputData.getString(RecoveryWorkManager.KEY_MODE) ?: RecoveryWorkManager.MODE_FULL
        val state = SessionHolder.recoveryState
            ?: RecoveryStateStore.load(applicationContext)
            ?: RecoveryStateStore.loadLastCompleted(applicationContext)
            ?: return Result.failure()

        SessionHolder.recoveryInProgress = true
        SessionHolder.recoveryState = state

        val orchestrator = RecoveryOrchestrator(
            context = applicationContext,
            onStepUpdate = { id, status, detail ->
                RecoveryProgressBus.updateStep(id, status, detail)
            },
            onDownloadProgress = { done, total, bytes, totalBytes, lastFile ->
                state.downloadedFiles = done
                state.totalFiles = total
                state.downloadedBytes = bytes
                state.totalBytes = totalBytes
                SessionHolder.recoveryState = state
                RecoveryProgressBus.updateDownload(done, total, bytes, totalBytes, lastFile)
                val pct = if (totalBytes > 0) ((bytes * 100) / totalBytes).toInt() else 0
                DownloadProgressBridge.update(applicationContext, pct, applicationContext.getString(com.edosko.wp.R.string.notification_files_progress, done, total))
            }
        )

        return try {
            when (mode) {
                RecoveryWorkManager.MODE_DECRYPT_ONLY -> orchestrator.runDecryptOnly(state)
                else -> orchestrator.run(state)
            }
            SessionHolder.recoveryState = state
            RecoveryStateStore.saveLastCompleted(applicationContext, state)
            RecoveryStateStore.clear(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            RecoveryStateStore.save(applicationContext, state)
            Result.failure()
        } catch (e: Exception) {
            state.lastError = e.message ?: applicationContext.getString(com.edosko.wp.R.string.err_unknown)
            RecoveryStateStore.save(applicationContext, state)
            RecoveryStateStore.saveLastCompleted(applicationContext, state)
            Result.failure()
        } finally {
            SessionHolder.recoveryInProgress = false
            DownloadProgressBridge.stop(applicationContext)
        }
    }
}
