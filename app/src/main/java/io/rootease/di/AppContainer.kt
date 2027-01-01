package io.rootease.di

import io.rootease.core.backup.AppData
import io.rootease.core.backup.AppDataController
import io.rootease.core.backup.BackupController
import io.rootease.core.backup.FullBackup
import io.rootease.core.recovery.RestorePlan
import io.rootease.core.recovery.applyRestore
import android.content.Context
import android.util.Log
import io.rootease.core.data.BundledPluginZip
import io.rootease.core.data.CloudRepository
import io.rootease.core.data.DiagnosticsHistoryStore
import io.rootease.R
import io.rootease.core.diagnostics.buildReadinessChecklist
import io.rootease.core.data.ThemePreferences
import io.rootease.core.integrity.PlayIntegrityClient
import io.rootease.core.model.BankAppEntry
import io.rootease.core.model.CloudSyncStatus
import io.rootease.core.model.PluginModuleEntry
import io.rootease.core.plugins.PluginCatalogItem
import io.rootease.core.plugins.PluginInstallManager
import io.rootease.core.plugins.PluginSource
import io.rootease.core.root.DenylistToggleResult
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.InstalledModule
import io.rootease.core.root.LibSuShellExecutor
import io.rootease.core.root.RootDetector
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.RebootTarget
import io.rootease.core.root.RootShellExecutor
import io.rootease.core.root.RootStrategy
import io.rootease.core.root.ShellResult
import io.rootease.core.root.toggleEnforceDenylist
import kotlinx.coroutines.CancellationException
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
enum class RootAuthorizationState {
    CHECKING,
    GRANTED,
    DENIED
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val shell: RootShellExecutor = LibSuShellExecutor()
    val rootDetector: RootDetector = RootDetector(appContext, shell)
    val cloudRepository: CloudRepository = CloudRepository(appContext)
    val playIntegrityClient: PlayIntegrityClient = PlayIntegrityClient(appContext)
    val pluginInstallManager: PluginInstallManager = PluginInstallManager(appContext, shell)
    val themePreferences: ThemePreferences = ThemePreferences(appContext)
    val diagnosticsHistoryStore = DiagnosticsHistoryStore(appContext)
    val backupController by lazy { BackupController(FullBackup(shell), scope) }
    val appDataController by lazy { AppDataController(AppData(shell), scope) }

