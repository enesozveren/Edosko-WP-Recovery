package com.edosko.wp.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.edosko.wp.SessionHolder
import com.edosko.wp.crypto.KeyValidator
import com.edosko.wp.databinding.ActivityPrepareRecoveryBinding
import com.edosko.wp.local.DatabaseScanner
import com.edosko.wp.local.RootHelper
import com.edosko.wp.local.RootKeyExtractor
import com.edosko.wp.local.SafBackupFolderImporter
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.util.AppPaths
import com.edosko.wp.util.RecoveryFlowHelper
import com.edosko.wp.util.RecoveryStateStore
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PrepareRecoveryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrepareRecoveryBinding
    private lateinit var state: RecoveryState
    private var autoScanFound = false
    private var decryptOnlyMode = false

    private val pickKeyLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                val out = File(AppPaths.workRoot(this), "imported-key")
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { output -> input.copyTo(output) }
                KeyValidator.validate(out)
                state.keyPath = out.absolutePath
                updateKeyStatus(getString(com.edosko.wp.R.string.key_status_imported))
            }
        } catch (e: Exception) {
            Toast.makeText(this, getString(com.edosko.wp.R.string.key_invalid, e.message), Toast.LENGTH_LONG).show()
        }
    }

    private val pickFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        state.databasesTreeUri = uri.toString()
        autoScanFound = false
        binding.textFolderStatus.text = getString(
            com.edosko.wp.R.string.folder_manual_selected,
            uri.lastPathSegment ?: "?"
        )
        binding.buttonPickFolder.visibility = View.VISIBLE
    }

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        lifecycleScope.launch {
            try {
                binding.textFolderStatus.text = getString(com.edosko.wp.R.string.folder_scanning)
                val result = withContext(Dispatchers.IO) {
                    SafBackupFolderImporter(this@PrepareRecoveryActivity).importTree(uri)
                }
                SafBackupFolderImporter(this@PrepareRecoveryActivity).applyToState(state, result)
                decryptOnlyMode = RecoveryFlowHelper.needsDecryptOnly(state)
                if (decryptOnlyMode) {
                    binding.textDecryptHint.visibility = View.VISIBLE
                    binding.buttonStartRecovery.text = getString(com.edosko.wp.R.string.decrypt_only_start)
                }
                binding.textFolderStatus.text = getString(
                    com.edosko.wp.R.string.import_backup_done,
                    result.fileCount
                )
                RecoveryStateStore.save(this@PrepareRecoveryActivity, state)
            } catch (e: Exception) {
                Toast.makeText(this@PrepareRecoveryActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPrepareRecoveryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        state = SessionHolder.recoveryState ?: RecoveryStateStore.load(this)
            ?: RecoveryStateStore.loadLastCompleted(this)
            ?: RecoveryState(email = SessionHolder.email, androidId = SessionHolder.androidId)

        decryptOnlyMode = RecoveryFlowHelper.needsDecryptOnly(state)
        if (decryptOnlyMode) {
            binding.textDecryptHint.visibility = View.VISIBLE
            binding.buttonStartRecovery.text = getString(com.edosko.wp.R.string.decrypt_only_start)
        }

        if (state.keyPath.isNotBlank() && File(state.keyPath).exists()) {
            updateKeyStatus(getString(com.edosko.wp.R.string.key_status_ready))
        } else {
            updateKeyStatus(getString(com.edosko.wp.R.string.key_status_none))
        }

        val saved = RecoveryStateStore.load(this)
        if (saved != null && saved.downloadedFiles > 0 && saved.downloadedFiles < saved.totalFiles) {
            binding.textResumeHint.visibility = View.VISIBLE
            binding.textResumeHint.text = getString(
                com.edosko.wp.R.string.resume_hint,
                saved.downloadedFiles,
                saved.totalFiles
            )
            state = saved
        }

        if (state.databasesTreeUri.isNotBlank()) {
            binding.textFolderStatus.text = getString(
                com.edosko.wp.R.string.folder_manual_selected,
                state.databasesTreeUri.substringAfterLast('/').take(48)
            )
            binding.buttonPickFolder.visibility = View.VISIBLE
        } else {
            autoScanDatabases()
        }

        checkRootAccess()

        binding.buttonImportKey.setOnClickListener { pickKeyLauncher.launch(arrayOf("*/*")) }
        binding.buttonPickFolder.setOnClickListener { pickFolderLauncher.launch(null) }
        binding.buttonImportBackup.setOnClickListener { importBackupLauncher.launch(null) }
        binding.buttonTryRootKey.setOnClickListener { tryRootKey(auto = false) }
        binding.buttonStartRecovery.setOnClickListener {
            if (decryptOnlyMode && !RecoveryFlowHelper.hasValidKey(state)) {
                Toast.makeText(this, com.edosko.wp.R.string.decrypt_only_need_key, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            SessionHolder.recoveryState = state
            RecoveryStateStore.save(this, state)
            if (decryptOnlyMode) {
                startActivity(Intent(this, RecoveryActivity::class.java).apply {
                    putExtra(RecoveryActivity.EXTRA_DECRYPT_ONLY, true)
                })
            } else {
                startActivity(Intent(this, RecoveryActivity::class.java))
            }
            finish()
        }
        binding.buttonHome.setOnClickListener { goHome() }
    }

    private fun goHome() {
        SessionHolder.recoveryState = state
        RecoveryStateStore.save(this, state)
        startActivity(Intent(this, HomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
        })
        finish()
    }

    private fun autoScanDatabases() {
        binding.textFolderStatus.text = getString(com.edosko.wp.R.string.folder_scanning)
        binding.buttonPickFolder.visibility = View.GONE
        Thread {
            val result = DatabaseScanner(this).scan()
            runOnUiThread { applyAutoScanResult(result.count, result.sourceDir?.name) }
        }.start()
    }

    private fun applyAutoScanResult(count: Int, folderName: String?) {
        autoScanFound = count > 0
        if (autoScanFound) {
            binding.textFolderStatus.text = getString(
                com.edosko.wp.R.string.folder_auto_found,
                count,
                folderName ?: "Databases"
            )
            binding.buttonPickFolder.visibility = View.GONE
        } else {
            binding.textFolderStatus.text = getString(com.edosko.wp.R.string.folder_not_found)
            binding.buttonPickFolder.visibility = View.VISIBLE
        }
    }

    private fun checkRootAccess() {
        Thread {
            val status = RootHelper.checkRootAccess()
            runOnUiThread {
                if (status.available) {
                    binding.textRootStatus.text = getString(com.edosko.wp.R.string.root_status_available)
                    binding.buttonTryRootKey.visibility = View.VISIBLE
                    if (state.keyPath.isBlank() || !File(state.keyPath).exists()) {
                        tryRootKey(auto = true)
                    }
                } else {
                    binding.textRootStatus.text = getString(com.edosko.wp.R.string.root_status_unavailable)
                }
            }
        }.start()
    }

    private fun tryRootKey(auto: Boolean = false) {
        if (!auto) {
            binding.textKeyStatus.text = getString(com.edosko.wp.R.string.root_key_trying)
        }
        Thread {
            val out = File(AppPaths.workRoot(this), "key")
            val result = RootKeyExtractor().tryExtractDetailed(out)
            runOnUiThread {
                if (result.success) {
                    try {
                        KeyValidator.validate(out)
                        state.keyPath = out.absolutePath
                        val source = result.sourcePath?.substringAfterLast('/') ?: "key"
                        updateKeyStatus(
                            getString(com.edosko.wp.R.string.key_status_root) +
                                " — " + getString(com.edosko.wp.R.string.root_key_from, source)
                        )
                    } catch (e: Exception) {
                        out.delete()
                        if (!auto) {
                            Toast.makeText(this, getString(com.edosko.wp.R.string.key_invalid, e.message), Toast.LENGTH_LONG).show()
                        }
                        updateKeyStatus(getString(com.edosko.wp.R.string.key_status_none))
                    }
                } else if (!auto) {
                    Toast.makeText(
                        this,
                        getString(com.edosko.wp.R.string.root_key_fail_detail, result.message),
                        Toast.LENGTH_LONG
                    ).show()
                    updateKeyStatus(getString(com.edosko.wp.R.string.key_status_none))
                }
            }
        }.start()
    }

    private fun updateKeyStatus(text: String) {
        binding.textKeyStatus.text = text
    }
}
