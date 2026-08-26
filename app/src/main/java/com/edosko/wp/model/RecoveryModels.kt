package com.edosko.wp.model

enum class StepStatus {
    PENDING, RUNNING, DONE, SKIPPED, FAILED
}

data class RecoveryStep(
    val id: String,
    val label: String,
    var status: StepStatus = StepStatus.PENDING,
    var detail: String = ""
)

data class RecoveryState(
    var email: String = "",
    var androidId: String = "",
    var backupName: String = "",
    var backupPhone: String = "",
    var backupOutputDir: String = "",
    var localDatabasesZip: String = "",
    var keyPath: String = "",
    var mergedDbPath: String = "",
    var exportZipPath: String = "",
    var databasesTreeUri: String = "",
    var accountWarnings: String = "",
    var htmlPath: String = "",
    var downloadedBytes: Long = 0,
    var totalBytes: Long = 0,
    var downloadedFiles: Int = 0,
    var totalFiles: Int = 0,
    var recentDownloadNames: String = "",
    var currentStepIndex: Int = 0,
    var lastError: String = ""
) {
    fun toJsonMap(): Map<String, String> = mapOf(
        "email" to email,
        "androidId" to androidId,
        "backupName" to backupName,
        "backupPhone" to backupPhone,
        "backupOutputDir" to backupOutputDir,
        "localDatabasesZip" to localDatabasesZip,
        "keyPath" to keyPath,
        "mergedDbPath" to mergedDbPath,
        "exportZipPath" to exportZipPath,
        "databasesTreeUri" to databasesTreeUri,
        "accountWarnings" to accountWarnings,
        "htmlPath" to htmlPath,
        "downloadedBytes" to downloadedBytes.toString(),
        "totalBytes" to totalBytes.toString(),
        "downloadedFiles" to downloadedFiles.toString(),
        "totalFiles" to totalFiles.toString(),
        "recentDownloadNames" to recentDownloadNames,
        "currentStepIndex" to currentStepIndex.toString(),
        "lastError" to lastError
    )

    companion object {
        fun fromMap(map: Map<String, String>): RecoveryState = RecoveryState(
            email = map["email"] ?: "",
            androidId = map["androidId"] ?: "",
            backupName = map["backupName"] ?: "",
            backupPhone = map["backupPhone"] ?: "",
            backupOutputDir = map["backupOutputDir"] ?: "",
            localDatabasesZip = map["localDatabasesZip"] ?: "",
            keyPath = map["keyPath"] ?: "",
            mergedDbPath = map["mergedDbPath"] ?: "",
            exportZipPath = map["exportZipPath"] ?: "",
            databasesTreeUri = map["databasesTreeUri"] ?: "",
            accountWarnings = map["accountWarnings"] ?: "",
            htmlPath = map["htmlPath"] ?: "",
            downloadedBytes = map["downloadedBytes"]?.toLongOrNull() ?: 0,
            totalBytes = map["totalBytes"]?.toLongOrNull() ?: 0,
            downloadedFiles = map["downloadedFiles"]?.toIntOrNull() ?: 0,
            totalFiles = map["totalFiles"]?.toIntOrNull() ?: 0,
            recentDownloadNames = map["recentDownloadNames"] ?: "",
            currentStepIndex = map["currentStepIndex"]?.toIntOrNull() ?: 0,
            lastError = map["lastError"] ?: ""
        )
    }
}

data class BackupInfo(
    val name: String,
    val phoneNumber: String,
    val updateTime: String,
    val totalSizeBytes: Long,
    val chatSizeBytes: Long
)

data class BackupFileEntry(
    val apiPath: String,
    val relativePath: String,
    val hash: String,
    val size: Long
)
