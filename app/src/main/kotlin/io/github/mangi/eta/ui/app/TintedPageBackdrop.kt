package io.github.mangi.eta.ui.app

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Static full-page background; the viewport never pans with message or settings lists. */
@Immutable
internal data class TintedPageBackdrop(
    val top: Color,
    val bottom: Color,
    val upperGlow: Color,
    val lowerGlow: Color,
) {
    fun brushes(area: Size): List<Brush> = buildList {
        add(Brush.verticalGradient(listOf(top, bottom), startY = 0f, endY = area.height))
        val longest = maxOf(area.width, area.height)
        if (upperGlow.alpha > 0f) {
            add(Brush.radialGradient(listOf(upperGlow, upperGlow.copy(alpha = 0f)),
                center = Offset(area.width * 0.92f, 0f), radius = longest * 0.62f))
        }
        if (lowerGlow.alpha > 0f) {
            add(Brush.radialGradient(listOf(lowerGlow, lowerGlow.copy(alpha = 0f)),
                center = Offset(0f, area.height), radius = longest * 0.55f))
        }
    }
}

internal fun Modifier.drawTintedBackdrop(backdrop: TintedPageBackdrop?): Modifier =
    if (backdrop == null) this else drawWithCache {
        val brushes = if (size.width > 0f && size.height > 0f) backdrop.brushes(size) else emptyList()
        onDrawBehind { drawTintedLayers(brushes) }
    }

internal fun DrawScope.drawTintedLayers(brushes: List<Brush>) {
    brushes.forEach { drawRect(it) }
}
