package com.edosko.wp.util

import android.content.Context
import com.edosko.wp.SessionHolder
import com.edosko.wp.crypto.WhatsappDbDecryptor
import com.edosko.wp.model.RecoveryState
import com.edosko.wp.recovery.DownloadProgressSnapshot
import com.edosko.wp.recovery.RecoveryProgressBus
import java.io.File

object RecoveryFlowHelper {

    private val dbDecryptor = WhatsappDbDecryptor()

    fun isDownloadComplete(state: RecoveryState): Boolean =
        state.totalFiles > 0 && state.downloadedFiles >= state.totalFiles

    fun hasBackupOnDisk(state: RecoveryState): Boolean {
        val dir = state.backupOutputDir.takeIf { it.isNotBlank() }?.let { File(it) } ?: return false
        if (!dir.isDirectory) return false
        return dbDecryptor.findEncryptedDbFiles(dir).isNotEmpty()
    }

    fun needsDecryptOnly(state: RecoveryState): Boolean =
        hasBackupOnDisk(state) &&
            state.mergedDbPath.isBlank() &&
            state.htmlPath.isBlank()

    fun hasValidKey(state: RecoveryState): Boolean {
        val path = state.keyPath.takeIf { it.isNotBlank() } ?: return false
        return File(path).exists()
    }

    fun canStartDecryptOnly(state: RecoveryState): Boolean =
        needsDecryptOnly(state) && hasValidKey(state)

    fun pickStateForDecrypt(active: RecoveryState?, last: RecoveryState?): RecoveryState? {
        if (active != null && needsDecryptOnly(active)) return active
        if (last != null && needsDecryptOnly(last)) return last
        return null
    }

    /** Merges the latest download counters from store, session, and live progress bus. */
    fun mergeDownloadProgress(state: RecoveryState, vararg sources: RecoveryState?) {
        for (source in sources) {
            if (source == null) continue
            if (source.totalFiles > state.totalFiles) state.totalFiles = source.totalFiles
            if (source.totalBytes > state.totalBytes) state.totalBytes = source.totalBytes
            if (source.downloadedFiles > state.downloadedFiles) {
                state.downloadedFiles = source.downloadedFiles
            }
            if (source.downloadedBytes > state.downloadedBytes) {
                state.downloadedBytes = source.downloadedBytes
            }
            if (source.recentDownloadNames.length > state.recentDownloadNames.length) {
                state.recentDownloadNames = source.recentDownloadNames
            }
        }
        RecoveryProgressBus.downloadProgress?.let { applyDownloadSnapshot(state, it) }
    }

    fun applyDownloadSnapshot(state: RecoveryState, snapshot: DownloadProgressSnapshot) {
        if (snapshot.totalFiles > state.totalFiles) state.totalFiles = snapshot.totalFiles
        if (snapshot.totalBytes > state.totalBytes) state.totalBytes = snapshot.totalBytes
        if (snapshot.downloadedFiles > state.downloadedFiles) {
            state.downloadedFiles = snapshot.downloadedFiles
        }
        if (snapshot.downloadedBytes > state.downloadedBytes) {
            state.downloadedBytes = snapshot.downloadedBytes
        }
    }

    fun resolveActiveState(context: Context): RecoveryState {
        val store = RecoveryStateStore.load(context)
        val session = SessionHolder.recoveryState
        val last = RecoveryStateStore.loadLastCompleted(context)
        val base = (store ?: session ?: last)?.copy()
            ?: RecoveryState(
                email = SessionHolder.email,
                androidId = SessionHolder.androidId
            )
        mergeMetadata(base, store, session, last)
        mergeDownloadProgress(base, store, session)
        return base
    }

    private fun mergeMetadata(base: RecoveryState, vararg sources: RecoveryState?) {
        for (source in sources) {
            if (source == null) continue
            if (base.email.isBlank() && source.email.isNotBlank()) base.email = source.email
            if (base.androidId.isBlank() && source.androidId.isNotBlank()) {
                base.androidId = source.androidId
            }
            if (base.backupName.isBlank() && source.backupName.isNotBlank()) {
                base.backupName = source.backupName
            }
            if (base.backupPhone.isBlank() && source.backupPhone.isNotBlank()) {
                base.backupPhone = source.backupPhone
            }
            if (base.backupOutputDir.isBlank() && source.backupOutputDir.isNotBlank()) {
                base.backupOutputDir = source.backupOutputDir
            }
            if (base.keyPath.isBlank() && source.keyPath.isNotBlank()) base.keyPath = source.keyPath
        }
    }
}
