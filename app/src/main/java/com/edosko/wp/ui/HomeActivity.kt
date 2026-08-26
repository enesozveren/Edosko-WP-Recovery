package com.edosko.wp.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edosko.wp.SessionHolder
import com.edosko.wp.auth.TokenStore
import com.edosko.wp.databinding.ActivityHomeBinding
import com.edosko.wp.local.RootHelper
import com.edosko.wp.local.SafBackupFolderImporter
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.recovery.RecoveryJobHolder
import com.edosko.wp.recovery.RecoveryWorkManager
import com.edosko.wp.util.BackupFolderHelper
import com.edosko.wp.util.DeviceInfoHelper
import com.edosko.wp.util.LocaleHelper
import com.edosko.wp.util.RecoveryFlowHelper
import com.edosko.wp.util.RecoveryStateStore
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private val tokenStore by lazy { TokenStore(this) }
    private lateinit var startupPermissions: StartupPermissionCoordinator

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    SafBackupFolderImporter(this@HomeActivity).importTree(uri)
                }
                val state = RecoveryStateStore.load(this@HomeActivity)
                    ?: RecoveryStateStore.loadLastCompleted(this@HomeActivity)
                    ?: RecoveryState(email = tokenStore.getEmail().orEmpty())
                SafBackupFolderImporter(this@HomeActivity).applyToState(state, result)
                SessionHolder.recoveryState = state
                RecoveryStateStore.save(this@HomeActivity, state)
                RecoveryStateStore.saveLastCompleted(this@HomeActivity, state)
                Toast.makeText(
                    this@HomeActivity,
                    getString(com.edosko.wp.R.string.import_backup_done, result.fileCount),
                    Toast.LENGTH_LONG
                ).show()
                refreshDashboard()
            } catch (e: Exception) {
                Toast.makeText(this@HomeActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        startupPermissions = StartupPermissionCoordinator(this)

        binding.buttonContinue.setOnClickListener { startActivity(resolveContinueIntent()) }
        binding.buttonNewRecovery.setOnClickListener { startNewRecovery() }
        binding.buttonPrepare.setOnClickListener { goToPrepare() }
        binding.buttonViewResults.setOnClickListener { openLastResults() }
        binding.buttonSettings.setOnClickListener { showSettings() }
        binding.buttonDecryptOnly.setOnClickListener { startDecryptOnlyFlow() }
        binding.buttonImportBackup.setOnClickListener { startImportBackupFlow() }
    }

    override fun onResume() {
        super.onResume()
        startupPermissions.startIfNeeded()
        refreshDashboard()
    }

    private fun refreshDashboard() {
        val active = RecoveryStateStore.load(this)
        val last = RecoveryStateStore.loadLastCompleted(this)
        val progressState = if (SessionHolder.recoveryInProgress || RecoveryWorkManager.isRunning(this)) {
            RecoveryFlowHelper.resolveActiveState(this)
        } else {
            active
        }
        val hasSession = tokenStore.hasValidSession()
        val email = tokenStore.getEmail() ?: active?.email ?: SessionHolder.email
        val keyPath = active?.keyPath?.takeIf { it.isNotBlank() }
            ?: last?.keyPath.orEmpty()
        val hasKey = keyPath.isNotBlank() && File(keyPath).exists()
        val freeGb = DeviceInfoHelper.getFreeSpaceGb(this).roundToInt()
        val storageOk = DeviceInfoHelper.hasEnoughStorage(this)
        val rootOk = RootHelper.isRootAvailable()

        binding.textStatusSummary.text = buildString {
            appendLine(getString(com.edosko.wp.R.string.home_status_email, email.ifBlank { "—" }))
            appendLine(
                getString(
                    com.edosko.wp.R.string.home_status_session,
                    if (hasSession) getString(com.edosko.wp.R.string.home_yes) else getString(com.edosko.wp.R.string.home_no)
                )
            )
            appendLine(
                getString(
                    com.edosko.wp.R.string.home_status_key,
                    if (hasKey) getString(com.edosko.wp.R.string.home_yes) else getString(com.edosko.wp.R.string.home_no)
                )
            )
            appendLine(
                getString(
                    com.edosko.wp.R.string.home_status_root,
                    if (rootOk) getString(com.edosko.wp.R.string.home_yes) else getString(com.edosko.wp.R.string.home_no)
                )
            )
            append(
                getString(
                    com.edosko.wp.R.string.home_status_storage,
                    freeGb,
                    if (storageOk) "" else " ⚠"
                )
            )
        }

        val partial = active?.let { isPartialDownload(it) } == true
            || progressState?.let { isPartialDownload(it) } == true
        val running = SessionHolder.recoveryInProgress || RecoveryWorkManager.isRunning(this)

        if (partial || running) {
            binding.cardProgress.visibility = View.VISIBLE
            val state = progressState ?: active
            val pct = if (state != null && state.totalBytes > 0) {
                ((state.downloadedBytes * 100) / state.totalBytes).toInt()
            } else if (state != null && state.totalFiles > 0) {
                ((state.downloadedFiles * 100) / state.totalFiles)
            } else 0
            binding.progressPartial.progress = pct.coerceIn(0, 100)
            binding.textProgressSummary.text = when {
                running && state == null ->
                    getString(com.edosko.wp.R.string.home_progress_running, 0)
                running ->
                    getString(com.edosko.wp.R.string.home_progress_running, pct)
                state != null ->
                    getString(
                        com.edosko.wp.R.string.home_progress_partial,
                        state.downloadedFiles,
                        state.totalFiles,
                        formatGb(state.downloadedBytes),
                        formatGb(state.totalBytes)
                    )
                else -> ""
            }
            binding.buttonContinue.visibility = View.VISIBLE
            binding.buttonContinue.text = if (running) {
                getString(com.edosko.wp.R.string.home_open_recovery)
            } else {
                getString(com.edosko.wp.R.string.home_continue)
            }
        } else {
            binding.cardProgress.visibility = View.GONE
            binding.buttonContinue.visibility = View.GONE
        }

        val hasLastResult = last != null && last.exportZipPath.isNotBlank() && File(last.exportZipPath).exists()
        if (hasLastResult) {
            binding.cardLastResult.visibility = View.VISIBLE
            binding.buttonViewResults.visibility = View.VISIBLE
            binding.textLastResult.text = getString(
                com.edosko.wp.R.string.home_last_result_summary,
                last!!.email.ifBlank { "—" },
                last.downloadedFiles,
                formatGb(last.downloadedBytes),
                if (last.keyPath.isNotBlank()) getString(com.edosko.wp.R.string.home_yes) else getString(com.edosko.wp.R.string.home_no)
            )
            binding.textLastResultHint.visibility =
                if (partial || running) View.VISIBLE else View.GONE
        } else {
            binding.cardLastResult.visibility = View.GONE
            binding.buttonViewResults.visibility = View.GONE
            binding.textLastResultHint.visibility = View.GONE
        }

        binding.buttonPrepare.visibility =
            if (hasSession) View.VISIBLE else View.GONE

        bindBackupFolderCard(active, last)
        bindDecryptOnlyButton(active, last)
    }

    private fun bindDecryptOnlyButton(active: RecoveryState?, last: RecoveryState?) {
        val decryptState = RecoveryFlowHelper.pickStateForDecrypt(active, last)
        if (decryptState == null || SessionHolder.recoveryInProgress || RecoveryWorkManager.isRunning(this)) {
            binding.buttonDecryptOnly.visibility = View.GONE
            return
        }
        binding.buttonDecryptOnly.visibility = View.VISIBLE
        binding.buttonDecryptOnly.text = if (RecoveryFlowHelper.hasValidKey(decryptState)) {
            getString(com.edosko.wp.R.string.home_decrypt_only)
        } else {
            getString(com.edosko.wp.R.string.decrypt_only_start)
        }
    }

    private fun startDecryptOnlyFlow() {
        val active = RecoveryStateStore.load(this)
        val last = RecoveryStateStore.loadLastCompleted(this)
        val state = RecoveryFlowHelper.pickStateForDecrypt(active, last) ?: return
        SessionHolder.recoveryState = state
        if (RecoveryFlowHelper.canStartDecryptOnly(state)) {
            RecoveryActivity.openDecryptOnly(this)
        } else {
            startActivity(Intent(this, PrepareRecoveryActivity::class.java))
        }
    }

    private fun startImportBackupFlow() {
        importBackupLauncher.launch(null)
    }

    private fun bindBackupFolderCard(active: RecoveryState?, last: RecoveryState?) {
        val dirPath = active?.backupOutputDir?.takeIf { it.isNotBlank() }
            ?: last?.backupOutputDir?.takeIf { it.isNotBlank() }
        if (dirPath.isNullOrBlank()) {
            binding.cardBackupFolder.visibility = View.GONE
            return
        }
        val dir = File(dirPath)
        if (!dir.exists()) {
            binding.cardBackupFolder.visibility = View.GONE
            return
        }
        binding.cardBackupFolder.visibility = View.VISIBLE
        binding.textBackupPath.text = buildString {
            append(dir.absolutePath)
            append('\n')
            append(BackupFolderHelper.adbHint(this@HomeActivity, dir))
        }
        binding.buttonCopyPath.setOnClickListener {
            BackupFolderHelper.copyPath(this, dir)
        }

        val stateForCompare = active ?: last
        lifecycleScope.launch {
            val stats = withContext(Dispatchers.IO) { BackupFolderHelper.scan(dir) }
            if (stats == null) return@launch
            binding.textFolderStats.text = if (stateForCompare != null && stateForCompare.totalFiles > 0) {
                getString(
                    com.edosko.wp.R.string.backup_folder_stats_compare,
                    stats.fileCount,
                    BackupFolderHelper.formatGb(stats.totalBytes),
                    stateForCompare.downloadedFiles,
                    stateForCompare.totalFiles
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

    private fun isPartialDownload(state: RecoveryState): Boolean =
        state.totalFiles > 0 && state.downloadedFiles in 0 until state.totalFiles

    private fun recoveryIntent(): Intent =
        Intent(this, RecoveryActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

    private fun resolveContinueIntent(): Intent {
        if (SessionHolder.recoveryInProgress || RecoveryWorkManager.isRunning(this)) {
            return recoveryIntent()
        }
        val active = RecoveryStateStore.load(this)
        if (active != null && isPartialDownload(active) && tokenStore.hasValidSession()) {
            SessionHolder.recoveryState = active
            return recoveryIntent()
        }
        return goToPrepareIntent()
    }

    private fun startNewRecovery() {
        val active = RecoveryStateStore.load(this)
        if (active != null && isPartialDownload(active)) {
            AlertDialog.Builder(this)
                .setMessage(com.edosko.wp.R.string.home_new_recovery_confirm)
                .setPositiveButton(com.edosko.wp.R.string.home_new_recovery) { _, _ ->
                    RecoveryStateStore.clear(this)
                    SessionHolder.recoveryState = null
                    startActivity(Intent(this, WelcomeActivity::class.java))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            startActivity(Intent(this, WelcomeActivity::class.java))
        }
    }

    private fun goToPrepare() = startActivity(goToPrepareIntent())

    private fun goToPrepareIntent(): Intent {
        syncSessionFromStore()
        return Intent(this, PrepareRecoveryActivity::class.java)
    }

    private fun openLastResults() {
        startActivity(Intent(this, ResultsActivity::class.java).apply {
            putExtra(ResultsActivity.EXTRA_USE_LAST_COMPLETED, true)
        })
    }

    private fun showSettings() {
        AlertDialog.Builder(this)
            .setTitle(com.edosko.wp.R.string.home_settings)
            .setItems(
                arrayOf(
                    getString(com.edosko.wp.R.string.home_settings_language),
                    getString(com.edosko.wp.R.string.home_settings_logout),
                    getString(com.edosko.wp.R.string.home_settings_reset),
                    getString(com.edosko.wp.R.string.home_settings_about)
                )
            ) { _, which ->
                when (which) {
                    0 -> showLanguagePicker()
                    1 -> confirmLogout()
                    2 -> confirmReset()
                    3 -> showAbout()
                }
            }
            .show()
    }

    private fun showLanguagePicker() {
        val tags = LocaleHelper.SUPPORTED_TAGS
        val labels = tags.map { LocaleHelper.displayName(this, it) }.toTypedArray()
        val current = LocaleHelper.getLanguageTag(this)
        val selectedIndex = tags.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(com.edosko.wp.R.string.home_settings_language)
            .setSingleChoiceItems(labels, selectedIndex) { dialog, which ->
                val tag = tags[which]
                if (tag != current) {
                    LocaleHelper.persistLanguage(this, tag)
                    LocaleHelper.applyStoredLocale(this)
                    recreate()
                }
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setMessage(com.edosko.wp.R.string.home_settings_logout_confirm)
            .setPositiveButton(com.edosko.wp.R.string.home_settings_logout) { _, _ ->
                tokenStore.clearSession()
                SessionHolder.email = ""
                refreshDashboard()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setMessage(com.edosko.wp.R.string.home_settings_reset_confirm)
            .setPositiveButton(com.edosko.wp.R.string.home_settings_reset) { _, _ ->
                RecoveryStateStore.clearAll(this)
                SessionHolder.recoveryState = null
                refreshDashboard()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle(com.edosko.wp.R.string.home_settings_about)
            .setMessage(getString(com.edosko.wp.R.string.home_about_body))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun syncSessionFromStore() {
        tokenStore.getEmail()?.let { SessionHolder.email = it }
        tokenStore.getAndroidId()?.let { SessionHolder.androidId = it }
        RecoveryStateStore.load(this)?.let { SessionHolder.recoveryState = it }
    }

    private fun formatGb(bytes: Long): String =
        String.format("%.2f", bytes / (1024.0 * 1024.0 * 1024.0))
}
