package io.rootease.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LocalizedText(
    val ru: String,
    val en: String
) {
    fun resolve(isRussian: Boolean): String = if (isRussian) ru else en
}

@Serializable
data class BanksCatalog(
    val schemaVersion: Int,
    val updatedAt: String,
    val apps: List<BankAppEntry>
)

@Serializable
data class BankAppEntry(
    val packageName: String,
    val name: LocalizedText,
    val category: String,
    val strictness: String, // "critical" | "high" | "medium"
    val recommendedActions: List<String>,
    val notes: LocalizedText
)
