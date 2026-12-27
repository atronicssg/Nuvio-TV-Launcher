package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.theme.NuvioPrimitives
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.AtIcon
import com.nuvio.tv.ui.theme.NuvioTheme

/** A quiet "nothing here yet" panel: a muted icon and one sentence in a hairline, cut-corner box. */
@Composable
fun EmptyState(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val shape = CutCornerShape(bottomEnd = 14.dp)
    Row(
        modifier = modifier
            .background(NuvioTheme.colors.BackgroundCard.copy(alpha = 0.55f), shape)
            .border(1.dp, NuvioPrimitives.white.copy(alpha = 0.08f), shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AtIcon(icon)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
    }
}
