package io.rootease.ui.settings

import io.rootease.ui.components.statusLabel
import io.rootease.ui.components.OnboardingDialog
import io.rootease.core.diagnostics.compareChecks
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import java.text.DateFormat
import java.util.Date
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.rootease.di.AppContainer

@Composable
fun SettingsScreen(
    container: AppContainer,
    isRussian: Boolean
) {
    var historyEnabled by remember {
        mutableStateOf(container.themePreferences.loadHistoryEnabled())
    }
    var showClearDialog by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var historyCount by remember {
        mutableStateOf(container.diagnosticsHistoryStore.load().size)
    }
    var historyEntries by remember {
        mutableStateOf(container.diagnosticsHistoryStore.load())
    }
    var expandedEntries by remember { mutableStateOf(setOf<String>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = if (isRussian) "Настройки RootEase" else "RootEase settings",
            style = MaterialTheme.typography.headlineSmall
        )

        HorizontalDivider()

        OutlinedButton(onClick = { showGuide = true }) {
            Text(if (isRussian) "Обучение для новичков" else "Beginner guide")
        }

        RecoverySection(
            container = container,
            isRussian = isRussian,
            onHistoryEnabledRestored = { historyEnabled = it }
        )

        HorizontalDivider()

        FullBackupSection(container = container, isRussian = isRussian)

        HorizontalDivider()

        AppDataSection(container = container, isRussian = isRussian)

        HorizontalDivider()

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isRussian) "История диагностики" else "Diagnostic history",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (isRussian) {
                            "Сохранять результаты каждой успешной проверки"
                        } else {
                            "Save the results of every successful check"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Switch(
                    checked = historyEnabled,
                    onCheckedChange = { enabled ->
                        historyEnabled = enabled
                        container.themePreferences.saveHistoryEnabled(enabled)
                    }
                )
            }

            Text(
                text = if (isRussian) {
                    "Сохранено записей: $historyCount из 100"
                } else {
                    "Saved entries: $historyCount of 100"
                },
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(4.dp))

            OutlinedButton(
                onClick = { showClearDialog = true },
                enabled = historyCount > 0
            ) {
                Text(if (isRussian) "Очистить историю" else "Clear history")
            }
        }

        if (historyEntries.isEmpty()) {
            Text(
                text = if (isRussian) "Сохранённых проверок пока нет" else "No saved checks yet",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (historyEntries.size >= 2) {
            HorizontalDivider()
            Text(
                text = if (isRussian) "Изменения с прошлой проверки" else "Changes since the previous check",
                style = MaterialTheme.typography.titleMedium
            )
            val changes = compareChecks(historyEntries[1].results, historyEntries[0].results)
            if (changes.isEmpty()) {
                Text(if (isRussian) "Статусы не изменились" else "No status changes")
            } else {
                changes.forEach { change ->
                    Text("${change.title}: ${statusLabel(change.before, isRussian)} → ${statusLabel(change.after, isRussian)}")
                }
            }
        }

        if (historyEntries.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = if (isRussian) "Предыдущие проверки" else "Previous checks",
                style = MaterialTheme.typography.titleMedium
            )

            historyEntries.forEach { entry ->
                val expanded = entry.id in expandedEntries
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedEntries =
                                if (expanded) expandedEntries - entry.id
                                else expandedEntries + entry.id
                        }
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = (if (expanded) "▼ " else "▶ ") +
                            DateFormat.getDateTimeInstance().format(Date(entry.checkedAt)),
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (expanded) {
                        entry.results.forEach { result ->
                            Text(
                                text = "${result.status.name}: ${result.title}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = result.detail,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (showGuide) {
        OnboardingDialog(isRussian = isRussian, onFinish = { showGuide = false })
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = {
                Text(if (isRussian) "Очистить историю?" else "Clear history?")
            },
            text = {
                Text(
                    if (isRussian) {
                        "Все сохранённые результаты диагностики будут удалены."
                    } else {
                        "All saved diagnostic results will be deleted."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        container.diagnosticsHistoryStore.clear()
                        historyCount = 0
                        historyEntries = emptyList()
                        expandedEntries = emptySet()
                        showClearDialog = false
                    }
                ) {
                    Text(if (isRussian) "Очистить" else "Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(if (isRussian) "Отмена" else "Cancel")
                }
            }
        )
    }
}
