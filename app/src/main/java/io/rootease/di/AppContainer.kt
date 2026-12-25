package io.rootease.di

import android.content.Context
import io.rootease.core.data.CloudRepository
import io.rootease.core.integrity.PlayIntegrityClient
import io.rootease.core.model.BankAppEntry
import io.rootease.core.model.CloudSyncStatus
import io.rootease.core.model.PluginModuleEntry
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.LibSuShellExecutor
import io.rootease.core.root.RootDetector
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
 * Лёгкий DI-контейнер уровня приложения (без магии рефлексии, легко расширять и тестировать).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val shell: RootShellExecutor = LibSuShellExecutor()
    val rootDetector: RootDetector = RootDetector(appContext, shell)
    val cloudRepository: CloudRepository = CloudRepository(appContext)
    val playIntegrityClient: PlayIntegrityClient = PlayIntegrityClient(appContext)

    private val _diagnostics = MutableStateFlow<DiagnosticsSnapshot?>(null)
    val diagnostics: StateFlow<DiagnosticsSnapshot?> = _diagnostics.asStateFlow()

    private val _banks = MutableStateFlow<List<BankAppEntry>>(emptyList())
    val banks: StateFlow<List<BankAppEntry>> = _banks.asStateFlow()

    private val _plugins = MutableStateFlow<List<PluginModuleEntry>>(emptyList())
    val plugins: StateFlow<List<PluginModuleEntry>> = _plugins.asStateFlow()

    private val _cloudStatus = MutableStateFlow(
        CloudSyncStatus(
            banksUpdatedAt = "-",
            pluginsUpdatedAt = "-",
            sourceLabel = "bundled"
        )
    )
    val cloudStatus: StateFlow<CloudSyncStatus> = _cloudStatus.asStateFlow()

    fun currentStrategy(): RootStrategy {
        val manager = _diagnostics.value?.rootInfo?.manager ?: io.rootease.core.root.RootManagerType.UNKNOWN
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
        _banks.value = banksCatalog.apps
        _plugins.value = pluginsCatalog.modules
        _cloudStatus.value = CloudSyncStatus(
            banksUpdatedAt = banksCatalog.updatedAt,
            pluginsUpdatedAt = pluginsCatalog.updatedAt,
            sourceLabel = "$banksSrc/$pluginsSrc"
        )
    }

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
