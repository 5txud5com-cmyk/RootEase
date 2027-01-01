package io.rootease.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.rootease.core.recovery.Backup
import io.rootease.core.recovery.RestorePlan
import io.rootease.core.recovery.decodeBackup
import io.rootease.core.recovery.encodeBackup
import io.rootease.core.recovery.modulesForBackup
import io.rootease.core.recovery.planRestore
import io.rootease.di.AppContainer
import io.rootease.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RecoverySection(
    container: AppContainer,
    isRussian: Boolean,
    onHistoryEnabledRestored: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<Backup, RestorePlan>?>(null) }

    fun tr(ru: String, en: String) = if (isRussian) ru else en

    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        if (uri != null) scope.launch {
            val snapshot = container.refreshDiagnostics()
            if (snapshot == null) {
                status = tr("Нет Root-доступа, копия не сохранена", "No root access, backup not saved")
                return@launch
            }
            val text = encodeBackup(
                Backup(
                    theme = container.themePreferences.loadThemeMode().name,
                    historyEnabled = container.themePreferences.loadHistoryEnabled(),
                    modules = modulesForBackup(snapshot.installedModules)
                )
            )
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            status = if (saved) tr("Копия сохранена", "Backup saved")
            else tr("Не удалось сохранить файл", "Could not save the file")
        }
    }

    val open = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) scope.launch {
            val backup = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                        val buffer = CharArray(100_000)
                        var length = 0
                        while (length < buffer.size) {
                            val read = reader.read(buffer, length, buffer.size - length)
                            if (read < 0) break
                            length += read
                        }
                        decodeBackup(String(buffer, 0, length))
                    }
                }.getOrNull()
            }
            val snapshot = container.refreshDiagnostics()
            when {
                backup == null -> status = tr("Это не копия RootEase", "This is not a RootEase backup")
                snapshot == null -> status = tr("Нет Root-доступа", "No root access")
                else -> pending = backup to planRestore(backup, snapshot.installedModules)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Резервная копия", "Backup"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr(
                "Запоминает, какие модули включены, и настройки RootEase. Сами модули, приложения и разделы телефона не копируются.",
                "Remembers which modules are enabled and RootEase settings. Modules, apps and partitions are not copied."
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        Button(onClick = { save.launch("rootease-backup.txt") }) {
            Text(tr("Сохранить копию", "Save backup"))
        }
        OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }) {
            Text(tr("Восстановить из копии", "Restore from backup"))
        }
        if (status.isNotEmpty()) Text(status)
    }

    pending?.let { (backup, plan) ->
        val lines = plan.changes.map {
            (if (it.enable) tr("Включить: ", "Enable: ") else tr("Отключить: ", "Disable: ")) + it.id
        } + plan.missing.map { tr("Не установлен: ", "Not installed: ") + it }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr("Восстановить?", "Restore?")) },
            text = {
                Text(
                    if (lines.isEmpty()) tr("Модули уже в нужном состоянии. Будут восстановлены настройки.", "Modules already match. Settings will be restored.")
                    else lines.joinToString("\n")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        scope.launch {
                            val failed = container.restoreModules(plan)
                            if (failed == null) {
                                status = tr("Нет Root-доступа", "No root access")
                                return@launch
                            }
                            val preferences = container.themePreferences
                            runCatching { ThemeMode.valueOf(backup.theme) }
                                .onSuccess { preferences.saveThemeMode(it) }
                            preferences.saveHistoryEnabled(backup.historyEnabled)
                            onHistoryEnabledRestored(backup.historyEnabled)
                            status = if (failed.isEmpty()) {
                                tr("Готово. Перезагрузи телефон; тема сменится после перезапуска приложения.",
                                    "Done. Reboot the phone; the theme changes after restarting the app.")
                            } else {
                                tr("Не удалось переключить: ", "Could not change: ") + failed.joinToString()
                            }
                        }
                    }
                ) { Text(tr("Восстановить", "Restore")) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}
