package com.edosko.wp.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.edosko.wp.SessionHolder
import com.edosko.wp.backup.DownloadProgressBridge
import com.edosko.wp.databinding.ActivityRecoveryBinding
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.model.StepStatus
import com.edosko.wp.recovery.RecoveryJobHolder
import com.edosko.wp.recovery.RecoveryProgressBus
import com.edosko.wp.recovery.RecoveryWorkManager
import com.edosko.wp.util.BackupFolderHelper
import com.edosko.wp.util.RecoveryFlowHelper
import com.edosko.wp.util.RecoveryStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RecoveryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecoveryBinding
    private val stepLabels = linkedMapOf(
        "master_token" to com.edosko.wp.R.string.step_master_token,
        "list_backups" to com.edosko.wp.R.string.step_list_backups,
        "download" to com.edosko.wp.R.string.step_download,
        "local_db" to com.edosko.wp.R.string.step_local_db,
        "root_key" to com.edosko.wp.R.string.step_root_key,
        "decrypt" to com.edosko.wp.R.string.step_decrypt,
        "merge" to com.edosko.wp.R.string.step_merge,
        "export" to com.edosko.wp.R.string.step_export
    )
    private val stepStatus = mutableMapOf<String, Pair<StepStatus, String>>()
    private lateinit var state: RecoveryState
    private var userStopped = false
    private var folderRefreshJob: Job? = null
    private var progressPollJob: Job? = null
    private var backupDir: File? = null
    private var decryptOnlyMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecoveryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        decryptOnlyMode = intent.getBooleanExtra(EXTRA_DECRYPT_ONLY, false)

        state = loadRecoveryState()

        applyDecryptOnlyUi()

        stepLabels.keys.forEach { stepStatus[it] = StepStatus.PENDING to "" }
        restoreUiFromSavedState()
        renderSteps()
        bindProgressUi()
        bindBackupFolderUi()

        binding.buttonMinimize.setOnClickListener { moveTaskToBack(false) }
        binding.buttonStop.setOnClickListener { confirmStop() }
        binding.buttonHome.setOnClickListener { goHome() }
        binding.buttonRetry.setOnClickListener { retryJob() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (decryptOnlyMode) {
                    goHome()
                    return
                }
                Toast.makeText(this@RecoveryActivity, com.edosko.wp.R.string.recovery_back_hint, Toast.LENGTH_SHORT).show()
                moveTaskToBack(false)
            }
        })

        if (RecoveryWorkManager.isRunning(this)) {
            SessionHolder.recoveryInProgress = true
            SessionHolder.recoveryState = state
            binding.textProgressDetail.text = getString(com.edosko.wp.R.string.recovery_resume_view)
            observeWork()
            startFolderRefreshLoop()
            startProgressPolling()
            return
        }

        SessionHolder.recoveryState = state
        RecoveryStateStore.save(this, state)
        startRecoveryJob()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        state = loadRecoveryState()
        restoreUiFromSavedState()
        bindProgressUi()
        bindBackupFolderUi()
        renderSteps()
        if (!RecoveryWorkManager.isRunning(this)) {
            startRecoveryJob()
        } else {
            observeWork()
            startProgressPolling()
        }
    }

    override fun onResume() {
        super.onResume()
        state = loadRecoveryState()
        restoreUiFromSavedState()
        bindProgressUi()
        bindBackupFolderUi()
        renderSteps()
        startFolderRefreshLoop()
        if (RecoveryWorkManager.isRunning(this)) {
            syncFromProgressBus()
            startProgressPolling()
        }
    }

    override fun onPause() {
        folderRefreshJob?.cancel()
        folderRefreshJob = null
        progressPollJob?.cancel()
        progressPollJob = null
        super.onPause()
    }

    private fun applyDecryptOnlyUi() {
        if (!decryptOnlyMode) return
        title = getString(com.edosko.wp.R.string.decrypt_only_title)
        binding.textBackgroundHint.text = getString(com.edosko.wp.R.string.decrypt_only_running)
        binding.buttonStop.visibility = View.GONE
        binding.layoutRecoveryActions.visibility = View.GONE
    }

    private fun retryJob() {
        if (RecoveryWorkManager.isRunning(this)) return
        binding.buttonRetry.visibility = View.GONE
        if (!decryptOnlyMode) {
            binding.buttonStop.visibility = View.VISIBLE
            binding.layoutRecoveryActions.visibility = View.VISIBLE
        }
        stepLabels.keys.forEach { stepStatus[it] = StepStatus.PENDING to "" }
        restoreUiFromSavedState()
        renderSteps()
        startRecoveryJob()
    }

    private fun startRecoveryJob() {
        SessionHolder.recoveryState = state
        RecoveryStateStore.save(this, state)
        RecoveryWorkManager.enqueue(this, decryptOnlyMode)
        observeWork()
        startFolderRefreshLoop()
        startProgressPolling()
    }

    private fun observeWork() {
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(RecoveryWorkManager.UNIQUE_WORK)
            .observe(this) { infos ->
                val info = infos.firstOrNull() ?: return@observe
                when (info.state) {
                    WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED -> {
                        SessionHolder.recoveryInProgress = true
                        syncFromProgressBus()
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        SessionHolder.recoveryInProgress = false
                        startActivity(Intent(this, ResultsActivity::class.java))
                        finish()
                    }
                    WorkInfo.State.CANCELLED -> {
                        SessionHolder.recoveryInProgress = false
                        if (userStopped) {
                            Toast.makeText(
                                this,
                                com.edosko.wp.R.string.recovery_stopped,
                                Toast.LENGTH_LONG
                            ).show()
                            startActivity(Intent(this, HomeActivity::class.java))
                            finish()
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        SessionHolder.recoveryInProgress = false
                        state = SessionHolder.recoveryState
                            ?: RecoveryStateStore.load(this)
                            ?: RecoveryStateStore.loadLastCompleted(this)
                            ?: state
                        binding.textProgressDetail.text =
                            getString(com.edosko.wp.R.string.recovery_error_title) +
                                ": ${state.lastError.ifBlank { getString(com.edosko.wp.R.string.err_unknown_short) }}"
                        binding.buttonRetry.visibility = View.VISIBLE
                        if (decryptOnlyMode) {
                            binding.layoutRecoveryActions.visibility = View.GONE
                        }
                    }
                    else -> Unit
                }
            }
    }

    private fun startProgressPolling() {
        if (progressPollJob?.isActive == true) return
        progressPollJob = lifecycleScope.launch {
            while (isActive && RecoveryWorkManager.isRunning(this@RecoveryActivity)) {
                syncFromProgressBus()
                state = SessionHolder.recoveryState ?: RecoveryStateStore.load(this@RecoveryActivity) ?: state
                delay(500)
            }
        }
    }

    private fun loadRecoveryState(): RecoveryState = RecoveryFlowHelper.resolveActiveState(this)

    private fun persistProgressState() {
        SessionHolder.recoveryState = state
        RecoveryStateStore.save(this, state)
    }

    private fun syncFromProgressBus() {
        RecoveryProgressBus.snapshotSteps().forEach { (id, pair) ->
            stepStatus[id] = pair
        }
        RecoveryProgressBus.downloadProgress?.let { p ->
            RecoveryFlowHelper.applyDownloadSnapshot(state, p)
            if (p.lastFile != null) {
                state.recentDownloadNames =
                    BackupFolderHelper.pushRecentName(state.recentDownloadNames, p.lastFile)
            }
            if (state.backupOutputDir.isNotBlank() && binding.cardBackupFolder.visibility != View.VISIBLE) {
                bindBackupFolderUi()
            }
        }
        persistProgressState()
        renderSteps()
        bindProgressUi()
        bindRecentFiles()
    }

    private fun startFolderRefreshLoop() {
        if (folderRefreshJob?.isActive == true) return
        folderRefreshJob = lifecycleScope.launch {
            while (isActive) {
                refreshFolderStats()
                delay(12_000)
            }
        }
    }

    private suspend fun refreshFolderStats() {
        val dir = resolveBackupDir() ?: return
        val stats = withContext(Dispatchers.IO) { BackupFolderHelper.scan(dir) } ?: return
        runOnUiThread {
            binding.textFolderStats.text = if (state.totalFiles > 0) {
                getString(
                    com.edosko.wp.R.string.backup_folder_stats_compare,
                    stats.fileCount,
                    BackupFolderHelper.formatGb(stats.totalBytes),
                    state.downloadedFiles,
                    state.totalFiles
                )
            } else {
                getString(
                    com.edosko.wp.R.string.backup_folder_stats,
                    stats.fileCount,
                    BackupFolderHelper.formatGb(stats.totalBytes)
                )
            }
        }
    }

    private fun bindBackupFolderUi() {
        val dir = resolveBackupDir()
        if (dir == null) {
            binding.cardBackupFolder.visibility = View.GONE
            return
        }
        backupDir = dir
        binding.cardBackupFolder.visibility = View.VISIBLE
        binding.textBackupPath.text = buildString {
            append(dir.absolutePath)
            append('\n')
            append(BackupFolderHelper.adbHint(this@RecoveryActivity, dir))
        }
        binding.buttonCopyPath.setOnClickListener {
            BackupFolderHelper.copyPath(this, dir)
        }
        bindRecentFiles()
        lifecycleScope.launch { refreshFolderStats() }
    }

    private fun bindRecentFiles() {
        val names = BackupFolderHelper.parseRecentNames(state.recentDownloadNames)
        binding.textRecentFiles.text = if (names.isEmpty()) {
            getString(com.edosko.wp.R.string.backup_recent_empty)
        } else {
            getString(com.edosko.wp.R.string.backup_recent_title) + "\n" +
                names.joinToString("\n") { "• $it" }
        }
    }

    private fun resolveBackupDir(): File? {
        val path = state.backupOutputDir.takeIf { it.isNotBlank() } ?: return null
        val dir = File(path)
        return if (dir.isDirectory || dir.exists()) dir else null
    }

    private fun restoreUiFromSavedState() {
        if (state.backupName.isNotBlank() || state.totalFiles > 0) {
            stepStatus["master_token"] = StepStatus.DONE to getString(com.edosko.wp.R.string.step_continue)
            if (state.backupName.isNotBlank()) {
                stepStatus["list_backups"] = StepStatus.DONE to state.backupName.substringAfterLast('/')
            }
        }
        if (state.totalFiles > 0) {
            if (state.downloadedFiles >= state.totalFiles) {
                stepStatus["download"] = StepStatus.DONE to
                    getString(com.edosko.wp.R.string.step_files_count, state.totalFiles)
            } else {
                stepStatus["download"] = StepStatus.RUNNING to
                    getString(
                        com.edosko.wp.R.string.step_download_progress,
                        state.downloadedFiles,
                        state.totalFiles
                    )
            }
        }
    }

    private fun bindProgressUi() {
        val pct = progressPercent(state.downloadedBytes, state.totalBytes)
        binding.progressOverall.progress = pct
        if (state.totalFiles > 0) {
            binding.textProgressDetail.text = getString(
                com.edosko.wp.R.string.progress_files_detail,
                state.downloadedFiles,
                state.totalFiles,
                formatGb(state.downloadedBytes),
                formatGb(state.totalBytes)
            )
        } else if (state.backupOutputDir.isBlank()) {
            binding.textProgressDetail.text = getString(com.edosko.wp.R.string.backup_folder_pending)
        }
    }

    private fun progressPercent(bytes: Long, totalBytes: Long): Int =
        if (totalBytes > 0) ((bytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0

    private fun goHome() {
        syncFromProgressBus()
        state = loadRecoveryState()
        persistProgressState()
        moveTaskToBack(false)
        startActivity(Intent(this, HomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        })
    }

    private fun confirmStop() {
        AlertDialog.Builder(this)
            .setMessage(com.edosko.wp.R.string.recovery_stop_confirm)
            .setPositiveButton(com.edosko.wp.R.string.recovery_stop) { _, _ ->
                userStopped = true
                RecoveryWorkManager.cancel(this)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun renderSteps() {
        val sb = StringBuilder()
        for ((id, labelRes) in stepLabels) {
            val (status, detail) = stepStatus[id] ?: (StepStatus.PENDING to "")
            val icon = when (status) {
                StepStatus.DONE -> "✓"
                StepStatus.RUNNING -> "…"
                StepStatus.SKIPPED -> "-"
                StepStatus.FAILED -> "✗"
                StepStatus.PENDING -> "○"
            }
            sb.append("$icon ${getString(labelRes)}")
            if (detail.isNotBlank()) sb.append(" — $detail")
            sb.append("\n")
        }
        if (state.accountWarnings.isNotBlank()) {
            sb.append("\n⚠ ${state.accountWarnings}")
        }
        binding.textSteps.text = sb.toString().trim()
    }

    private fun formatGb(bytes: Long): String =
        String.format("%.2f", bytes / (1024.0 * 1024.0 * 1024.0))

    companion object {
        const val EXTRA_DECRYPT_ONLY = "decrypt_only"

        fun openExisting(context: android.content.Context) {
            context.startActivity(Intent(context, RecoveryActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            })
        }

        fun openDecryptOnly(context: android.content.Context) {
            context.startActivity(Intent(context, RecoveryActivity::class.java).apply {
                putExtra(EXTRA_DECRYPT_ONLY, true)
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            })
        }
    }
}
