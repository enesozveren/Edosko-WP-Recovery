package com.edosko.wp.ui

import android.Manifest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import com.edosko.wp.util.PermissionHelper

/**
 * Requests notification and battery optimization permissions in sequence (avoids two dialogs at once).
 * Call from onResume with decorView.post; early requests in onCreate may be lost when navigating away.
 */
class StartupPermissionCoordinator(private val activity: AppCompatActivity) {

    private val notificationLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        requestInFlight = false
        notificationPromptedThisSession = true
        requestBatteryOptimization()
    }

    private val batteryLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        requestInFlight = false
        batteryPromptedThisSession = true
    }

    fun startIfNeeded() {
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        activity.window.decorView.post { runNextStep() }
    }

    private fun runNextStep() {
        if (activity.isFinishing || activity.isDestroyed) return
        if (requestInFlight) return
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return

        when {
            shouldRequestNotification() -> {
                requestInFlight = true
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            shouldRequestBatteryOptimization() -> requestBatteryOptimization()
        }
    }

    private fun shouldRequestNotification(): Boolean =
        PermissionHelper.needsNotificationPermission() &&
            !PermissionHelper.hasNotificationPermission(activity) &&
            !notificationPromptedThisSession

    private fun shouldRequestBatteryOptimization(): Boolean =
        !PermissionHelper.isBatteryOptimizationIgnored(activity) &&
            !batteryPromptedThisSession

    private fun requestBatteryOptimization() {
        if (!shouldRequestBatteryOptimization()) return
        requestInFlight = true
        try {
            batteryLauncher.launch(PermissionHelper.batteryOptimizationIntent(activity))
        } catch (_: Exception) {
            requestInFlight = false
            batteryPromptedThisSession = true
        }
    }

    companion object {
        @Volatile
        private var requestInFlight = false

        @Volatile
        private var notificationPromptedThisSession = false

        @Volatile
        private var batteryPromptedThisSession = false
    }
}
