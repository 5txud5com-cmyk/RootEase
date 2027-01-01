package io.rootease.ui.diagnostics

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.rootease.R
import io.rootease.core.root.DenylistToggleResult
import io.rootease.core.root.ZygiskInfo

@Composable
fun EnforceDenylistCard(
    zygisk: ZygiskInfo,
    busy: Boolean,
    onToggleRequest: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.denylist_title),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    when {
                        !zygisk.isDenylistStateKnown -> R.string.denylist_state_unknown
                        zygisk.isMagiskEnforceDenylistOn -> R.string.denylist_state_on
                        else -> R.string.denylist_state_off
                    }
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (busy) {
                CircularProgressIndicator()
            } else if (zygisk.isDenylistStateKnown) {
                val enable = !zygisk.isMagiskEnforceDenylistOn
                Button(onClick = { onToggleRequest(enable) }) {
                    Text(
                        stringResource(
                            if (enable) R.string.denylist_enable else R.string.denylist_disable
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun EnforceDenylistDialog(
    enable: Boolean,
    hasShamiko: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var message = stringResource(
        if (enable) R.string.denylist_confirm_enable else R.string.denylist_confirm_disable
    )
    if (enable && hasShamiko) {
        message += "\n\n" + stringResource(R.string.denylist_shamiko_warning)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (enable) R.string.denylist_enable else R.string.denylist_disable))
        },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

fun denylistResultMessage(
    context: Context,
    result: DenylistToggleResult,
    enabled: Boolean
): String = when (result) {
    DenylistToggleResult.Success -> context.getString(
        if (enabled) R.string.denylist_state_on else R.string.denylist_state_off
    )
    DenylistToggleResult.NoRoot -> context.getString(R.string.denylist_error_no_root)
    DenylistToggleResult.NotMagisk -> context.getString(R.string.denylist_error_not_magisk)
    DenylistToggleResult.UnsupportedVersion -> context.getString(R.string.denylist_error_version)
    DenylistToggleResult.NotConfirmed -> context.getString(R.string.denylist_error_not_confirmed)
    is DenylistToggleResult.CommandFailed ->
        context.getString(R.string.denylist_error_command, result.reason)
}
