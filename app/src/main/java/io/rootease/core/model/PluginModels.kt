package io.rootease.core.model

import kotlinx.serialization.Serializable

@Serializable
data class PluginsCatalog(
    val schemaVersion: Int,
    val updatedAt: String,
    val modules: List<PluginModuleEntry>
)

@Serializable
data class PluginModuleEntry(
    val id: String,
    val name: String,
    val author: String,
    val category: String,
    val summary: LocalizedText,
    val installTip: LocalizedText,
    val supportedRoots: List<String>,
    val requiresZygisk: Boolean,
    val providesZygisk: Boolean,
    val incompatibleWith: List<String>,
    val supportedAbis: List<String>,
    val minAndroidSdk: Int,
    val officialRepoUrl: String,
    val releasesApiUrl: String? = null,
    val downloadUrl: String? = null,
    val sha256: String? = null,
    val recommended: Boolean = false
)
