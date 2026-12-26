package io.rootease.ui.components

import android.os.Build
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
import io.rootease.ui.theme.LocalStatusPalette

/**
 * Определяет, является ли устройство смартфоном Samsung, по Build.MANUFACTURER и Build.BRAND.
 */
fun isSamsungDevice(): Boolean =
    Build.MANUFACTURER.equals("samsung", ignoreCase = true) ||
        Build.BRAND.equals("samsung", ignoreCase = true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RebootMenuSheet(
    isRussian: Boolean,
    onDismiss: () -> Unit,
    onExecuteReboot: (RebootTarget) -> Unit,
    samsungOverride: Boolean? = null
) {
    val statusPalette = LocalStatusPalette.current
    val isSamsung = samsungOverride ?: isSamsungDevice()
    var pendingTarget by remember { mutableStateOf<Pair<RebootTarget, String>?>(null) }

    val items = buildList {
        // Общие пункты для всех устройств
        add(
            RebootActionItem(
                target = RebootTarget.SYSTEM,
                title = stringResource(R.string.reboot_system),
                icon = Icons.Outlined.RestartAlt
            )
        )
        add(
            RebootActionItem(
                target = RebootTarget.RECOVERY,
                title = stringResource(R.string.reboot_recovery),
                icon = Icons.Outlined.SystemUpdate
            )
        )

        // Адаптация под производителя: Samsung vs остальные бренды
        if (isSamsung) {
            add(
                RebootActionItem(
                    target = RebootTarget.DOWNLOAD_SAMSUNG,
                    title = stringResource(R.string.reboot_download),
                    icon = Icons.Outlined.Download,
                    tint = statusPalette.info
                )
            )
        } else {
            add(
                RebootActionItem(
                    target = RebootTarget.BOOTLOADER,
                    title = stringResource(R.string.reboot_bootloader),
                    icon = Icons.Outlined.Security
                )
            )
            add(
                RebootActionItem(
                    target = RebootTarget.FASTBOOTD,
                    title = stringResource(R.string.reboot_fastbootd),
                    icon = Icons.Outlined.Shield
                )
            )
        }

        // Safe Mode и Выключение — для всех устройств
        add(
            RebootActionItem(
                target = RebootTarget.SAFE_MODE,
                title = stringResource(R.string.reboot_safe_mode),
                icon = Icons.Outlined.Warning,
                tint = statusPalette.warning
            )
        )
        add(
            RebootActionItem(
                target = RebootTarget.POWER_OFF,
                title = stringResource(R.string.reboot_power_off),
                icon = Icons.Outlined.PowerOff,
                tint = statusPalette.fail
            )
        )
    }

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
                    supportingContent = when (item.target) {
                        RebootTarget.SAFE_MODE -> {
                            {
                                Text(
                                    text = if (isRussian) {
                                        "Отключает все модули при загрузке для выхода из бутлупа"
                                    } else {
                                        "Temporarily disables modules to recover from bootloops"
                                    }
                                )
                            }
                        }
                        RebootTarget.DOWNLOAD_SAMSUNG -> {
                            {
                                Text(
                                    text = if (isRussian) {
                                        "Режим прошивки Odin / Download Mode для Samsung"
                                    } else {
                                        "Samsung Odin / Download flashing mode"
                                    }
                                )
                            }
                        }
                        else -> null
                    },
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

    // Окно подтверждения перед выполнением любой команды перезагрузки / выключения
    pendingTarget?.let { (target, label) ->
        val (warningText, isCritical) = rebootConfirmationDetails(target, isRussian)
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            title = {
                Text(
                    text = label,
                    color = if (isCritical) statusPalette.warning else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(text = warningText)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingTarget = null
                        onExecuteReboot(target)
                        onDismiss()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = if (target == RebootTarget.POWER_OFF) statusPalette.fail else MaterialTheme.colorScheme.primary
                    )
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

private fun rebootConfirmationDetails(
    target: RebootTarget,
    isRussian: Boolean
): Pair<String, Boolean> = when (target) {
    RebootTarget.SYSTEM -> Pair(
        if (isRussian) {
            "Смартфон будет перезагружен в обычном режиме. Убедитесь, что все важные данные сохранены."
        } else {
            "The device will reboot normally into Android. Make sure all unsaved work is saved."
        },
        false
    )
    RebootTarget.RECOVERY -> Pair(
        if (isRussian) {
            "Устройство перезагрузится в режим Recovery (TWRP / OrangeFox / стоковый Recovery). Несохранённые данные будут потеряны."
        } else {
            "The device will reboot into Recovery mode (TWRP / OrangeFox / stock Recovery). Unsaved work will be lost."
        },
        false
    )
    RebootTarget.BOOTLOADER -> Pair(
        if (isRussian) {
            "Устройство перейдёт в режим Bootloader / Fastboot для прошивки образов через ПК. Для возврата в систему используйте команду fastboot reboot или кнопку питания."
        } else {
            "The device will reboot into Bootloader / Fastboot mode for PC flashing. Use 'fastboot reboot' or the power button to boot back."
        },
        false
    )
    RebootTarget.FASTBOOTD -> Pair(
        if (isRussian) {
            "Устройство перезагрузится в режим Fastbootd (userspace) для прошивки логических разделов (super / system / vendor). Убедитесь, что у вас установлен драйвер fastboot на ПК."
        } else {
            "The device will reboot into Fastbootd (userspace) for flashing logical partitions. Make sure fastboot drivers are ready on your PC."
        },
        false
    )
    RebootTarget.DOWNLOAD_SAMSUNG -> Pair(
        if (isRussian) {
            "ВНИМАНИЕ: смартфон Samsung перезагрузится в режим прошивки Download Mode (Odin). Для принудительного выхода обратно в систему потребуется зажать Громкость Вниз + Питание на 7–10 секунд."
        } else {
            "WARNING: your Samsung device will reboot into Download Mode (Odin). To exit back to Android, hold Volume Down + Power for 7–10 seconds."
        },
        true
    )
    RebootTarget.SAFE_MODE -> Pair(
        if (isRussian) {
            "ВНИМАНИЕ: устройство загрузится в безопасном режиме (Safe Mode). Все модули Root (Magisk / KernelSU / APatch) и сторонние приложения будут временно отключены — используйте этот режим для безопасного удаления проблемного модуля после бутлупа."
        } else {
            "WARNING: the device will boot into Safe Mode. All Root modules (Magisk / KernelSU / APatch) and third-party apps will be temporarily disabled — use this to safely remove a faulty module after a bootloop."
        },
        true
    )
    RebootTarget.POWER_OFF -> Pair(
        if (isRussian) {
            "Смартфон будет полностью выключен. Для включения потребуется нажать кнопку питания."
        } else {
            "The device will power off completely. Press the power button to turn it back on."
        },
        false
    )
}

private data class RebootActionItem(
    val target: RebootTarget,
    val title: String,
    val icon: ImageVector,
    val tint: Color? = null
)
