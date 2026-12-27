package io.rootease.ui.plugins

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.rootease.core.plugins.CompatibilityResult
import io.rootease.core.plugins.InstallProgressState
import io.rootease.core.plugins.PluginCatalogItem
import io.rootease.core.plugins.PluginCompatibilityChecker
import io.rootease.core.plugins.PluginMetadataRule
import io.rootease.core.root.RebootTarget
import io.rootease.core.root.RootManagerType
import io.rootease.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PluginsViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val checker = PluginCompatibilityChecker()

    private val _selectedPlugin = MutableStateFlow<PluginCatalogItem?>(null)
    val selectedPlugin: StateFlow<PluginCatalogItem?> = _selectedPlugin.asStateFlow()

    private val _installState = MutableStateFlow<InstallProgressState>(InstallProgressState.Idle)
    val installState: StateFlow<InstallProgressState> = _installState.asStateFlow()

    private val _isInstalling = MutableStateFlow(false)
    val isInstalling: StateFlow<Boolean> = _isInstalling.asStateFlow()

    private var installJob: Job? = null

    fun evaluateCompatibility(item: PluginCatalogItem, isRussian: Boolean): CompatibilityResult {
        val normTarget = normalizeId(item.moduleId)
        val catalogMeta = container.plugins.value.firstOrNull { entry ->
            normalizeId(entry.id) == normTarget
        } ?: container.plugins.value.firstOrNull { entry ->
            (normTarget == "zygisksu" && normalizeId(entry.id) == "zygisknext") ||
                (normTarget == "zygiskshamiko" && normalizeId(entry.id) == "shamiko") ||
                entry.incompatibleWith.any { normalizeId(it) == normTarget }
        }
        val rule = catalogMeta?.let {
            PluginMetadataRule(
                supportedRoots = it.supportedRoots,
                requiresZygisk = it.requiresZygisk,
                providesZygisk = it.providesZygisk,
                incompatibleWith = it.incompatibleWith,
                supportedAbis = it.supportedAbis,
                minAndroidSdk = it.minAndroidSdk
            )
        } ?: PluginMetadataRule(
            providesZygisk = item.moduleId.contains("zygisk", ignoreCase = true) ||
                item.name.contains("zygisk", ignoreCase = true)
        )

        return checker.check(
            item = item,
            snapshot = container.diagnostics.value,
            meta = rule,
            isRussian = isRussian
        )
    }

    fun openInstallSheet(item: PluginCatalogItem) {
        _selectedPlugin.value = item
        _installState.value = InstallProgressState.Idle
    }

    fun dismissInstallSheet() {
        if (_isInstalling.value) {
            installJob?.cancel()
            installJob = null
            _isInstalling.value = false
        }
        _selectedPlugin.value = null
        _installState.value = InstallProgressState.Idle
    }

    fun startInstall(item: PluginCatalogItem, isRussian: Boolean, warningsAcknowledged: Boolean) {
        if (_isInstalling.value) return

        installJob?.cancel()
        installJob = viewModelScope.launch {
            _isInstalling.value = true
            try {
                if (!container.verifyRootAuthorizationForInstall()) {
                    _installState.value = InstallProgressState.Finished(
                        moduleName = item.name,
                        success = false,
                        logLines = emptyList(),
                        errorMessage = if (isRussian)
                            "Root-доступ отсутствует или отозван. Повторите авторизацию."
                        else
                            "Root access is missing or revoked. Please authorize again."
                    )
                    return@launch
                }

                val compatibility = evaluateCompatibility(item, isRussian)

                if (compatibility.isBlocked) {
                    _installState.value = InstallProgressState.Finished(
                        moduleName = item.name,
                        success = false,
                        logLines = emptyList(),
                        errorMessage = compatibility.reasons.joinToString("\n")
                    )
                    return@launch
                }

                if (compatibility.hasWarnings && !warningsAcknowledged) {
                    _installState.value = InstallProgressState.Finished(
                        moduleName = item.name,
                        success = false,
                        logLines = emptyList(),
                        errorMessage = if (isRussian)
                            "Перед установкой необходимо подтвердить предупреждения о совместимости."
                        else
                            "You must acknowledge compatibility warnings before installation."
                    )
                    return@launch
                }

                val rootManager =
                    container.diagnostics.value?.rootInfo?.manager
                        ?: RootManagerType.UNKNOWN

                if (rootManager == RootManagerType.UNKNOWN) {
                    _installState.value = InstallProgressState.Finished(
                        moduleName = item.name,
                        success = false,
                        logLines = emptyList(),
                        errorMessage = if (isRussian)
                            "Не удалось определить root-менеджер. Проверьте Root-доступ."
                        else
                            "Could not detect the root manager. Check root access."
                    )
                    return@launch
                }

                container.pluginInstallManager.installPlugin(
                    item = item,
                    rootManager = rootManager,
                    isRussian = isRussian,
                    onProgress = { state ->
                        _installState.value = state
                    }
                )
                container.refreshDiagnostics()
            } catch (_: CancellationException) {
                _installState.value = InstallProgressState.Finished(
                    moduleName = item.name,
                    success = false,
                    logLines = emptyList(),
                    errorMessage = if (isRussian)
                        "Установка отменена пользователем."
                    else
                        "Installation cancelled."
                )
            } catch (err: Throwable) {
                _installState.value = InstallProgressState.Finished(
                    moduleName = item.name,
                    success = false,
                    logLines = emptyList(),
                    errorMessage = err.message ?: if (isRussian)
                        "Неизвестная ошибка установки."
                    else
                        "Unknown installation error."
                )
            } finally {
                _isInstalling.value = false
            }
        }
    }

    fun rebootAfterInstall(onError: (String) -> Unit, isRussian: Boolean) {
        viewModelScope.launch {
            val res = container.reboot(RebootTarget.SYSTEM)
            if (!res.isSuccess) {
                onError(
                    if (isRussian) "Не удалось перезагрузить устройство (проверьте Root)."
                    else "Failed to reboot device (verify Root access)."
                )
            }
        }
    }

    private fun normalizeId(raw: String): String =
        raw.lowercase().replace("-", "").replace("_", "").replace(" ", "")

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PluginsViewModel(container) as T
        }
    }
}
