package io.github.mangi.eta.ui.markdown

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp

/** Paint behind the original selectable text, inside the same reveal clip as the glyphs. */
internal fun Modifier.drawInlineCodeChips(
    layout: State<TextLayoutResult?>,
    text: String,
    ranges: List<AnnotatedString.Range<String>>,
    fill: Color,
    outline: Color,
): Modifier = drawWithCache {
    val radius = CornerRadius(4.dp.toPx())
    val border = Stroke(width = 0.5.dp.toPx())
    val chips = layout.value?.takeIf { it.layoutInput.text.text == text }
        ?.inlineCodeChipBounds(ranges, horizontalPadding = 1.dp.toPx(), verticalInset = 3.dp.toPx())
        .orEmpty()
    onDrawBehind {
        for (chip in chips) {
            val origin = Offset(chip.left, chip.top)
            drawRoundRect(fill, topLeft = origin, size = chip.size, cornerRadius = radius)
            drawRoundRect(outline, topLeft = origin, size = chip.size, cornerRadius = radius, style = border)
        }
    }
}

/** Each wrapped line gets its own chip; the range remains a single inline span for selection. */
internal fun TextLayoutResult.inlineCodeChipBounds(
    ranges: List<AnnotatedString.Range<String>>,
    horizontalPadding: Float,
    verticalInset: Float,
): List<Rect> = buildList {
    val length = layoutInput.text.length
    val textWidth = this@inlineCodeChipBounds.size.width.toFloat()
    for (range in ranges) {
        val start = range.start.coerceIn(0, length)
        val end = range.end.coerceIn(start, length)
        if (start == end) continue
        for (line in getLineForOffset(start)..getLineForOffset(end - 1)) {
            val first = maxOf(start, getLineStart(line))
            val last = minOf(end, getLineEnd(line, visibleEnd = true))
            if (first >= last) continue
            val glyphs = getPathForRange(first, last).getBounds()
            if (glyphs.width <= 0f) continue
            val left = (glyphs.left - horizontalPadding).coerceAtLeast(0f)
            val right = (glyphs.right + horizontalPadding).coerceAtMost(textWidth)
            val top = getLineTop(line)
            val bottom = getLineBottom(line)
            val inset = minOf(verticalInset, (bottom - top) * 0.2f)
            if (right > left && bottom > top) add(Rect(left, top + inset, right, bottom - inset))
        }
    }
}
