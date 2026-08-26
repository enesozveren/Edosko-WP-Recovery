package com.edosko.wp.local

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.edosko.wp.crypto.WhatsappDbDecryptor
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.util.AppPaths
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupImportResult(
    val outputDir: File,
    val fileCount: Int,
    val totalBytes: Long,
    val phoneHint: String
)

class SafBackupFolderImporter(private val context: Context) {

    private val dbDecryptor = WhatsappDbDecryptor()

    fun importTree(treeUri: Uri): BackupImportResult {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalArgumentException(context.getString(com.edosko.wp.R.string.err_folder_open_failed))
        val phoneHint = guessPhoneFromName(root.name)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val dest = File(AppPaths.backupsRoot(context), "imported_${phoneHint}_$stamp")
        dest.mkdirs()
        copyDocumentTree(root, dest, "")
        if (dbDecryptor.findEncryptedDbFiles(dest).isEmpty()) {
            dest.deleteRecursively()
            throw IllegalArgumentException(context.getString(com.edosko.wp.R.string.err_no_crypt_in_folder))
        }
        var count = 0
        var bytes = 0L
        dest.walkTopDown().forEach { f ->
            if (f.isFile) {
                count++
                bytes += f.length()
            }
        }
        return BackupImportResult(dest, count, bytes, phoneHint)
    }

    fun applyToState(state: RecoveryState, result: BackupImportResult) {
        state.backupOutputDir = result.outputDir.absolutePath
        state.backupPhone = result.phoneHint
        state.backupName = "local/${result.outputDir.name}"
        state.downloadedFiles = result.fileCount
        state.totalFiles = result.fileCount
        state.downloadedBytes = result.totalBytes
        state.totalBytes = result.totalBytes
    }

    private fun copyDocumentTree(doc: DocumentFile, destDir: File, relative: String) {
        if (doc.isDirectory) {
            for (child in doc.listFiles()) {
                val childRel = if (relative.isEmpty()) child.name ?: "item" else "$relative/${child.name}"
                copyDocumentTree(child, destDir, childRel)
            }
        } else if (doc.isFile) {
            val out = File(destDir, relative)
            out.parentFile?.mkdirs()
            context.contentResolver.openInputStream(doc.uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun guessPhoneFromName(name: String?): String {
        if (name.isNullOrBlank()) return "imported"
        val digits = Regex("\\d{10,15}").find(name.replace(Regex("[^0-9]"), " ").replace(" ", ""))
        return digits?.value?.takeLast(12) ?: name.take(24).replace(Regex("[^a-zA-Z0-9_]"), "_")
    }
}
