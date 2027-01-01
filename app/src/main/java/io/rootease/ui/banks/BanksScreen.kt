package io.rootease.ui.banks

import io.rootease.core.root.RootManagerType
import io.rootease.ui.diagnostics.openRootManager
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
    var pendingHide by remember { mutableStateOf<BankAppEntry?>(null) }
    val snapshot by container.diagnostics.collectAsStateWithLifecycle()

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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isRussian) {
                        "Здесь банковские приложения из нашего списка, найденные на телефоне. «Скрыть root» помогает не всегда: банк может заметить root другим способом."
                    } else {
                        "Banking apps from our list found on this phone. Hiding root does not always work: a bank may detect it in other ways."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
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
                    onClearData = { pendingClear = app },
                    onHide = { pendingHide = app }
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

    pendingHide?.let { app ->
        val name = app.name.resolve(isRussian)
        val manager = snapshot?.rootInfo?.manager ?: RootManagerType.UNKNOWN
        val isMagisk = manager == RootManagerType.MAGISK
        val message = when (manager) {
            RootManagerType.MAGISK -> {
                val shamiko = snapshot?.zygiskInfo?.hasShamikoInstalled == true
                if (isRussian) {
                    "«$name» будет добавлен в DenyList. Enforce DenyList будет " +
                        (if (shamiko) "выключен, так как установлен Shamiko." else "включён.")
                } else {
                    "$name will be added to the DenyList. Enforce DenyList will be turned " +
                        (if (shamiko) "off because Shamiko is installed." else "on.")
                }
            }
            RootManagerType.KERNELSU, RootManagerType.KERNELSU_NEXT -> if (isRussian) {
                "1. Открой ${manager.displayName}.\n2. Найди «$name» в списке приложений.\n3. Убедись, что Superuser выключен.\n4. В профиле приложения включи размонтирование модулей (Umount modules).\n5. Полностью закрой «$name» и открой снова."
            } else {
                "1. Open ${manager.displayName}.\n2. Find $name in the app list.\n3. Make sure Superuser is off.\n4. In the app profile, turn on Umount modules.\n5. Fully close $name and open it again."
            }
            RootManagerType.APATCH -> if (isRussian) {
                "1. Открой APatch.\n2. Найди «$name».\n3. Убедись, что root выключен.\n4. Включи Exclude Modifications.\n5. Перезапусти приложение."
            } else {
                "1. Open APatch.\n2. Find $name.\n3. Make sure root is off.\n4. Turn on Exclude Modifications.\n5. Restart the app."
            }
            RootManagerType.UNKNOWN -> if (isRussian) "Сначала выдай RootEase root-доступ."
            else "Grant RootEase root access first."
        }

        AlertDialog(
            onDismissRequest = { pendingHide = null },
            title = { Text(if (isRussian) "Скрыть root" else "Hide root") },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingHide = null
                        if (isMagisk) {
                            scope.launch {
                                val res = container.hideFromRoot(app.packageName)
                                onMessage(
                                    if (res.isSuccess) {
                                        if (isRussian) "Добавлено. Перезапусти приложение банка."
                                        else "Added. Restart the banking app."
                                    } else {
                                        res.err.firstOrNull()
                                            ?: if (isRussian) "Не получилось" else "Failed"
                                    }
                                )
                            }
                        } else if (manager != RootManagerType.UNKNOWN) {
                            if (!openRootManager(context, manager)) {
                                onMessage(
                                    if (isRussian) "Открой Root-приложение вручную"
                                    else "Open your root app manually"
                                )
                            }
                        }
                    }
                ) {
                    Text(
                        when {
                            isMagisk -> stringResource(R.string.action_confirm)
                            manager == RootManagerType.UNKNOWN -> "OK"
                            else -> if (isRussian) "Открыть Root-приложение" else "Open root app"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingHide = null }) {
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
    onClearData: () -> Unit,
    onHide: () -> Unit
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
                StatusBadge(
                    text = when (entry.strictness) {
                        "critical" -> if (isRussian) "ОЧЕНЬ СТРОГИЙ" else "VERY STRICT"
                        "high" -> if (isRussian) "СТРОГИЙ" else "STRICT"
                        else -> if (isRussian) "ОБЫЧНЫЙ" else "NORMAL"
                    },
                    status = status
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = entry.notes.resolve(isRussian),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(onClick = onHide) {
                Text(if (isRussian) "Скрыть root" else "Hide root")
            }
            OutlinedButton(onClick = onClearData) {
                Text(stringResource(R.string.banks_clear_data))
            }
        }
    }
}
