package io.rootease.core.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackupState(
    val busy: Boolean = false,
    val storages: List<String> = emptyList(),
    val selected: String? = null,
    val entries: List<BackupEntry> = emptyList(),
    val messageRu: String = "",
    val messageEn: String = ""
)

/** Живёт вместе с приложением: долгая копия не обрывается при переходе на другую вкладку. */
class BackupController(
    private val backup: FullBackup,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = _state.asStateFlow()

    fun refresh(storage: String? = _state.value.selected) = run {
        val storages = backup.removableStorages()
        val selected = storage?.takeIf { it in storages }
        _state.value = _state.value.copy(
            storages = storages,
            selected = selected,
            entries = backup.list(selected)
        )
    }

    fun create(name: String, parts: BackupParts) = run {
        val storage = _state.value.selected
        when (backup.create(storage, name, parts)) {
            CreateResult.SUCCESS -> message("Копия создана", "Backup created")
            CreateResult.NO_SPACE -> message("Не хватает свободного места", "Not enough free space")
            CreateResult.FAILED -> message("Не удалось создать копию", "Backup failed")
        }
        _state.value = _state.value.copy(entries = backup.list(storage))
    }

    fun verify(entry: BackupEntry) = run {
        if (backup.verify(entry)) message("Копия не повреждена", "Backup is intact")
        else message("Копия повреждена", "Backup is damaged")
    }

    fun restore(entry: BackupEntry, parts: BackupParts) = run {
        if (!backup.verify(entry)) {
            message("Копия повреждена, ничего не восстановлено", "Backup is damaged, nothing restored")
            return@run
        }
        val reports = listOfNotNull(
            if (parts.modules) backup.restoreModules(entry) else null,
            if (parts.files) backup.restoreFiles(entry) else null,
            if (parts.apps) backup.restoreApps(entry) else null
        )
        val done = reports.flatMap { it.done }.joinToString().ifEmpty { "—" }
        val failed = reports.flatMap { it.failed }.joinToString()
        val errorRu = if (failed.isEmpty()) "" else "\nОшибки: $failed"
        val errorEn = if (failed.isEmpty()) "" else "\nErrors: $failed"
        message("Восстановлено: $done$errorRu", "Restored: $done$errorEn")
    }

    private fun message(ru: String, en: String) {
        _state.value = _state.value.copy(messageRu = ru, messageEn = en)
    }

    private fun run(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, messageRu = "", messageEn = "")
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message("Ошибка: ${error.message}", "Error: ${error.message}")
            } finally {
                _state.value = _state.value.copy(busy = false)
            }
        }
    }
}
