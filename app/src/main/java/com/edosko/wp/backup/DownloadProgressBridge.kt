package com.edosko.wp.backup

import android.content.Context
import android.content.Intent
import android.os.Build

object DownloadProgressBridge {
    fun update(context: Context, percent: Int, detail: String) {
        val intent = Intent(context, DownloadService::class.java).apply {
            putExtra(DownloadService.EXTRA_PERCENT, percent)
            putExtra(DownloadService.EXTRA_DETAIL, detail)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, DownloadService::class.java))
    }
}
