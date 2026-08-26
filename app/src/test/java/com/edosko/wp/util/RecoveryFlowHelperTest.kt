package com.edosko.wp.util

import com.edosko.wp.model.RecoveryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFolderHelperTest {

    @Test
    fun pushRecentName_keepsMaxFive() {
        var raw = ""
        repeat(7) { i -> raw = BackupFolderHelper.pushRecentName(raw, "file_$i") }
        assertEquals(5, BackupFolderHelper.parseRecentNames(raw).size)
        assertEquals("file_6", BackupFolderHelper.parseRecentNames(raw).first())
    }
}

class RecoveryFlowHelperTest {

    @Test
    fun isDownloadComplete_whenCountsMatch() {
        val state = RecoveryState(totalFiles = 10, downloadedFiles = 10)
        assertTrue(RecoveryFlowHelper.isDownloadComplete(state))
    }

    @Test
    fun isDownloadComplete_whenPartial() {
        val state = RecoveryState(totalFiles = 10, downloadedFiles = 3)
        assertFalse(RecoveryFlowHelper.isDownloadComplete(state))
    }

    @Test
    fun mergeDownloadProgress_takesHighestCounters() {
        val target = RecoveryState(downloadedFiles = 0, downloadedBytes = 0, totalFiles = 100, totalBytes = 1000)
        val staleSession = RecoveryState(downloadedFiles = 0, downloadedBytes = 0, totalFiles = 100, totalBytes = 1000)
        val store = RecoveryState(downloadedFiles = 42, downloadedBytes = 500, totalFiles = 100, totalBytes = 1000)
        RecoveryFlowHelper.mergeDownloadProgress(target, staleSession, store)
        assertEquals(42, target.downloadedFiles)
        assertEquals(500L, target.downloadedBytes)
    }
}
