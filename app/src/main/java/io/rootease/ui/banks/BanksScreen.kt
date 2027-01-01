package io.rootease.ui.banks

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.core.model.BankAppEntry
import io.rootease.core.model.CheckStatus
import io.rootease.di.AppContainer
import io.rootease.ui.components.StatusBadge
import kotlinx.coroutines.launch

@Composable
fun BanksScreen(
    container: AppContainer,
    isRussian: Boolean,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val catalogApps by container.banks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var pendingClear by remember { mutableStateOf<BankAppEntry?>(null) }

    val installedApps = remember(catalogApps) {
        catalogApps.filter { entry ->
            runCatching {
                context.packageManager.getPackageInfo(entry.packageName, 0)
                true
            }.getOrDefault(false)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.banks_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.banks_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (installedApps.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.banks_empty),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isRussian) {
                                "В базе ${catalogApps.size} приложений. Ни одно из них не найдено на этом устройстве."
                            } else {
                                "The catalog lists ${catalogApps.size} apps. None of them were found on this device."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(installedApps, key = { it.packageName }) { app ->
                BankItemCard(
                    entry = app,
                    isRussian = isRussian,
                    onClearData = { pendingClear = app }
                )
            }
        }
    }

    pendingClear?.let { app ->
        val name = app.name.resolve(isRussian)
        AlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { Text(stringResource(R.string.banks_clear_data)) },
            text = {
                Text(
                    if (isRussian) "Все данные «$name» будут удалены, потребуется войти заново. Продолжить?"
                    else "All data of $name will be erased and you will need to sign in again. Continue?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingClear = null
                        scope.launch {
                            val res = container.clearAppData(app.packageName)
                            onMessage(
                                if (res.isSuccess) {
                                    if (isRussian) "Данные $name очищены" else "$name data cleared"
                                } else {
                                    res.outputText.ifBlank { res.err.firstOrNull() ?: "pm clear failed" }
                                }
                            )
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun BankItemCard(
    entry: BankAppEntry,
    isRussian: Boolean,
    onClearData: () -> Unit
) {
    val status = when (entry.strictness) {
        "critical" -> CheckStatus.FAIL
        "high" -> CheckStatus.WARNING
        else -> CheckStatus.INFO
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name.resolve(isRussian),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = entry.packageName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(text = entry.strictness.uppercase(), status = status)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = entry.notes.resolve(isRussian),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(onClick = onClearData) {
                Text(stringResource(R.string.banks_clear_data))
            }
        }
    }
}
