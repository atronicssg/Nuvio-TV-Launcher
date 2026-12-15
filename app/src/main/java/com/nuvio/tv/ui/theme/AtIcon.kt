package com.nuvio.tv.ui.theme

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon

/**
 * One icon style for Nuvio AT: the Filled family at 24 dp, muted at rest and accent-blue when its
 * control has focus. New icons go through this instead of picking their own size and colour.
 */
object AtIcon {
    val Size: Dp = 24.dp
}

@Composable
fun AtIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    size: Dp = AtIcon.Size
) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = if (focused) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary,
        modifier = modifier.size(size)
    )
}
