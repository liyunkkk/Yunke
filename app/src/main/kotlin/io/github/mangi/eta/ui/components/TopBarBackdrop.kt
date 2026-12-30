package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceTopBarBlurStyle
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.app.LocalTintedSurfacePalette
import io.github.mangi.eta.ui.app.LocalTopBarBlurStyle
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun rememberTopBarBackdrop(surfaceColor: Color = MiuixTheme.colorScheme.surface): LayerBackdrop? {
    if (!LocalBlurEnabled.current || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }
}

@Composable
internal fun TopBarBackdrop(
    backdrop: LayerBackdrop?,
    content: @Composable () -> Unit,
) {
    val surfaceColor = LocalTintedSurfacePalette.current?.backdrop?.top ?: MiuixTheme.colorScheme.surface
    val modifier = when {
        backdrop == null -> Modifier.background(surfaceColor)
        LocalTopBarBlurStyle.current == AppearanceTopBarBlurStyle.PROGRESSIVE -> {
            Modifier.progressiveTextureBlur(
                backdrop = backdrop,
                shape = RectangleShape,
                gradient = ProgressiveBlur.Top.copy(curve = 2.2f),
                blurRadius = ProgressiveTopBarBlurRadius,
                colors = BlurColors(
                    blendColors = listOf(
                        BlendColorEntry(surfaceColor.copy(alpha = ProgressiveTopBarSurfaceAlpha)),
                    ),
                ),
            )
        }
        else -> {
            Modifier.textureBlur(
                backdrop = backdrop,
                shape = RectangleShape,
                blurRadius = TopBarBlurRadius,
                colors = BlurColors(
                    blendColors = listOf(
                        BlendColorEntry(surfaceColor.copy(alpha = TopBarSurfaceAlpha)),
                    ),
                ),
            )
        }
    }
    Box(modifier = modifier) { content() }
}

internal fun Modifier.captureForTopBar(backdrop: LayerBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop)

@Composable
internal fun topBarContainerColor(backdrop: LayerBackdrop?): Color =
    if (backdrop == null) {
        LocalTintedSurfacePalette.current?.backdrop?.top ?: MiuixTheme.colorScheme.surface
    } else {
        Color.Transparent
    }

/**
 * 聊天首页专用的顶部渐进毛玻璃模糊容器：
 * - 支持 RuntimeShader 且开启模糊时，对后方滚入顶栏的消息做自上而下的渐进模糊，
 *   并叠加随主题底色联动的柔和竖向渐变遮罩（顶部护眼清晰、下缘无硬切边）。
 * - 不支持模糊或关闭模糊开关时，自动回落为同配色的平滑渐隐底色。
 */
@Composable
internal fun ChatHomeTopBarBackdrop(
    backdrop: LayerBackdrop?,
    surfaceColor: Color,
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    val solidBg = surfaceColor.copy(alpha = 1f)
    val tinted = LocalTintedSurfacePalette.current != null
    val scrimStops = remember(solidBg, isDark, backdrop != null, tinted) {
        if (backdrop != null && tinted) {
            // The captured layer already has the tinted backdrop; a solid scrim would wash out its corner glows.
            arrayOf(0f to solidBg.copy(alpha = 0.12f), 1f to solidBg.copy(alpha = 0f))
        } else if (backdrop != null) {
            val topAlpha = if (isDark) 0.84f else 0.80f
            val midAlpha = if (isDark) 0.56f else 0.50f
            val lowAlpha = if (isDark) 0.18f else 0.16f
            arrayOf(
                0f to solidBg.copy(alpha = topAlpha),
                0.50f to solidBg.copy(alpha = midAlpha),
                0.82f to solidBg.copy(alpha = lowAlpha),
                1f to solidBg.copy(alpha = 0f),
            )
        } else {
            arrayOf(
                0f to solidBg,
                0.76f to solidBg.copy(alpha = 0.94f),
                1f to solidBg.copy(alpha = 0f),
            )
        }
    }
    val blurModifier = if (backdrop != null) {
        Modifier.progressiveTextureBlur(
            backdrop = backdrop,
            shape = RectangleShape,
            gradient = ProgressiveBlur.Top.copy(curve = 2.0f),
            blurRadius = ChatHomeTopBarBlurRadius,
            colors = BlurColors(
                blendColors = if (tinted) emptyList() else listOf(
                    BlendColorEntry(
                        solidBg.copy(alpha = if (isDark) ChatHomeTopBarDarkBlendAlpha else ChatHomeTopBarLightBlendAlpha),
                    ),
                ),
            ),
        )
    } else {
        Modifier
    }
    Box(
        modifier = blurModifier.drawBehind {
            val totalHeight = size.height + ChatHomeTopBarFadeExtension.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = scrimStops,
                    startY = 0f,
                    endY = totalHeight,
                ),
                size = Size(size.width, totalHeight),
            )
        },
    ) {
        content()
    }
}

private const val TopBarBlurRadius = 25f
private const val TopBarSurfaceAlpha = 0.8f
private const val ProgressiveTopBarBlurRadius = 10f
private const val ProgressiveTopBarSurfaceAlpha = 0.3f
private const val ChatHomeTopBarBlurRadius = 18f
private const val ChatHomeTopBarLightBlendAlpha = 0.22f
private const val ChatHomeTopBarDarkBlendAlpha = 0.24f
private val ChatHomeTopBarFadeExtension = 16.dp
