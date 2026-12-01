package io.github.mangi.eta.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** 新建对话（圆角方框 + 右上斜笔），与 MenuLines 同款 2f 圆头线宽。 */
internal val NewChatComposeIcon: ImageVector by lazy {
    ImageVector.Builder("NewChatComposeIcon", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12.2f, 5.2f)
            horizontalLineTo(7.5f)
            curveTo(5.84f, 5.2f, 4.5f, 6.54f, 4.5f, 8.2f)
            verticalLineTo(16.5f)
            curveTo(4.5f, 18.16f, 5.84f, 19.5f, 7.5f, 19.5f)
            horizontalLineTo(15.8f)
            curveTo(17.46f, 19.5f, 18.8f, 18.16f, 18.8f, 16.5f)
            verticalLineTo(11.8f)
        }
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(11.3f, 12.7f)
            lineTo(18.6f, 5.4f)
            curveTo(19.15f, 4.85f, 20.05f, 4.85f, 20.6f, 5.4f)
            curveTo(21.15f, 5.95f, 21.15f, 6.85f, 20.6f, 7.4f)
            lineTo(13.3f, 14.7f)
            lineTo(10.2f, 15.6f)
            lineTo(11.1f, 12.5f)
            close()
        }
    }.build()
}

/** 会话工作台四象限图标（三格描边 + 右下实心格），视觉对齐 DSH Go 工作台入口。 */
internal val SessionWorkbenchIcon: ImageVector by lazy {
    ImageVector.Builder("SessionWorkbenchIcon", 24.dp, 24.dp, 24f, 24f).apply {
        // Top-left tile (outlined)
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(6.2f, 4.5f)
            horizontalLineTo(8.8f)
            curveTo(9.74f, 4.5f, 10.5f, 5.26f, 10.5f, 6.2f)
            verticalLineTo(8.8f)
            curveTo(10.5f, 9.74f, 9.74f, 10.5f, 8.8f, 10.5f)
            horizontalLineTo(6.2f)
            curveTo(5.26f, 10.5f, 4.5f, 9.74f, 4.5f, 8.8f)
            verticalLineTo(6.2f)
            curveTo(4.5f, 5.26f, 5.26f, 4.5f, 6.2f, 4.5f)
            close()
        }
        // Top-right tile (outlined)
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(15.2f, 4.5f)
            horizontalLineTo(17.8f)
            curveTo(18.74f, 4.5f, 19.5f, 5.26f, 19.5f, 6.2f)
            verticalLineTo(8.8f)
            curveTo(19.5f, 9.74f, 18.74f, 10.5f, 17.8f, 10.5f)
            horizontalLineTo(15.2f)
            curveTo(14.26f, 10.5f, 13.5f, 9.74f, 13.5f, 8.8f)
            verticalLineTo(6.2f)
            curveTo(13.5f, 5.26f, 14.26f, 4.5f, 15.2f, 4.5f)
            close()
        }
        // Bottom-left tile (outlined)
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(6.2f, 13.5f)
            horizontalLineTo(8.8f)
            curveTo(9.74f, 13.5f, 10.5f, 14.26f, 10.5f, 15.2f)
            verticalLineTo(17.8f)
            curveTo(10.5f, 18.74f, 9.74f, 19.5f, 8.8f, 19.5f)
            horizontalLineTo(6.2f)
            curveTo(5.26f, 19.5f, 4.5f, 18.74f, 4.5f, 17.8f)
            verticalLineTo(15.2f)
            curveTo(4.5f, 14.26f, 5.26f, 13.5f, 6.2f, 13.5f)
            close()
        }
        // Bottom-right tile (filled solid for signature focal weight)
        path(
            fill = SolidColor(Color.Black),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.1f,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(15.2f, 13.5f)
            horizontalLineTo(17.8f)
            curveTo(18.74f, 13.5f, 19.5f, 14.26f, 19.5f, 15.2f)
            verticalLineTo(17.8f)
            curveTo(19.5f, 18.74f, 18.74f, 19.5f, 17.8f, 19.5f)
            horizontalLineTo(15.2f)
            curveTo(14.26f, 19.5f, 13.5f, 18.74f, 13.5f, 17.8f)
            verticalLineTo(15.2f)
            curveTo(13.5f, 14.26f, 14.26f, 13.5f, 15.2f, 13.5f)
            close()
        }
    }.build()
}