    private val _rootAuthorizationState =
        MutableStateFlow(RootAuthorizationState.CHECKING)
    val rootAuthorizationState: StateFlow<RootAuthorizationState> =
        _rootAuthorizationState.asStateFlow()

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
            var granted = false
            try {
                _rootAuthorizationState.value = RootAuthorizationState.CHECKING

                granted = shell.requestRootAccess()

                runStartupStep("catalog loading") {
                    refreshCatalogsLocal()
                }

                if (granted) {
                    runStartupStep("initial diagnostics") {
                        refreshDiagnostics()
                    }
                    granted = granted && shell.isRootAvailable()
                } else {
                    _diagnostics.value = null
                }
            } catch (cancelled: CancellationException) {
                granted = false
                throw cancelled
            } catch (error: Throwable) {
                granted = false
                Log.e(TAG, "Root startup failed", error)
            } finally {
                _rootAuthorizationState.value =
                    if (granted) RootAuthorizationState.GRANTED
                    else RootAuthorizationState.DENIED
            }
        }
    }

    suspend fun retryRootAuthorization(): Boolean {
        _rootAuthorizationState.value = RootAuthorizationState.CHECKING
        var granted = false

        try {
            granted = shell.retryRootAccess()

            if (granted) {
                runStartupStep("diagnostics after authorization retry") {
                    refreshDiagnostics()
                }
                granted = granted && shell.isRootAvailable()
            } else {
                _diagnostics.value = null
            }
        } catch (cancelled: CancellationException) {
            granted = false
            throw cancelled
        } catch (error: Throwable) {
            granted = false
            Log.e(TAG, "Root authorization retry failed", error)
            _diagnostics.value = null
        } finally {
            _rootAuthorizationState.value =
                if (granted) RootAuthorizationState.GRANTED
                else RootAuthorizationState.DENIED
        }

        return granted
    }

    fun recheckRootAuthorizationAsync() {
        scope.launch {
            if (_rootAuthorizationState.value == RootAuthorizationState.CHECKING) {
                return@launch
            }

            val wasGranted =
                _rootAuthorizationState.value == RootAuthorizationState.GRANTED

            val granted = shell.isRootAvailable()

            _rootAuthorizationState.value =
                if (granted) RootAuthorizationState.GRANTED
                else RootAuthorizationState.DENIED

            if (!granted) {
                _diagnostics.value = null
            } else if (!wasGranted) {
                runStartupStep("diagnostics after root authorization change") {
                    refreshDiagnostics()
                }
            }
        }
    }

    suspend fun verifyRootAuthorizationForInstall(): Boolean {
        if (_rootAuthorizationState.value == RootAuthorizationState.CHECKING) {
            return false
        }

        if (!shell.isRootAvailable()) {
            _rootAuthorizationState.value = RootAuthorizationState.DENIED
            _diagnostics.value = null
            return false
        }

        val snapshot = refreshDiagnostics() ?: return false

        if (!snapshot.rootInfo.isRootGranted || !shell.isRootAvailable()) {
            _rootAuthorizationState.value = RootAuthorizationState.DENIED
            _diagnostics.value = null
            return false
        }

        return snapshot.rootInfo.manager != RootManagerType.UNKNOWN
    }

    suspend fun refreshDiagnostics(): DiagnosticsSnapshot? {
        if (!shell.isRootAvailable()) {
            _rootAuthorizationState.value = RootAuthorizationState.DENIED
            _diagnostics.value = null
            return null
        }

        return try {
            val snapshot = rootDetector.runFullDiagnostics()

            if (!shell.isRootAvailable()) {
                _rootAuthorizationState.value = RootAuthorizationState.DENIED
                _diagnostics.value = null
                return null
            }

            _rootAuthorizationState.value = RootAuthorizationState.GRANTED
            _diagnostics.value = snapshot

            val isRussian =
                appContext.resources.configuration.locales[0].language == "ru"
            val checklist = buildReadinessChecklist(
                data = snapshot,
                isRussian = isRussian,
                adbOffLabel = appContext.getString(R.string.diag_adb_off)
            )
            if (themePreferences.loadHistoryEnabled()) {
                diagnosticsHistoryStore.save(checklist)
            }

            snapshot
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val stillRoot = try {
                shell.isRootAvailable()
            } catch (_: Throwable) {
                false
            }

            _rootAuthorizationState.value =
                if (stillRoot) RootAuthorizationState.GRANTED
                else RootAuthorizationState.DENIED

            _diagnostics.value = null
            Log.e(TAG, "Root diagnostics failed", error)
            null
        }
    }

    private suspend fun runStartupStep(
        name: String,
        action: suspend () -> Unit
    ) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Log.e(TAG, "Startup step failed: $name", error)
        }
    }

    private companion object {
        const val TAG = "RootEaseStartup"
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
        val mapping = mapOf(
            "Zygisk-Next.zip" to "zygisk_next",
            "Shamiko.zip" to "shamiko",
            "PlayIntegrityFix.zip" to "play_integrity_fix",
            "TrickyStore.zip" to "tricky_store",
            "LSPosed.zip" to "lsposed_jingmatrix",
            "AdBlockHosts.zip" to "systemless_hosts",
            "CloudflareDNS.zip" to "cloudflare_dns"
        )

        val catalogById = catalog.associateBy { it.id }
        val items = mutableListOf<PluginCatalogItem>()
        val matchedCatalogIds = mutableSetOf<String>()

        for (zip in bundled) {
            val mappedId = mapping[zip.fileName] ?: continue
            val meta = catalogById[mappedId] ?: continue

            matchedCatalogIds += mappedId

            val installedMatch = findInstalledMatch(
                mappedId,
                meta.name,
                installed
            )

            items += PluginCatalogItem(
                key = "asset:${zip.fileName}",
                moduleId = mappedId,
                name = meta.name,
                version = zip.version ?: installedMatch?.version.orEmpty(),
                author = meta.author,
                category = meta.category,
                descriptionRu = meta.summary.ru,
                descriptionEn = meta.summary.en,
                installTipRu = meta.installTip.ru,
                installTipEn = meta.installTip.en,
                source = PluginSource.BundledAsset(
                    assetFileName = zip.fileName,
                    sizeBytes = zip.sizeBytes,
                    detectedModulePropId = zip.moduleId?.takeIf { it.isNotBlank() } ?: when (zip.fileName) {
                        "Zygisk-Next.zip" -> "zygisksu"
                        "Shamiko.zip" -> "zygisk_shamiko"
                        "PlayIntegrityFix.zip" -> "playintegrityfix"
                        "TrickyStore.zip" -> "tricky_store"
                        "LSPosed.zip" -> "zygisk_lsposed"
                        "AdBlockHosts.zip" -> "systemless-hosts"
                        "CloudflareDNS.zip" -> "CloudflareDNS4Magisk"
                        else -> null
                    }
                ),
                installedVersion = installedMatch?.version,
                isInstalled = installedMatch != null,
                isDisabled = installedMatch != null && !installedMatch.isEnabled
            )
        }

        for (entry in catalog) {
            if (entry.id in matchedCatalogIds) continue

            val installedMatch = findInstalledMatch(
                entry.id,
                entry.name,
                installed
            )

            val source = if (!entry.downloadUrl.isNullOrBlank()) {
                PluginSource.RemoteUrl(entry.downloadUrl)
            } else {
                PluginSource.InfoOnly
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
                (targetId == "zygiskshamiko" && modId == "shamiko") ||
                (targetId == "lsposedjingmatrix" && modId == "zygisklsposed") ||
                (targetId == "zygisklsposed" && modId == "lsposedjingmatrix")
        }
    }

    private fun normalizeKey(raw: String?): String =
        raw.orEmpty().lowercase().replace("-", "").replace("_", "").replace(" ", "")

    suspend fun syncCatalogsFromCloud() {
        _cloudStatus.value = _cloudStatus.value.copy(isSyncing = true, lastError = null)
        val result = cloudRepository.syncFromCloud()
        _cloudStatus.value = result
        refreshCatalogsLocal()
        _cloudStatus.value = _cloudStatus.value.copy(lastError = result.lastError)
    }

    private suspend fun rootAccessError(): ShellResult? {
        val snapshot = refreshDiagnostics()

        if (snapshot == null) {
            return ShellResult(
                code = -1,
                out = emptyList(),
                err = listOf("Root access is unavailable.")
            )
        }

        if (snapshot.rootInfo.manager == RootManagerType.UNKNOWN) {
            return ShellResult(
                code = -1,
                out = emptyList(),
                err = listOf("Root manager could not be identified.")
            )
        }

        return null
    }

    suspend fun reboot(target: RebootTarget): ShellResult {
        rootAccessError()?.let { return it }
        return currentStrategy().reboot(target)
    }

    /** Добавляет приложение в DenyList. Только для Magisk. */
    suspend fun hideFromRoot(packageName: String): ShellResult {
        rootAccessError()?.let { return it }
        val snapshot = diagnostics.value
        if (snapshot == null || snapshot.rootInfo.manager != RootManagerType.MAGISK) {
            return ShellResult(-1, emptyList(), listOf("Magisk only"))
        }
        val result = RootStrategy(shell, snapshot.rootInfo.manager)
            .hideApps(listOf(packageName), snapshot.zygiskInfo)
        refreshDiagnostics()
        return result
    }

    suspend fun clearAppData(packageName: String): ShellResult {
        rootAccessError()?.let { return it }

        if (!Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$").matches(packageName)) {
            return ShellResult(
                code = -1,
                out = emptyList(),
                err = listOf("Invalid application package name.")
            )
        }

        return currentStrategy().clearAppData(packageName)
    }

    suspend fun disableUsbDebuggingQuickFix(): ShellResult {
        rootAccessError()?.let { return it }
        val result = currentStrategy().disableUsbDebugging()
        refreshDiagnostics()
        return result
    }

    suspend fun setEnforceDenylist(enabled: Boolean): DenylistToggleResult =
        toggleEnforceDenylist(
            enabled = enabled,
            refresh = ::refreshDiagnostics,
            strategyFor = { RootStrategy(shell, it) }
        )

    /** null, если нет Root; иначе список модулей, которые переключить не удалось. */
    suspend fun restoreModules(plan: RestorePlan): List<String>? {
        if (rootAccessError() != null) return null
        val failed = applyRestore(plan, shell)
        refreshDiagnostics()
        return failed
    }

    suspend fun disableAllModulesEmergency(): ShellResult {
        rootAccessError()?.let { return it }
        val result = currentStrategy().disableAllModules()
        refreshDiagnostics()
        return result
    }
}
