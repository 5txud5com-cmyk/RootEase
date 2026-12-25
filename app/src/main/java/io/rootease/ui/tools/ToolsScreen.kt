package io.rootease.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.core.model.CheckStatus
import io.rootease.di.AppContainer
import io.rootease.ui.components.StatusBadge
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

        // Play Integrity Card (полная интеграция с Worker будет детализирована на Шаге 5)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.tools_play_integrity),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(text = "BASIC", status = CheckStatus.INFO)
                        StatusBadge(text = "DEVICE", status = CheckStatus.INFO)
                        StatusBadge(text = "STRONG", status = CheckStatus.INFO)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isRussian) {
                            "Клиент PlayIntegrityClient и Cloudflare Worker (worker/src/index.ts) готовы к подключению Project Number на Шаге 5."
                        } else {
                            "PlayIntegrityClient and Cloudflare Worker (worker/src/index.ts) are wired and ready for your Project Number in Step 5."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onMessage(
                                if (isRussian) {
                                    "Укажите ваш Google Cloud Project Number и URL воркера в gradle.properties (Шаг 5)"
                                } else {
                                    "Configure your Google Cloud Project Number and Worker URL in gradle.properties (Step 5)"
                                }
                            )
                        }
                    ) {
                        Text(stringResource(R.string.tools_run_check))
                    }
                }
            }
        }

        // Cloud Bases Sync Card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.tools_cloud_sync),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Source: ${cloudStatus.sourceLabel}\nUpdated: ${cloudStatus.banksUpdatedAt}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    cloudStatus.lastError?.let { err ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (cloudStatus.isSyncing) {
                        CircularProgressIndicator()
                    } else {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    container.syncCatalogsFromCloud()
                                    onMessage(
                                        if (isRussian) "Базы проверены" else "Cloud catalogs checked"
                                    )
                                }
                            }
                        ) {
                            Text(stringResource(R.string.tools_cloud_sync))
                        }
                    }
                }
            }
        }

        // Shareable Readiness Report Preview
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.tools_share_report),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val reportText = snapshot?.let { s ->
                        buildString {
                            appendLine("RootEase Report")
                            appendLine("Device: ${s.device.manufacturer} ${s.device.model} (Android ${s.device.androidRelease})")
                            appendLine("Root: ${s.rootInfo.manager.displayName} ${s.rootInfo.versionName}")
                            appendLine("Zygisk: ${s.zygiskInfo.implementation.displayName}")
                            appendLine("USB Debugging: ${if (s.device.isAdbEnabled) "ON" else "OFF"}")
                            append("Modules: ${s.installedModules.size}")
                        }
                    } ?: "-"
                    Text(
                        text = reportText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
