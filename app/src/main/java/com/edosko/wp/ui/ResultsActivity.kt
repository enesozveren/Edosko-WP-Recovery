package com.edosko.wp.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.edosko.wp.SessionHolder
import com.edosko.wp.databinding.ActivityResultsBinding
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.util.RecoveryFlowHelper
import com.edosko.wp.util.RecoveryStateStore
import java.io.File

class ResultsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_USE_LAST_COMPLETED = "use_last_completed"
    }

    private lateinit var binding: ActivityResultsBinding
    private var exportZip: File? = null
    private var htmlFile: File? = null
    private lateinit var state: RecoveryState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val useLast = intent.getBooleanExtra(EXTRA_USE_LAST_COMPLETED, false)
        val loaded = when {
            useLast -> RecoveryStateStore.loadLastCompleted(this)
            else -> SessionHolder.recoveryState ?: RecoveryStateStore.loadLastCompleted(this)
                ?: RecoveryStateStore.load(this)
        }
        if (loaded == null) {
            finish()
            return
        }
        state = loaded

        exportZip = state.exportZipPath.takeIf { it.isNotBlank() }?.let { File(it) }
        htmlFile = state.htmlPath.takeIf { it.isNotBlank() }?.let { File(it) }

        binding.textSummary.text = buildString {
            appendLine(getString(com.edosko.wp.R.string.results_summary_email, state.email))
            appendLine(getString(com.edosko.wp.R.string.results_summary_downloaded, state.downloadedFiles))
            appendLine(
                getString(
                    com.edosko.wp.R.string.results_summary_size,
                    "%.2f".format(state.downloadedBytes / (1024.0 * 1024.0 * 1024.0))
                )
            )
            appendLine(
                getString(
                    com.edosko.wp.R.string.results_summary_key,
                    if (state.keyPath.isNotBlank()) {
                        getString(com.edosko.wp.R.string.home_yes)
                    } else {
                        getString(com.edosko.wp.R.string.home_no)
                    }
                )
            )
            if (state.mergedDbPath.isNotBlank()) {
                appendLine(getString(com.edosko.wp.R.string.results_summary_db, state.mergedDbPath))
            }
            if (exportZip?.exists() == true) {
                appendLine(getString(com.edosko.wp.R.string.results_summary_package, exportZip!!.name))
            }
            if (SessionHolder.recoveryInProgress) {
                appendLine("")
                appendLine(getString(com.edosko.wp.R.string.results_download_still_running))
            }
            if (state.accountWarnings.isNotBlank()) {
                appendLine("")
                appendLine(getString(com.edosko.wp.R.string.results_warnings_title))
                appendLine(state.accountWarnings)
            }
            if (state.lastError.isNotBlank()) {
                appendLine("")
                appendLine(getString(com.edosko.wp.R.string.results_last_error, state.lastError))
            }
        }

        if (state.keyPath.isBlank() || RecoveryFlowHelper.needsDecryptOnly(state)) {
            binding.textKeyNote.visibility = View.VISIBLE
        }

        if (RecoveryFlowHelper.needsDecryptOnly(state)) {
            binding.buttonDecryptOnly.visibility = View.VISIBLE
            binding.buttonDecryptOnly.setOnClickListener { startDecryptOnlyFlow() }
        }

        if (htmlFile?.exists() == true) {
            binding.buttonOpenHtml.visibility = View.VISIBLE
            binding.buttonOpenHtml.setOnClickListener {
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", htmlFile!!)
                startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "text/html")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }
        }

        binding.buttonShare.setOnClickListener {
            val file = exportZip
            if (file == null || !file.exists()) return@setOnClickListener
            AlertDialog.Builder(this)
                .setMessage(com.edosko.wp.R.string.share_zip_warning)
                .setPositiveButton(com.edosko.wp.R.string.results_share) { _, _ -> shareZip(file) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        binding.buttonHome.setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            })
            finish()
        }
    }

    private fun startDecryptOnlyFlow() {
        SessionHolder.recoveryState = state
        if (RecoveryFlowHelper.canStartDecryptOnly(state)) {
            RecoveryActivity.openDecryptOnly(this)
        } else {
            startActivity(Intent(this, PrepareRecoveryActivity::class.java))
        }
        finish()
    }

    private fun shareZip(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }
}
