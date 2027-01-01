package io.rootease.core.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AppDataAction { BACKUP, RESTORE, UNDO }

data class AppDataState(
    val busy: Boolean = false,
    val apps: List<AppDataEntry> = emptyList(),
    val lastAction: AppDataAction? = null,
    val lastSuccess: Boolean = false
)

class AppDataController(
    private val appData: AppData,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(AppDataState())
    val state: StateFlow<AppDataState> = _state.asStateFlow()

    fun load() = launchExclusive { }

    fun perform(packageName: String, action: AppDataAction) = launchExclusive {
        val success = when (action) {
            AppDataAction.BACKUP -> appData.backup(packageName)
            AppDataAction.RESTORE -> appData.restore(packageName)
            AppDataAction.UNDO -> appData.undo(packageName)
        }
        _state.value = _state.value.copy(lastAction = action, lastSuccess = success)
    }

    private fun launchExclusive(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, lastAction = null)
        scope.launch {
            try {
                block()
                _state.value = _state.value.copy(apps = appData.list())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = _state.value.copy(lastSuccess = false)
            } finally {
                _state.value = _state.value.copy(busy = false)
            }
        }
    }
}
