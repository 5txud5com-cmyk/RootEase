package io.rootease.ui.tools

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.di.AppContainer
import kotlinx.coroutines.launch

@Composable
fun ToolsScreen(
    container: AppContainer,
    isRussian: Boolean,
    onMessage: (String) -> Unit
) {
    val cloudStatus by container.cloudStatus.collectAsStateWithLifecycle()
    val snapshot by container.diagnostics.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun tr(ru: String, en: String) = if (isRussian) ru else en

    val report = snapshot?.let { s ->
        listOf(
            tr("Телефон", "Phone") + ": ${s.device.manufacturer} ${s.device.model}",
            "Android: ${s.device.androidRelease}",
            tr("Root-приложение", "Root app") + ": " +
                "${s.rootInfo.manager.displayName} ${s.rootInfo.versionName}".trim(),
            "Zygisk: " + if (s.zygiskInfo.isActive) s.zygiskInfo.implementation.displayName
                else tr("не работает", "not active"),
            tr("Отладка по USB", "USB debugging") + ": " +
                if (s.device.isAdbEnabled) tr("включена", "on") else tr("выключена", "off"),
            tr("Установлено модулей", "Installed modules") + ": ${s.installedModules.size}"
        ).joinToString("\n")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.tools_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.tools_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            ToolCard(
                title = stringResource(R.string.tools_share_report),
                description = tr(
                    "Краткие сведения о телефоне. Пригодится, когда просишь помощи в чате или на форуме. Перед отправкой прочитай, что в нём написано.",
                    "A short summary of your phone, useful when asking for help. Read it before sending."
                )
            ) {
                Text(report ?: tr("Сведения ещё не собраны", "No data yet"))
                Button(
                    enabled = report != null,
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, report)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                ) { Text(tr("Отправить отчёт", "Send report")) }
            }
        }

        item {
            ToolCard(
                title = stringResource(R.string.tools_cloud_sync),
                description = tr(
                    "RootEase хранит список банковских приложений и модулей. Кнопка скачает свежий список из интернета. Ничего в телефоне она не устанавливает и не меняет.",
                    "RootEase keeps a list of banking apps and modules. This downloads the latest list. It does not install or change anything on your phone."
                )
            ) {
                Text(tr("Дата списка", "List date") + ": ${cloudStatus.banksUpdatedAt}")
                if (cloudStatus.lastError != null) {
                    Text(
                        text = tr(
                            "Не получилось обновить. Проверь интернет и попробуй ещё раз.",
                            "Update failed. Check your internet connection and try again."
                        ),
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (cloudStatus.isSyncing) {
                    CircularProgressIndicator()
                } else {
                    Button(
                        onClick = {
                            scope.launch {
                                container.syncCatalogsFromCloud()
                                onMessage(
                                    if (container.cloudStatus.value.lastError == null) {
                                        tr("Список обновлён", "List updated")
                                    } else {
                                        tr("Не удалось обновить список", "Could not update the list")
                                    }
                                )
                            }
                        }
                    ) { Text(tr("Обновить список", "Update list")) }
                }
            }
        }

        item {
            RecoveryInfoCard(isRussian = isRussian, onMessage = onMessage)
        }

        item {
            ToolCard(
                title = stringResource(R.string.tools_play_integrity),
                description = tr(
                    "Это проверка Google, по которой некоторые приложения решают, доверять ли телефону. В этой версии она пока не работает.",
                    "A Google check some apps use to decide whether to trust a phone. It does not work in this version yet."
                )
            ) {}
        }
    }
}

@Composable
private fun ToolCard(
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            content()
        }
    }
}
