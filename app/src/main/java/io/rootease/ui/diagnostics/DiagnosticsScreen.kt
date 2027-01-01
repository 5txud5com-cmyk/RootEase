package io.rootease.ui.diagnostics

import io.rootease.ui.components.statusLabel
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.root.RootManagerType
import io.rootease.core.diagnostics.FixAction
import io.rootease.core.diagnostics.buildFixPlan
import io.rootease.core.diagnostics.buildReadinessChecklist
import io.rootease.di.AppContainer
import io.rootease.ui.components.StatusBadge
import kotlinx.coroutines.launch

@Composable
fun DiagnosticsScreen(
    container: AppContainer,
    isRussian: Boolean,
    onMessage: (String) -> Unit
) {
    val snapshot by container.diagnostics.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var helpItem by remember { mutableStateOf<ReadinessCheckItem?>(null) }
    val context = LocalContext.current
    // Состояние живёт на уровне экрана: карточка в LazyColumn может уходить из композиции
    var pendingDenylist by remember { mutableStateOf<Boolean?>(null) }
    var denylistBusy by remember { mutableStateOf(false) }
    var confirmAdbOff by remember { mutableStateOf(false) }

    if (snapshot == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            TextButton(onClick = { scope.launch { container.refreshDiagnostics() } }) {
                Text(stringResource(R.string.action_refresh))
            }
        }
        return
    }

    val data = snapshot!!
    val adbOffLabel = stringResource(R.string.diag_adb_off)
    val checklist = buildReadinessChecklist(
        data = data,
        isRussian = isRussian,
        adbOffLabel = adbOffLabel
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.diag_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.diag_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Summary Hero Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${data.device.manufacturer} ${data.device.model}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Android ${data.device.androidRelease} (API ${data.device.sdkInt}) · ${data.device.abiPrimary}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(
                            text = if (data.rootInfo.isRootGranted) data.rootInfo.manager.displayName else stringResource(R.string.diag_no_root),
                            status = if (data.rootInfo.isRootGranted) CheckStatus.PASS else CheckStatus.FAIL
                        )
                        StatusBadge(
                            text = data.zygiskInfo.implementation.displayName,
                            status = if (data.zygiskInfo.isActive) CheckStatus.PASS else CheckStatus.WARNING
                        )
                    }
                }
            }
        }

        item {
            SmartFixCard(
                fixes = buildFixPlan(checklist, data, isRussian),
                isRussian = isRussian,
                busy = denylistBusy,
                onFix = { action ->
                    when (action) {
                        FixAction.DISABLE_ADB -> confirmAdbOff = true
                        FixAction.DISABLE_DENYLIST -> pendingDenylist = false
                        FixAction.OPEN_ROOT_MANAGER -> {
                            if (!openRootManager(context, data.rootInfo.manager)) {
                                onMessage(
                                    if (isRussian) "Не нашёл Root-приложение, открой его вручную"
                                    else "Root app not found, open it manually"
                                )
                            }
                        }
                        FixAction.NONE -> Unit
                    }
                }
            )
        }

        if (data.rootInfo.manager == RootManagerType.MAGISK) {
            item {
                EnforceDenylistCard(
                    zygisk = data.zygiskInfo,
                    busy = denylistBusy,
                    onToggleRequest = { pendingDenylist = it }
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.diag_checklist_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(checklist, key = { it.id }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(text = statusLabel(item.status, isRussian), status = item.status)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { helpItem = item },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isRussian) "Как исправить? / Подробнее" else "How to fix? / Learn more")
                    }
                    if (item.canQuickFix && item.id == "adb") {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(onClick = { confirmAdbOff = true }) {
                            Text(stringResource(R.string.diag_fix_disable_adb))
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { scope.launch { container.refreshDiagnostics() } },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_refresh))
            }
        }
    }

    pendingDenylist?.let { enable ->
        EnforceDenylistDialog(
            enable = enable,
            hasShamiko = data.zygiskInfo.hasShamikoInstalled,
            onDismiss = { pendingDenylist = null },
            onConfirm = {
                pendingDenylist = null
                denylistBusy = true
                scope.launch {
                    try {
                        val result = container.setEnforceDenylist(enable)
                        onMessage(denylistResultMessage(context, result, enable))
                    } finally {
                        denylistBusy = false
                    }
                }
            }
        )
    }

    if (confirmAdbOff) {
        AlertDialog(
            onDismissRequest = { confirmAdbOff = false },
            title = { Text(stringResource(R.string.diag_fix_disable_adb)) },
            text = {
                Text(
                    if (isRussian) "Подключение отладки с компьютера перестанет работать. Включить обратно можно в настройках разработчика."
                    else "Debugging from a computer will stop working. You can turn it back on in Developer options."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAdbOff = false
                        scope.launch {
                            val res = container.disableUsbDebuggingQuickFix()
                            onMessage(
                                if (res.isSuccess) {
                                    if (isRussian) "Отладка по USB отключена" else "USB debugging disabled"
                                } else {
                                    if (isRussian) "Не удалось отключить отладку" else "Could not disable debugging"
                                }
                            )
                        }
                    }
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAdbOff = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    helpItem?.let { help ->
        AlertDialog(
            onDismissRequest = { helpItem = null },
            title = {
                Text(if (isRussian) "Как исправить: ${help.title}" else "Help: ${help.title}")
            },
            text = {
                Text(diagnosticHelpText(help, isRussian))
            },
            confirmButton = {
                TextButton(onClick = { helpItem = null }) {
                    Text(if (isRussian) "Понятно" else "Got it")
                }
            }
        )
    }
}

private fun diagnosticHelpText(
    item: ReadinessCheckItem,
    isRussian: Boolean
): String {
    return when (item.id) {
        "root" -> if (isRussian) {
            if (item.status == CheckStatus.PASS) {
                "Root-доступ обнаружен. Если он перестанет работать, открой Root-менеджер, найди RootEase и проверь выданное разрешение."
            } else {
                "Root-доступ не обнаружен. Открой KernelSU Next, Magisk или APatch, найди RootEase в списке приложений и выдай ему root-доступ. Вернись сюда и нажми «Проверить снова»."
            }
        } else {
            if (item.status == CheckStatus.PASS) {
                "Root access is detected. If it stops working, open your root manager and check RootEase permissions."
            } else {
                "Open KernelSU Next, Magisk or APatch, find RootEase in the app list and grant root access. Return here and check again."
            }
        }

        "zygisk" -> if (isRussian) {
            if (item.status == CheckStatus.PASS) {
                "Zygisk или совместимая реализация активна. Если модули работают неправильно, проверь состояние механизма в настройках Root-менеджера."
            } else {
                "Zygisk или совместимая реализация не обнаружена как активная. Открой настройки Root-менеджера и проверь, поддерживается ли и включён ли нужный механизм. После изменения может потребоваться перезагрузка."
            }
        } else {
            if (item.status == CheckStatus.PASS) {
                "Zygisk or a compatible implementation is active. Check its state in your root manager if modules do not work correctly."
            } else {
                "Check whether Zygisk or a compatible implementation is supported and enabled in your root manager. A reboot may be required."
            }
        }

        "shamiko_denylist" -> if (item.status == CheckStatus.WARNING) {
            if (isRussian) "Состояние Enforce DenyList неизвестно. Проверь его в настройках Magisk."
            else "The Enforce DenyList state is unknown. Check it in Magisk settings."
        } else if (isRussian) {
            if (item.status == CheckStatus.FAIL) {
                "Обнаружен конфликт: Shamiko установлен, а Enforce DenyList включён. Открой настройки Magisk и отключи Enforce DenyList, если этого требует твоя версия Shamiko. Затем перезагрузи устройство и повтори проверку."
            } else {
                "Конфликт не обнаружен: Enforce DenyList выключен. Проверь совместимость установленных версий Shamiko и Magisk."
            }
        } else {
            if (item.status == CheckStatus.FAIL) {
                "Shamiko is installed while Enforce DenyList is enabled. Open Magisk settings and disable Enforce DenyList if required by your Shamiko version. Reboot and check again."
            } else {
                "No conflict detected. Enforce DenyList is disabled. Check Shamiko and Magisk version compatibility."
            }
        }

        "adb" -> if (isRussian) {
            if (item.status == CheckStatus.WARNING) {
                "Отладка по USB включена. Некоторые банковские приложения могут ограничивать работу при включённой отладке. Если ADB не нужен, нажми «Отключить ADB». Если используешь его для разработки, можешь оставить включённым."
            } else {
                "Отладка по USB отключена. При необходимости её можно включить в параметрах разработчика Android."
            }
        } else {
            if (item.status == CheckStatus.WARNING) {
                "USB debugging is enabled. Some banking apps may restrict operation while it is enabled. Disable it if you do not need ADB."
            } else {
                "USB debugging is disabled. You can enable it in Android Developer options when needed."
            }
        }

        "traces" -> if (isRussian) {
            if (item.status == CheckStatus.WARNING) {
                "Обнаружены видимые пакеты Root-менеджеров: ${item.detail}. Само обнаружение не означает неисправность. Некоторые приложения могут проверять наличие таких пакетов. Не удаляй Root-менеджер без необходимости."
            } else {
                "Другие видимые Root-менеджеры не обнаружены. Это не гарантирует, что все приложения будут считать устройство чистым."
            }
        } else {
            if (item.status == CheckStatus.WARNING) {
                "Visible root manager packages were detected: ${item.detail}. This is not necessarily an error. Some apps may check for these packages. Do not remove your root manager unnecessarily."
            } else {
                "No other visible root managers were detected. This does not guarantee that every app will consider the device clean."
            }
        }

        else -> item.detail
    }
}
