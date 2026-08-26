package com.edosko.wp.util

import android.content.Context

class WifiLostException(message: String) : Exception(message)

object WifiMonitor {
    fun requireWifi(context: Context) {
        if (!DeviceInfoHelper.isWifiConnected(context)) {
            throw WifiLostException(context.getString(com.edosko.wp.R.string.err_wifi_lost))
        }
    }
}
