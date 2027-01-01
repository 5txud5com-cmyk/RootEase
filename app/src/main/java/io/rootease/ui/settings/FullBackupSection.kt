package io.rootease.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.core.backup.BackupEntry
import io.rootease.core.backup.BackupParts
import io.rootease.di.AppContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FullBackupSection(container: AppContainer, isRussian: Boolean) {
    val controller = container.backupController
    val state by controller.state.collectAsStateWithLifecycle()
    var modules by remember { mutableStateOf(true) }
    var files by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<BackupEntry?>(null) }

    fun tr(ru: String, en: String) = if (isRussian) ru else en

    fun describe(parts: BackupParts) = listOfNotNull(
        if (parts.modules) tr("модули", "modules") else null,
        if (parts.files) tr("фото и файлы", "photos and files") else null,
        if (parts.apps) tr("приложения", "apps") else null
    ).joinToString()

    LaunchedEffect(Unit) { controller.refresh() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Полная копия", "Full backup"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr(
                "Нужен Root. Копия не зашифрована: любой, у кого есть к ней доступ, увидит файлы. Данные приложений (переписки, входы в аккаунты) не копируются. Не закрывай приложение, пока идёт копирование.",
                "Needs root. The backup is not encrypted: anyone with access to it can see the files. App data (chats, logins) is not copied. Keep the app open while copying."
            ),
            style = MaterialTheme.typography.bodyMedium
        )

        Check(tr("Root-модули", "Root modules"), modules) { modules = it }
        Check(tr("Фото, видео, документы, музыка", "Photos, videos, documents, music"), files) { files = it }
        Check(tr("Установщики приложений (APK)", "App installers (APK)"), apps) { apps = it }

        Text(tr("Куда сохранить:", "Save to:"))
        (listOf<String?>(null) + state.storages).forEach { storage ->
            val label = storage?.let { tr("SD / USB: ", "SD / USB: ") + it }
                ?: tr("Внутренняя память", "Internal storage")
            OutlinedButton(enabled = !state.busy, onClick = { controller.refresh(storage) }) {
                Text(if (storage == state.selected) "✓ $label" else label)
            }
        }

        if (state.busy) {
            CircularProgressIndicator()
        } else {
            Button(
                enabled = modules || files || apps,
                onClick = {
                    val name = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    controller.create(name, BackupParts(modules, files, apps))
                }
            ) { Text(tr("Создать копию", "Create backup")) }
        }

        val message = if (isRussian) state.messageRu else state.messageEn
        if (message.isNotEmpty()) Text(message)

        if (state.entries.isEmpty()) Text(tr("Здесь пока нет копий", "No backups here yet"))
        state.entries.forEach { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    val n = entry.name
                    Text("${n.substring(6, 8)}.${n.substring(4, 6)}.${n.substring(0, 4)} ${n.substring(9, 11)}:${n.substring(11, 13)}")
                    Text("${entry.sizeKb / 1024} MB · ${describe(entry.parts)}")
                    Row {
                        TextButton(enabled = !state.busy, onClick = { controller.verify(entry) }) {
                            Text(tr("Проверить", "Verify"))
                        }
                        TextButton(enabled = !state.busy, onClick = { pending = entry }) {
                            Text(tr("Восстановить", "Restore"))
                        }
                    }
                }
            }
        }
    }

    pending?.let { entry ->
        var restoreModules by remember(entry) { mutableStateOf(entry.parts.modules) }
        var restoreFiles by remember(entry) { mutableStateOf(entry.parts.files) }
        var restoreApps by remember(entry) { mutableStateOf(entry.parts.apps) }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr("Что восстановить?", "What to restore?")) },
            text = {
                Column {
                    if (entry.parts.modules) {
                        Check(tr("Отсутствующие модули (будут выключены)", "Missing modules (will be disabled)"), restoreModules) { restoreModules = it }
                    }
                    if (entry.parts.files) {
                        Check(tr("Файлы в папку RootEase/restored", "Files into RootEase/restored"), restoreFiles) { restoreFiles = it }
                    }
                    if (entry.parts.apps) {
                        Check(tr("Отсутствующие приложения", "Missing apps"), restoreApps) { restoreApps = it }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = restoreModules || restoreFiles || restoreApps,
                    onClick = {
                        pending = null
                        controller.restore(entry, BackupParts(restoreModules, restoreFiles, restoreApps))
                    }
                ) { Text(tr("Восстановить", "Restore")) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}

@Composable
private fun Check(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}
