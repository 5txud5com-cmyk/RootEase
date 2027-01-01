package io.rootease.ui.tools

import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isRussian) "Проверка Play Integrity пока не подключена в этой версии."
                        else "The Play Integrity check is not available in this version yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = snapshot != null,
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, reportText)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    ) {
                        Text(if (isRussian) "Поделиться" else "Share")
                    }
                }
            }
        }
    }
}
