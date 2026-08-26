package com.edosko.wp.recovery

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.UUID

object RecoveryWorkManager {
    const val UNIQUE_WORK = "edosko_recovery"
    const val KEY_MODE = "mode"
    const val MODE_FULL = "full"
    const val MODE_DECRYPT_ONLY = "decrypt_only"

    fun enqueue(context: Context, decryptOnly: Boolean): UUID {
        val alreadyRunning = isRunning(context)
        if (!alreadyRunning) {
            RecoveryProgressBus.clear()
        }
        val request = OneTimeWorkRequestBuilder<RecoveryWorker>()
            .setInputData(
                workDataOf(
                    KEY_MODE to if (decryptOnly) MODE_DECRYPT_ONLY else MODE_FULL
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(UNIQUE_WORK)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.REPLACE, request)
        return request.id
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
    }

    fun isRunning(context: Context): Boolean {
        val infos = WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWork(UNIQUE_WORK)
            .get()
        return infos.any {
            it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
        }
    }

    fun observeWorkId(context: Context): UUID? {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWork(UNIQUE_WORK)
            .get()
            .firstOrNull()?.id
    }
}
