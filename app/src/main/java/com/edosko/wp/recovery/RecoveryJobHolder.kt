package com.edosko.wp.recovery

import android.content.Context
import kotlinx.coroutines.Job

/** @deprecated Use RecoveryWorkManager instead. */
object RecoveryJobHolder {
    @Volatile
    var job: Job? = null

    fun isRunning(context: Context): Boolean = RecoveryWorkManager.isRunning(context)

    val isRunning: Boolean
        get() = job?.isActive == true

    fun attach(job: Job) {
        this.job = job
        job.invokeOnCompletion { if (this.job === job) this.job = null }
    }
}
