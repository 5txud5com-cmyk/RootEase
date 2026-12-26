package io.rootease.core.plugins

import io.rootease.core.model.PluginModuleEntry

/**
 * Источник ZIP-архива модуля: встроен в assets/plugins/ или загружается по сети.
 */
sealed interface PluginSource {
    data class BundledAsset(
        val assetFileName: String,
        val sizeBytes: Long,
        val detectedModulePropId: String?
    ) : PluginSource

    data class RemoteUrl(
        val url: String
    ) : PluginSource

    data object InfoOnly : PluginSource
}

/**
 * Объединённая карточка модуля для экрана «Плагины» (встроенный .zip + метаданные из plugins.json).
 */
data class PluginCatalogItem(
    val key: String,
    val moduleId: String,
    val name: String,
    val version: String = "",
    val author: String,
    val category: String,
    val descriptionRu: String,
    val descriptionEn: String,
    val installTipRu: String,
    val installTipEn: String,
    val source: PluginSource,
    val installedVersion: String? = null,
    val isInstalled: Boolean = false,
    val isDisabled: Boolean = false
) {
    fun localizedDescription(isRussian: Boolean): String =
        if (isRussian) descriptionRu else descriptionEn

    fun localizedTip(isRussian: Boolean): String =
        if (isRussian) installTipRu else installTipEn
}

/**
 * Результат строгой проверки совместимости перед установкой модуля.
 */
data class CompatibilityResult(
    val isBlocked: Boolean,
    val reasons: List<String>,
    val warnings: List<String>
) {
    val hasWarnings: Boolean get() = warnings.isNotEmpty()
    val isFullyCompatible: Boolean get() = !isBlocked && warnings.isEmpty()
}

/**
 * Состояние прогресса подготовки, проверки и установки модуля.
 */
sealed interface InstallProgressState {
    data object Idle : InstallProgressState

    data class Transferring(
        val moduleName: String,
        val isNetworkDownload: Boolean,
        val progressPercent: Int,
        val bytesTransferred: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Double
    ) : InstallProgressState

    data class Verifying(
        val moduleName: String
    ) : InstallProgressState

    data class Installing(
        val moduleName: String,
        val logLines: List<String>
    ) : InstallProgressState

    data class Finished(
        val moduleName: String,
        val success: Boolean,
        val logLines: List<String>,
        val errorMessage: String? = null
    ) : InstallProgressState
}
