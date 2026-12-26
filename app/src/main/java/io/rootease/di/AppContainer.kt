package io.rootease.di

import android.content.Context
import io.rootease.core.data.BundledPluginZip
import io.rootease.core.data.CloudRepository
import io.rootease.core.data.ThemePreferences
import io.rootease.core.integrity.PlayIntegrityClient
import io.rootease.core.model.BankAppEntry
import io.rootease.core.model.CloudSyncStatus
import io.rootease.core.model.PluginModuleEntry
import io.rootease.core.plugins.PluginCatalogItem
import io.rootease.core.plugins.PluginInstallManager
import io.rootease.core.plugins.PluginSource
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.InstalledModule
import io.rootease.core.root.LibSuShellExecutor
import io.rootease.core.root.RootDetector
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.RootShellExecutor
import io.rootease.core.root.RootStrategy
import io.rootease.core.root.ShellResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Лёгкий DI-контейнер уровня приложения.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val shell: RootShellExecutor = LibSuShellExecutor()
    val rootDetector: RootDetector = RootDetector(appContext, shell)
    val cloudRepository: CloudRepository = CloudRepository(appContext)
    val playIntegrityClient: PlayIntegrityClient = PlayIntegrityClient(appContext)
    val pluginInstallManager: PluginInstallManager = PluginInstallManager(appContext, shell)
    val themePreferences: ThemePreferences = ThemePreferences(appContext)

    private val _diagnostics = MutableStateFlow<DiagnosticsSnapshot?>(null)
    val diagnostics: StateFlow<DiagnosticsSnapshot?> = _diagnostics.asStateFlow()

    private val _banks = MutableStateFlow<List<BankAppEntry>>(emptyList())
    val banks: StateFlow<List<BankAppEntry>> = _banks.asStateFlow()

    private val _plugins = MutableStateFlow<List<PluginModuleEntry>>(emptyList())
    val plugins: StateFlow<List<PluginModuleEntry>> = _plugins.asStateFlow()

    private val _bundledZips = MutableStateFlow<List<BundledPluginZip>>(emptyList())
    val bundledZips: StateFlow<List<BundledPluginZip>> = _bundledZips.asStateFlow()

    private val _cloudStatus = MutableStateFlow(
        CloudSyncStatus(
            banksUpdatedAt = "-",
            pluginsUpdatedAt = "-",
            sourceLabel = "bundled"
        )
    )
    val cloudStatus: StateFlow<CloudSyncStatus> = _cloudStatus.asStateFlow()

    fun currentStrategy(): RootStrategy {
        val manager = _diagnostics.value?.rootInfo?.manager ?: RootManagerType.UNKNOWN
        return RootStrategy(shell, manager)
    }

    fun bootstrapAsync() {
        scope.launch {
            refreshCatalogsLocal()
            refreshDiagnostics()
        }
    }

    suspend fun refreshDiagnostics(): DiagnosticsSnapshot {
        val snapshot = rootDetector.runFullDiagnostics()
        _diagnostics.value = snapshot
        return snapshot
    }

    suspend fun refreshCatalogsLocal() {
        val (banksCatalog, banksSrc) = cloudRepository.loadBanksCatalog()
        val (pluginsCatalog, pluginsSrc) = cloudRepository.loadPluginsCatalog()
        val zips = cloudRepository.scanBundledPluginZips()
        _banks.value = banksCatalog.apps
        _plugins.value = pluginsCatalog.modules
        _bundledZips.value = zips
        _cloudStatus.value = CloudSyncStatus(
            banksUpdatedAt = banksCatalog.updatedAt,
            pluginsUpdatedAt = pluginsCatalog.updatedAt,
            sourceLabel = "$banksSrc/$pluginsSrc"
        )
    }

    /**
     * Объединяет встроенные .zip модули из assets/plugins/ с метаданными из plugins.json
     * и проверяет статус установки в /data/adb/modules/.
     */
    fun buildUnifiedPlugins(
        catalog: List<PluginModuleEntry>,
        bundled: List<BundledPluginZip>,
        installed: List<InstalledModule>
    ): List<PluginCatalogItem> {
        val items = mutableListOf<PluginCatalogItem>()
        val matchedCatalogIds = mutableSetOf<String>()

        // 1. Сначала добавляем все встроенные .zip из assets/plugins/
        for (zip in bundled) {
            val matchedMeta = matchCatalogEntry(zip, catalog)
            if (matchedMeta != null) {
                matchedCatalogIds += matchedMeta.id
            }
            val effectiveId = zip.moduleId?.takeIf { it.isNotBlank() } ?: matchedMeta?.id ?: zip.fileName.removeSuffix(".zip")
            val effectiveName = matchedMeta?.name ?: zip.name?.takeIf { it.isNotBlank() } ?: zip.fileName.removeSuffix(".zip")

            val installedMatch = findInstalledMatch(effectiveId, effectiveName, installed)
            items += PluginCatalogItem(
                key = "asset:${zip.fileName}",
                moduleId = effectiveId,
                name = effectiveName,
                version = zip.version ?: installedMatch?.version.orEmpty(),
                author = matchedMeta?.author ?: zip.author.orEmpty().ifBlank { "Community" },
                category = matchedMeta?.category ?: "bundled",
                descriptionRu = matchedMeta?.summary?.ru
                    ?: zip.description?.takeIf { it.isNotBlank() }
                    ?: "Встроенный модуль (${zip.fileName}, ${PluginInstallManager.formatBytes(zip.sizeBytes)}).",
                descriptionEn = matchedMeta?.summary?.en
                    ?: zip.description?.takeIf { it.isNotBlank() }
                    ?: "Bundled module (${zip.fileName}, ${PluginInstallManager.formatBytes(zip.sizeBytes)}).",
                installTipRu = matchedMeta?.installTip?.ru ?: "",
                installTipEn = matchedMeta?.installTip?.en ?: "",
                source = PluginSource.BundledAsset(
                    assetFileName = zip.fileName,
                    sizeBytes = zip.sizeBytes,
                    detectedModulePropId = zip.moduleId
                ),
                installedVersion = installedMatch?.version,
                isInstalled = installedMatch != null,
                isDisabled = installedMatch != null && !installedMatch.isEnabled
            )
        }

        // 2. Затем добавляем модули из plugins.json (с внешней ссылкой downloadUrl или справочные)
        for (entry in catalog) {
            if (entry.id in matchedCatalogIds) continue
            val installedMatch = findInstalledMatch(entry.id, entry.name, installed)
            val source = when {
                !entry.downloadUrl.isNullOrBlank() -> PluginSource.RemoteUrl(entry.downloadUrl)
                else -> PluginSource.InfoOnly
            }
            items += PluginCatalogItem(
                key = "catalog:${entry.id}",
                moduleId = entry.id,
                name = entry.name,
                version = installedMatch?.version.orEmpty(),
                author = entry.author,
                category = entry.category,
                descriptionRu = entry.summary.ru,
                descriptionEn = entry.summary.en,
                installTipRu = entry.installTip.ru,
                installTipEn = entry.installTip.en,
                source = source,
                installedVersion = installedMatch?.version,
                isInstalled = installedMatch != null,
                isDisabled = installedMatch != null && !installedMatch.isEnabled
            )
        }

        return items
    }

    private fun matchCatalogEntry(
        zip: BundledPluginZip,
        catalog: List<PluginModuleEntry>
    ): PluginModuleEntry? {
        val normId = normalizeKey(zip.moduleId)
        val normFile = normalizeKey(zip.fileName.removeSuffix(".zip"))
        return catalog.firstOrNull { entry ->
            val entryId = normalizeKey(entry.id)
            val entryName = normalizeKey(entry.name)
            (normId.isNotEmpty() && (normId == entryId || normId in entry.incompatibleWith.map(::normalizeKey))) ||
                normFile.contains(entryId) ||
                normFile.contains(entryName) ||
                (entryId == "playintegrityfix" && (normFile.contains("pif") || normFile.contains("playintegrity"))) ||
                (entryId == "zygisksu" && normFile.contains("zygisknext"))
        }
    }

    private fun findInstalledMatch(
        moduleId: String,
        moduleName: String,
        installed: List<InstalledModule>
    ): InstalledModule? {
        val targetId = normalizeKey(moduleId)
        val targetName = normalizeKey(moduleName)
        return installed.firstOrNull { mod ->
            val modId = normalizeKey(mod.id)
            val modName = normalizeKey(mod.name)
            modId == targetId ||
                modName == targetName ||
                (targetId == "zygisksu" && modId == "zygisknext") ||
                (targetId == "zygisknext" && modId == "zygisksu") ||
                (targetId == "shamiko" && modId == "zygiskshamiko") ||
                (targetId == "zygiskshamiko" && modId == "shamiko")
        }
    }

    private fun normalizeKey(raw: String?): String =
        raw.orEmpty().lowercase().replace("-", "").replace("_", "").replace(" ", "")

    suspend fun syncCatalogsFromCloud() {
        _cloudStatus.value = _cloudStatus.value.copy(isSyncing = true, lastError = null)
        val result = cloudRepository.syncFromCloud()
        _cloudStatus.value = result
        refreshCatalogsLocal()
    }

    suspend fun disableUsbDebuggingQuickFix(): ShellResult {
        val result = currentStrategy().disableUsbDebugging()
        refreshDiagnostics()
        return result
    }

    suspend fun disableAllModulesEmergency(): ShellResult {
        val result = currentStrategy().disableAllModules()
        refreshDiagnostics()
        return result
    }
}
