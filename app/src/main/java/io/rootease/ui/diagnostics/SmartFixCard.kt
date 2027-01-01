package io.rootease.ui.diagnostics

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.rootease.core.diagnostics.FixAction
import io.rootease.core.diagnostics.FixItem
import io.rootease.core.root.RootManagerType

@Composable
fun SmartFixCard(
    fixes: List<FixItem>,
    isRussian: Boolean,
    busy: Boolean,
    onFix: (FixAction) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Smart Fix", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (fixes.isEmpty()) {
                    if (isRussian) "По этим проверкам проблем не найдено."
                    else "These checks found no problems."
                } else {
                    if (isRussian) "Нужно обратить внимание: ${fixes.size}. Исправляй по одному."
                    else "Needs attention: ${fixes.size}. Fix one at a time."
                },
                style = MaterialTheme.typography.bodyMedium
            )
            fixes.forEach { fix ->
                HorizontalDivider()
                Text(fix.title, style = MaterialTheme.typography.titleSmall)
                Text(fix.steps, style = MaterialTheme.typography.bodyMedium)
                when (fix.action) {
                    FixAction.DISABLE_ADB, FixAction.DISABLE_DENYLIST -> Button(
                        enabled = !busy,
                        onClick = { onFix(fix.action) }
                    ) { Text(if (isRussian) "Исправить" else "Fix") }

                    FixAction.OPEN_ROOT_MANAGER -> OutlinedButton(
                        onClick = { onFix(fix.action) }
                    ) { Text(if (isRussian) "Открыть Root-приложение" else "Open root app") }

                    FixAction.NONE -> Unit
                }
            }
        }
    }
}

/** false, если приложение менеджера не найдено (например, оно скрыто под другим именем). */
fun openRootManager(context: Context, manager: RootManagerType): Boolean {
    val packageName = when (manager) {
        RootManagerType.MAGISK -> "com.topjohnwu.magisk"
        RootManagerType.KERNELSU -> "me.weishu.kernelsu"
        RootManagerType.KERNELSU_NEXT -> "com.rifsxd.ksunext"
        RootManagerType.APATCH -> "me.bmax.apatch"
        RootManagerType.UNKNOWN -> return false
    }
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    return runCatching { context.startActivity(intent) }.isSuccess
}
