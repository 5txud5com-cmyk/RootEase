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
import io.rootease.ui.theme.LocalStatusPalette

@Composable
fun StatusBadge(
    text: String,
    status: CheckStatus,
    modifier: Modifier = Modifier
) {
    val palette = LocalStatusPalette.current
    val color: Color = when (status) {
        CheckStatus.PASS -> palette.pass
        CheckStatus.WARNING -> palette.warning
        CheckStatus.FAIL -> palette.fail
        CheckStatus.INFO -> palette.info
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
