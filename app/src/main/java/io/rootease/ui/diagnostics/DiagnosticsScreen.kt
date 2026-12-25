package io.rootease.ui.diagnostics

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.rootease.R
import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.root.RootManagerType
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

    if (snapshot == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val data = snapshot!!
    val adbOffLabel = stringResource(R.string.diag_adb_off)
    val checklist = buildList {
        // 1. Root access
        add(
            ReadinessCheckItem(
                id = "root",
                title = if (isRussian) "Root-менеджер" else "Root Manager",
                detail = if (data.rootInfo.isRootGranted) {
                    "${data.rootInfo.manager.displayName} ${data.rootInfo.versionName}".trim()
                } else {
                    if (isRussian) "Root-доступ не обнаружен (выдан не этому приложению или отсутствует)"
                    else "Root access not granted or not detected"
                },
                status = if (data.rootInfo.isRootGranted) CheckStatus.PASS else CheckStatus.FAIL
            )
        )

        // 2. Zygisk
        add(
            ReadinessCheckItem(
                id = "zygisk",
                title = "Zygisk",
                detail = data.zygiskInfo.implementation.displayName,
                status = if (data.zygiskInfo.isActive) CheckStatus.PASS else CheckStatus.WARNING
            )
        )

        // 3. Shamiko + Magisk Enforce DenyList conflict check
        if (data.rootInfo.manager == RootManagerType.MAGISK && data.zygiskInfo.hasShamikoInstalled) {
            add(
                ReadinessCheckItem(
                    id = "shamiko_denylist",
                    title = if (isRussian) "Конфликт Shamiko + Enforce DenyList" else "Shamiko + Enforce DenyList",
                    detail = if (data.zygiskInfo.isMagiskEnforceDenylistOn) {
                        if (isRussian) "Shamiko установлен, но Enforce DenyList ВКЛЮЧЁН — выключите Enforce DenyList!"
                        else "Shamiko is installed, but Enforce DenyList is ON — turn it OFF!"
                    } else {
                        if (isRussian) "Shamiko активен, Enforce DenyList корректно выключен"
                        else "Shamiko active, Enforce DenyList properly disabled"
                    },
                    status = if (data.zygiskInfo.isMagiskEnforceDenylistOn) CheckStatus.FAIL else CheckStatus.PASS
                )
            )
        }

        // 4. USB Debugging
        add(
            ReadinessCheckItem(
                id = "adb",
                title = if (isRussian) "Отладка по USB (adb_enabled)" else "USB Debugging (adb_enabled)",
                detail = if (data.device.isAdbEnabled) {
                    if (isRussian) "Включена — Сбер, Т-Банк, Альфа и ВТБ часто блокируют запуск"
                    else "Enabled — many banking apps block launch when ADB is ON"
                } else {
                    adbOffLabel
                },
                status = if (data.device.isAdbEnabled) CheckStatus.FAIL else CheckStatus.PASS,
                canQuickFix = data.device.isAdbEnabled
            )
        )

        // 5. Visible Root Traces
        val nonSelfTraces = data.visibleRootTraces.filterNot { it.isSelf }
        add(
            ReadinessCheckItem(
                id = "traces",
                title = if (isRussian) "Следы Root-менеджеров" else "Visible Root Traces",
                detail = if (nonSelfTraces.isEmpty()) {
                    if (isRussian) "Нескрытые менеджеры не найдены (не забудьте скрыть сам RootEase через HMA-OSS)"
                    else "No third-party root managers exposed (remember to hide RootEase via HMA-OSS)"
                } else {
                    nonSelfTraces.joinToString(", ") { "${it.label} (${it.packageName})" }
                },
                status = if (nonSelfTraces.isEmpty()) CheckStatus.PASS else CheckStatus.WARNING
            )
        )
    }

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
                        StatusBadge(text = item.status.name, status = item.status)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.canQuickFix && item.id == "adb") {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = container.disableUsbDebuggingQuickFix()
                                    onMessage(
                                        if (res.isSuccess) {
                                            if (isRussian) "Отладка по USB отключена" else "USB Debugging disabled"
                                        } else {
                                            if (isRussian) "Не удалось отключить ADB" else "Failed to disable ADB"
                                        }
                                    )
                                }
                            }
                        ) {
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
}
