package io.rootease.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PowerOff
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.rootease.R
import io.rootease.core.root.RebootTarget
import io.rootease.ui.theme.StatusFail
import io.rootease.ui.theme.StatusWarning

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RebootMenuSheet(
    isSamsungDevice: Boolean,
    isRussian: Boolean,
    onDismiss: () -> Unit,
    onExecuteReboot: (RebootTarget) -> Unit
) {
    var pendingTarget by remember { mutableStateOf<Pair<RebootTarget, String>?>(null) }

    val downloadLabel = if (isSamsungDevice) {
        stringResource(R.string.reboot_download) + " ★"
    } else {
        stringResource(R.string.reboot_download)
    }

    val items = listOf(
        RebootActionItem(RebootTarget.SYSTEM, stringResource(R.string.reboot_system), Icons.Outlined.RestartAlt),
        RebootActionItem(RebootTarget.RECOVERY, stringResource(R.string.reboot_recovery), Icons.Outlined.SystemUpdate),
        RebootActionItem(RebootTarget.BOOTLOADER, stringResource(R.string.reboot_bootloader), Icons.Outlined.Security),
        RebootActionItem(RebootTarget.FASTBOOTD, stringResource(R.string.reboot_fastbootd), Icons.Outlined.Shield),
        RebootActionItem(RebootTarget.DOWNLOAD_SAMSUNG, downloadLabel, Icons.Outlined.Download),
        RebootActionItem(
            RebootTarget.SAFE_MODE,
            stringResource(R.string.reboot_safe_mode),
            Icons.Outlined.Warning,
            tint = StatusWarning
        ),
        RebootActionItem(
            RebootTarget.POWER_OFF,
            stringResource(R.string.reboot_power_off),
            Icons.Outlined.PowerOff,
            tint = StatusFail
        )
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.reboot_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
            HorizontalDivider()
            items.forEach { item ->
                ListItem(
                    headlineContent = {
                        Text(
                            text = item.title,
                            color = item.tint ?: MaterialTheme.colorScheme.onSurface
                        )
                    },
                    supportingContent = if (item.target == RebootTarget.SAFE_MODE) {
                        {
                            Text(
                                text = if (isRussian) {
                                    "Безопасный режим для отключения проблемного модуля"
                                } else {
                                    "Safe Mode to disable a faulty module"
                                }
                            )
                        }
                    } else null,
                    leadingContent = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.title,
                            tint = item.tint ?: MaterialTheme.colorScheme.primary
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pendingTarget = item.target to item.title }
                        .padding(horizontal = 4.dp)
                )
            }
        }
    }

    pendingTarget?.let { (target, label) ->
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            title = { Text(label) },
            text = { Text(stringResource(R.string.reboot_confirm_message, label)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingTarget = null
                        onExecuteReboot(target)
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

private data class RebootActionItem(
    val target: RebootTarget,
    val title: String,
    val icon: ImageVector,
    val tint: Color? = null
)
