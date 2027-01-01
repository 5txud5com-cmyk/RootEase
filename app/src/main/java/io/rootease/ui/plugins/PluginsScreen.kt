package io.rootease.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.rootease.R
import io.rootease.core.model.CheckStatus
import io.rootease.core.plugins.CompatibilityResult
import io.rootease.core.plugins.InstallProgressState
import io.rootease.core.plugins.PluginCatalogItem
import io.rootease.core.plugins.PluginInstallManager
import io.rootease.core.plugins.PluginSource
import io.rootease.di.AppContainer
import io.rootease.ui.components.StatusBadge
import io.rootease.ui.theme.LocalStatusPalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(
    container: AppContainer,
    isRussian: Boolean,
    onMessage: (String) -> Unit,
    pluginsViewModel: PluginsViewModel = viewModel(factory = PluginsViewModel.Factory(container))
) {
    val catalogModules by container.plugins.collectAsStateWithLifecycle()
    val bundledZips by container.bundledZips.collectAsStateWithLifecycle()
    val snapshot by container.diagnostics.collectAsStateWithLifecycle()
    val selectedPlugin by pluginsViewModel.selectedPlugin.collectAsStateWithLifecycle()
    val installState by pluginsViewModel.installState.collectAsStateWithLifecycle()
    val isInstalling by pluginsViewModel.isInstalling.collectAsStateWithLifecycle()

    val statusPalette = LocalStatusPalette.current
    val scope = rememberCoroutineScope()
    var confirmEmergencyDisable by remember { mutableStateOf(false) }
    var confirmRebootAfterInstall by remember { mutableStateOf(false) }

    val unifiedPlugins = remember(catalogModules, bundledZips, snapshot) {
        container.buildUnifiedPlugins(
            catalog = catalogModules,
            bundled = bundledZips,
            installed = snapshot?.installedModules.orEmpty()
        )
    }

    val visiblePlugins = remember(unifiedPlugins, catalogModules, snapshot) {
        val currentSnapshot = snapshot
        val manager = currentSnapshot?.rootInfo?.manager
        val device = currentSnapshot?.device

        unifiedPlugins.filter { plugin ->
            if (plugin.isInstalled) {
                true
            } else {
                val meta = catalogModules.firstOrNull { it.id == plugin.moduleId }

                meta != null &&
                    currentSnapshot?.rootInfo?.isRootGranted == true &&
                    manager != null &&
                    manager.name != "UNKNOWN" &&
                    manager.name in meta.supportedRoots &&
                    device != null &&
                    device.sdkInt >= meta.minAndroidSdk &&
                    (
                        device.supportedAbis.isEmpty() ||
                            device.supportedAbis.any { it in meta.supportedAbis }
                    )
            }
        }
    }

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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isRussian) {
                        "Модуль это дополнение для системы.\n• СОВМЕСТИМО: проверки пройдены, но это не гарантия.\n• ВНИМАНИЕ: сначала прочитай предупреждение.\n• ЗАБЛОКИРОВАНО: причина написана в карточке.\nСтавь по одному модулю и перезагружайся после каждого."
                    } else {
                        "A module is a system add-on.\n• COMPATIBLE: checks passed, but it is not a guarantee.\n• WARNING: read the warning first.\n• BLOCKED: the reason is on the card.\nInstall one module at a time and reboot after each."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        // Аварийное отключение всех модулей (защита от бутлупа)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = statusPalette.fail.copy(alpha = 0.12f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.plugins_emergency_disable),
                        style = MaterialTheme.typography.titleMedium,
                        color = statusPalette.fail
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.plugins_emergency_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { confirmEmergencyDisable = true },
                        colors = ButtonDefaults.buttonColors(containerColor = statusPalette.fail)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.plugins_emergency_disable))
                    }
                }
            }
        }

        items(visiblePlugins, key = { it.key }) { plugin ->
            val compatibility = remember(plugin, snapshot, isRussian) {
                pluginsViewModel.evaluateCompatibility(plugin, isRussian)
            }
            PluginItemCard(
                pageUrl = catalogModules.firstOrNull { it.id == plugin.moduleId }?.officialRepoUrl,
                plugin = plugin,
                compatibility = compatibility,
                isRussian = isRussian,
                onInstallClick = { pluginsViewModel.openInstallSheet(plugin) }
            )
        }
    }

    // Нижняя шторка установки с прогресс-баром, скоростью и логом stdout/stderr
    selectedPlugin?.let { plugin ->
        val compatibility = remember(plugin, snapshot, isRussian) {
            pluginsViewModel.evaluateCompatibility(plugin, isRussian)
        }
        PluginInstallBottomSheet(
            plugin = plugin,
            compatibility = compatibility,
            installState = installState,
            isInstalling = isInstalling,
            isRussian = isRussian,
            onStartInstall = { acknowledged -> pluginsViewModel.startInstall(plugin, isRussian, acknowledged) },
            onRequestReboot = { confirmRebootAfterInstall = true },
            onDismiss = { pluginsViewModel.dismissInstallSheet() }
        )
    }

    if (confirmRebootAfterInstall) {
        AlertDialog(
            onDismissRequest = { confirmRebootAfterInstall = false },
            title = { Text(stringResource(R.string.reboot_system)) },
            text = {
                Text(
                    if (isRussian) {
                        "Перезагрузить смартфон сейчас, чтобы активировать установленный модуль?"
                    } else {
                        "Reboot your device now to activate the installed module?"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRebootAfterInstall = false
                        pluginsViewModel.rebootAfterInstall(onMessage, isRussian)
                    }
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRebootAfterInstall = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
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
                    Text(stringResource(R.string.action_confirm), color = statusPalette.fail)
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

@Composable
private fun PluginItemCard(
    plugin: PluginCatalogItem,
    compatibility: CompatibilityResult,
    isRussian: Boolean,
    pageUrl: String?,
    onInstallClick: () -> Unit
) {
    val statusPalette = LocalStatusPalette.current
    val uriHandler = LocalUriHandler.current
    // Архива в приложении нет: показываем ссылку на официальную страницу
    val linkOnly = plugin.source is PluginSource.InfoOnly && !plugin.isInstalled

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = plugin.name, style = MaterialTheme.typography.titleMedium)
                    val subtitle = buildString {
                        append(plugin.author)
                        if (plugin.version.isNotBlank()) append(" · ${plugin.version}")
                        if (plugin.isInstalled && plugin.installedVersion.orEmpty().isNotBlank()) {
                            append(" (")
                            append(if (isRussian) "уст. " else "inst. ")
                            append(plugin.installedVersion)
                            append(")")
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                when {
                    plugin.isInstalled -> StatusBadge(
                        text = if (isRussian) "УСТАНОВЛЕНО" else "INSTALLED",
                        status = CheckStatus.PASS
                    )
                    linkOnly -> StatusBadge(
                        text = if (isRussian) "ПО ССЫЛКЕ" else "BY LINK",
                        status = CheckStatus.WARNING
                    )
                    compatibility.isBlocked -> StatusBadge(
                        text = if (isRussian) "ЗАБЛОКИРОВАНО" else "BLOCKED",
                        status = CheckStatus.FAIL
                    )
                    compatibility.hasWarnings -> StatusBadge(
                        text = if (isRussian) "ВНИМАНИЕ" else "WARNING",
                        status = CheckStatus.WARNING
                    )
                    else -> StatusBadge(
                        text = if (isRussian) "СОВМЕСТИМО" else "COMPATIBLE",
                        status = CheckStatus.PASS
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Бейдж источника (встроенный .zip / загрузка по сети / справочный)
            val sourceLabel = when (val src = plugin.source) {
                is PluginSource.BundledAsset -> (if (isRussian) "Встроен: " else "Bundled: ") +
                    "${src.assetFileName} (${PluginInstallManager.formatBytes(src.sizeBytes)})"
                is PluginSource.RemoteUrl -> if (isRussian) "Загрузка по сети (URL)" else "Remote download (URL)"
                is PluginSource.InfoOnly -> if (isRussian) "Скачать с официальной страницы" else "Download from the official page"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (plugin.source is PluginSource.BundledAsset) {
                        Icons.Outlined.FolderZip
                    } else {
                        Icons.Outlined.CloudDownload
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = plugin.localizedDescription(isRussian),
                style = MaterialTheme.typography.bodyMedium
            )

            val tip = plugin.localizedTip(isRussian)
            if (tip.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tip,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Точные причины блокировки
            if (!plugin.isInstalled && !linkOnly && compatibility.isBlocked) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusPalette.fail.copy(alpha = 0.12f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    compatibility.reasons.forEach { reason ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Outlined.Block,
                                contentDescription = null,
                                tint = statusPalette.fail,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.labelMedium,
                                color = statusPalette.fail
                            )
                        }
                    }
                }
            }

            // Предупреждения совместимости (например, Magisk Built-in Zygisk)
            if (!plugin.isInstalled && !linkOnly && compatibility.hasWarnings) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusPalette.warning.copy(alpha = 0.14f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    compatibility.warnings.forEach { warning ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = statusPalette.warning,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.labelMedium,
                                color = statusPalette.warning
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            val canInstallSource = plugin.source !is PluginSource.InfoOnly
            if (linkOnly && pageUrl != null) {
                Button(
                    onClick = { runCatching { uriHandler.openUri(pageUrl) } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isRussian) "Открыть официальную страницу" else "Open official page")
                }
            } else Button(
                onClick = onInstallClick,
                enabled = !plugin.isInstalled && canInstallSource && !compatibility.isBlocked,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (plugin.isInstalled) Icons.Outlined.CheckCircle else Icons.Outlined.FolderZip,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        plugin.isInstalled -> stringResource(R.string.plugins_installed)
                        !canInstallSource -> stringResource(R.string.plugins_no_zip)
                        else -> stringResource(R.string.plugins_install)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginInstallBottomSheet(
    plugin: PluginCatalogItem,
    compatibility: CompatibilityResult,
    installState: InstallProgressState,
    isInstalling: Boolean,
    isRussian: Boolean,
    onStartInstall: (Boolean) -> Unit,
    onRequestReboot: () -> Unit,
    onDismiss: () -> Unit
) {
    val statusPalette = LocalStatusPalette.current
    var warningAcknowledged by remember(plugin.key) {
        mutableStateOf(!compatibility.hasWarnings)
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = if (isRussian) "Установка: ${plugin.name}" else "Installing: ${plugin.name}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "ID: ${plugin.moduleId}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            when (val state = installState) {
                is InstallProgressState.Idle -> {
                    if (compatibility.hasWarnings) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(statusPalette.warning.copy(alpha = 0.14f))
                                .padding(12.dp)
                        ) {
                            compatibility.warnings.forEach { warn ->
                                Text(
                                    text = "• $warn",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = statusPalette.warning
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = warningAcknowledged,
                                    onCheckedChange = { warningAcknowledged = it }
                                )
                                Text(
                                    text = if (isRussian) {
                                        "Я понимаю риски и хочу продолжить установку"
                                    } else {
                                        "I understand the warnings and want to proceed"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Button(
                        onClick = { onStartInstall(warningAcknowledged) },
                        enabled = warningAcknowledged && !compatibility.isBlocked,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.plugins_start_flash))
                    }
                }

                is InstallProgressState.Transferring -> {
                    val speedText = PluginInstallManager.formatSpeed(state.speedBytesPerSec, isRussian)
                    val stageLabel = if (state.isNetworkDownload) {
                        if (isRussian) "Скачивание архива…" else "Downloading archive…"
                    } else {
                        if (isRussian) "Копирование из assets/plugins/…" else "Copying from assets/plugins/…"
                    }
                    Text(text = stageLabel, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${state.progressPercent}% (${PluginInstallManager.formatBytes(state.bytesTransferred)} / ${PluginInstallManager.formatBytes(state.totalBytes)})",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = speedText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                is InstallProgressState.Verifying -> {
                    Text(
                        text = if (isRussian) {
                            "Проверка структуры архива (module.prop и защита от Zip Slip)…"
                        } else {
                            "Verifying archive (module.prop & Zip Slip protection)…"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                is InstallProgressState.Installing -> {
                    Text(
                        text = if (isRussian) {
                            "Прошивка модуля через Root-менеджер…"
                        } else {
                            "Flashing module via Root manager…"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(10.dp))
                    InstallLogConsole(logLines = state.logLines)
                }

                is InstallProgressState.Finished -> {
                    val accentColor = if (state.success) statusPalette.pass else statusPalette.fail
                    Text(
                        text = if (state.success) {
                            if (isRussian) "Модуль успешно установлен!" else "Module installed successfully!"
                        } else {
                            if (isRussian) "Ошибка установки" else "Installation failed"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = accentColor
                    )
                    state.errorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = statusPalette.fail
                        )
                    }
                    if (state.logLines.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        InstallLogConsole(logLines = state.logLines)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.success) {
                            Button(
                                onClick = onRequestReboot,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestartAlt,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.plugins_reboot_now))
                            }
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.plugins_close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallLogConsole(logLines: List<String>) {
    val listState = rememberLazyListState()
    LaunchedEffect(logLines.size) {
        if (logLines.isNotEmpty()) {
            listState.scrollToItem(logLines.lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 220.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A0F0C))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(logLines) { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace
                ),
                color = Color(0xFFD1FAE5)
            )
        }
    }
}
