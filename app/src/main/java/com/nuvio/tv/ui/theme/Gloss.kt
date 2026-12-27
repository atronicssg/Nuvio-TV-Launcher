package com.nuvio.tv.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** How much light the gloss adds. Raise or lower these to retune every glossy surface at once. */
object NuvioGloss {
    /** Opacity of the white sheen at the very top of a surface; it fades to nothing. */
    const val SHEEN_ALPHA = 0.10f
    /** Opacity of the one-pixel highlight along the top edge. */
    const val EDGE_ALPHA = 0.16f
    /** How far down the sheen reaches, as a fraction of the surface height. */
    const val REACH = 0.55f
}

enum class GlossStyle {
    /** The sheen and the top highlight. */
    Full,

    /** Only the thin top highlight, for surfaces that must stay clean (posters). */
    Edge
}

/**
 * A glossy finish drawn as a light gradient plus a hairline top highlight: no blur, no bitmap, so it
 * costs a couple of cheap draw calls and no memory. The gradient and outline are built once per
 * size. Put it after the surface's `clip` and `background`: by default it paints under the content
 * (labels stay crisp); [overContent] paints over it, which is what a poster card needs.
 */
fun Modifier.gloss(
    shape: Shape,
    style: GlossStyle = GlossStyle.Full,
    overContent: Boolean = false
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val sheen = Brush.verticalGradient(
        colors = listOf(Color.White.copy(alpha = NuvioGloss.SHEEN_ALPHA), Color.Transparent),
        startY = 0f,
        endY = size.height * NuvioGloss.REACH
    )
    val edge = Color.White.copy(alpha = NuvioGloss.EDGE_ALPHA)
    val line = 1.dp.toPx()
    fun DrawScope.paintGloss() {
        if (style == GlossStyle.Full) fillOutline(outline, sheen)
        drawLine(edge, Offset(0f, line / 2f), Offset(size.width, line / 2f), strokeWidth = line)
    }
    onDrawWithContent {
        if (!overContent) paintGloss()
        drawContent()
        if (overContent) paintGloss()
    }
}

/** Paints [brush] over [outline]; the shapes this app uses are rectangles, cut corners and pills. */
private fun DrawScope.fillOutline(outline: Outline, brush: Brush) {
    when (outline) {
        is Outline.Rectangle -> drawRect(
            brush = brush,
            topLeft = Offset(outline.rect.left, outline.rect.top),
            size = outline.rect.size
        )
        is Outline.Rounded -> drawRoundRect(
            brush = brush,
            topLeft = Offset(outline.roundRect.left, outline.roundRect.top),
            size = Size(outline.roundRect.width, outline.roundRect.height),
            cornerRadius = outline.roundRect.topLeftCornerRadius
        )
        is Outline.Generic -> drawPath(outline.path, brush)
    }
}
