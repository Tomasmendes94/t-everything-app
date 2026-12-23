package io.github.tomasmendes94.everything.feature.birthdays.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus

@Composable
fun StatusChip(status: WishStatus) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg, label) = when (status) {
        WishStatus.SENT -> Triple(colors.primaryContainer, colors.onPrimaryContainer, "Sent ✓")
        WishStatus.SKIPPED -> Triple(colors.surfaceVariant, colors.onSurfaceVariant, "Skipped")
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
