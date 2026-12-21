package com.nuvio.tv.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.unit.Dp

/**
 * The A-Tronics shape: square corners with the bottom-right corner cut. Used by the start screen,
 * cards, dialogs and now the list rows in Settings, sources, episodes, add-ons and Live TV, so the
 * app reads as one design. [radius] is the size of the cut.
 */
fun atCut(radius: Dp) = CutCornerShape(bottomEnd = radius)
