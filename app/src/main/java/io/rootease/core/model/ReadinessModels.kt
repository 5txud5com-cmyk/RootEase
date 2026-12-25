package io.rootease.core.model

enum class CheckStatus {
    PASS,
    WARNING,
    FAIL,
    INFO
}

data class ReadinessCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val status: CheckStatus,
    val canQuickFix: Boolean = false
)

data class PlayIntegrityVerdict(
    val basic: Boolean,
    val device: Boolean,
    val strong: Boolean,
    val virtual: Boolean,
    val appRecognition: String,
    val appLicensing: String,
    val checkedAtIso: String
)

data class CloudSyncStatus(
    val banksUpdatedAt: String,
    val pluginsUpdatedAt: String,
    val sourceLabel: String,
    val isSyncing: Boolean = false,
    val lastError: String? = null
)
