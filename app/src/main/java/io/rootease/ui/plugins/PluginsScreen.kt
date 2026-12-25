package io.rootease.ui.plugins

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.core.model.CheckStatus
import io.rootease.di.AppContainer
import io.rootease.ui.components.StatusBadge
import io.rootease.ui.theme.StatusFail
import kotlinx.coroutines.launch

@Composable
fun PluginsScreen(
    container: AppContainer,
    isRussian: Boolean,
    onMessage: (String) -> Unit
) {
    val modules by container.plugins.collectAsStateWithLifecycle()
    val snapshot by container.diagnostics.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirmEmergencyDisable by remember { mutableStateOf(false) }

    val activeRoot = snapshot?.rootInfo?.manager?.name
    val installedIds = snapshot?.installedModules?.map { it.id }?.toSet().orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.plugins_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.plugins_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Emergency Bootloop Recovery Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = StatusFail.copy(alpha = 0.10f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.plugins_emergency_disable),
                        style = MaterialTheme.typography.titleMedium,
                        color = StatusFail
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.plugins_emergency_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { confirmEmergencyDisable = true },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusFail)
                    ) {
                        Text(stringResource(R.string.plugins_emergency_disable))
                    }
                }
            }
        }

        items(modules, key = { it.id }) { plugin ->
            val rootCompatible = activeRoot == null || activeRoot == "UNKNOWN" || activeRoot in plugin.supportedRoots
            val hasConflict = plugin.incompatibleWith.any { it in installedIds }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = plugin.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = plugin.author,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        when {
                            hasConflict -> StatusBadge(
                                text = if (isRussian) "КОНФЛИКТ" else "CONFLICT",
                                status = CheckStatus.FAIL
                            )
                            !rootCompatible -> StatusBadge(
                                text = if (isRussian) "НЕСОВМЕСТИМ" else "INCOMPATIBLE",
                                status = CheckStatus.WARNING
                            )
                            else -> StatusBadge(
                                text = if (isRussian) "СОВМЕСТИМ" else "COMPATIBLE",
                                status = CheckStatus.PASS
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = plugin.summary.resolve(isRussian),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = plugin.installTip.resolve(isRussian),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (confirmEmergencyDisable) {
        AlertDialog(
            onDismissRequest = { confirmEmergencyDisable = false },
            title = { Text(stringResource(R.string.plugins_emergency_disable)) },
            text = {
                Text(
                    if (isRussian) {
                        "Все установленные Magisk/KSU/APatch модули будут отключены при следующей перезагрузке. Продолжить?"
                    } else {
                        "All installed Magisk/KSU/APatch modules will be disabled on next boot. Continue?"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmergencyDisable = false
                        scope.launch {
                            val res = container.disableAllModulesEmergency()
                            onMessage(
                                if (res.isSuccess) {
                                    if (isRussian) "Все модули помечены на отключение" else "All modules marked as disabled"
                                } else {
                                    if (isRussian) "Ошибка выполнения (нужен Root)" else "Failed (Root required)"
                                }
                            )
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_confirm), color = StatusFail)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmergencyDisable = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
