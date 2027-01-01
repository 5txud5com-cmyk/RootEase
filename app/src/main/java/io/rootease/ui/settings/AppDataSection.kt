package io.rootease.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.core.backup.AppDataAction
import io.rootease.di.AppContainer

@Composable
fun AppDataSection(container: AppContainer, isRussian: Boolean) {
    val controller = container.appDataController
    val state by controller.state.collectAsStateWithLifecycle()
    val packageManager = LocalContext.current.packageManager
    var pending by remember { mutableStateOf<Pair<String, AppDataAction>?>(null) }

    fun tr(ru: String, en: String) = if (isRussian) ru else en

    fun label(packageName: String) = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    fun actionName(action: AppDataAction) = when (action) {
        AppDataAction.BACKUP -> tr("Сохранить", "Save")
        AppDataAction.RESTORE -> tr("Восстановить", "Restore")
        AppDataAction.UNDO -> tr("Вернуть как было", "Undo restore")
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Данные приложений", "App data"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr(
                "Копии лежат в защищённой папке и пропадут после сброса телефона. Банки и приложения с защищёнными ключами могут потребовать новый вход или перестать открывать копию. Начни с неважного приложения.",
                "Copies are kept in a root-only folder and are lost on factory reset. Banking apps and apps with protected keys may ask you to sign in again or reject the copy. Start with an unimportant app."
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        if (state.busy) {
            CircularProgressIndicator()
        } else {
            OutlinedButton(onClick = { controller.load() }) {
                Text(tr("Показать приложения", "Show apps"))
            }
        }
        state.lastAction?.let { action ->
            Text(
                actionName(action) + ": " +
                    if (state.lastSuccess) tr("готово", "done") else tr("не получилось", "failed")
            )
        }
        state.apps.forEach { app ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(label(app.packageName))
                    Row {
                        val actions = listOfNotNull(
                            AppDataAction.BACKUP,
                            AppDataAction.RESTORE.takeIf { app.hasBackup },
                            AppDataAction.UNDO.takeIf { app.hasUndo }
                        )
                        actions.forEach { action ->
                            TextButton(
                                enabled = !state.busy,
                                onClick = { pending = app.packageName to action }
                            ) { Text(actionName(action)) }
                        }
                    }
                }
            }
        }
    }

    pending?.let { (packageName, action) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(actionName(action) + ": " + label(packageName)) },
            text = {
                Text(
                    when (action) {
                        AppDataAction.BACKUP -> tr(
                            "Приложение будет остановлено. Прежняя копия заменится новой.",
                            "The app will be stopped. The previous copy will be replaced."
                        )
                        else -> tr(
                            "Приложение будет остановлено, а его текущие данные заменены.",
                            "The app will be stopped and its current data replaced."
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        controller.perform(packageName, action)
                    }
                ) { Text(actionName(action)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(tr("Отмена", "Cancel")) }
            }
        )
    }
}
