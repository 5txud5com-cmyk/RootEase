package io.rootease.core.model

data class DiagnosticsHistoryEntry(
    val id: String,
    val checkedAt: Long,
    val results: List<ReadinessCheckItem>
)
