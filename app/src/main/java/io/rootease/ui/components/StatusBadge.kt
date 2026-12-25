package io.rootease.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.rootease.core.model.CheckStatus
import io.rootease.ui.theme.StatusFail
import io.rootease.ui.theme.StatusInfo
import io.rootease.ui.theme.StatusPass
import io.rootease.ui.theme.StatusWarning

@Composable
fun StatusBadge(
    text: String,
    status: CheckStatus,
    modifier: Modifier = Modifier
) {
    val color: Color = when (status) {
        CheckStatus.PASS -> StatusPass
        CheckStatus.WARNING -> StatusWarning
        CheckStatus.FAIL -> StatusFail
        CheckStatus.INFO -> StatusInfo
    }

    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
