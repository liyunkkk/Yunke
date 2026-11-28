package io.github.mangi.eta.ui.app

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.normalizeCustomAccentHue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * DSH Go 风格的同色系微染全局色板。
 *
 * 仅在用户主动开启「全局背景跟随主题色」时通过 [LocalTintedSurfacePalette] 注入；
 * 关闭时该 Local 为 null，全 App 严格保持现有默认纯白 / 中性深灰底色。
 */
@Immutable
internal data class TintedSurfacePalette(
    val accent: Color,
    val onAccent: Color,
    val pageBg: Color,
    val cardBg: Color,
    val subtleBg: Color,
    val bubbleBg: Color,
    val outline: Color,
    val topBarButtonBg: Color,
)

/**
 * 将自定义色相（0f..360f）映射为耐看、对比度适中的主题种子色。
 */
internal fun customHueToSeedColor(hueDegrees: Float): Color =
    hslColor(normalizeCustomAccentHue(hueDegrees), saturation = 0.52f, lightness = 0.45f)

/**
 * 解析当前外观配置对应的主题种子色。
 *
 * `SYSTEM` 时优先取传入的系统动态色 [systemPrimary]，不可用时回落默认雾蓝 / 蓝色基准。
 */
internal fun resolveEffectiveAccentSeed(
    appearance: AppearanceSettings,
    systemPrimary: Color? = null,
): Color = when (appearance.accentColor) {
    AppearanceAccentColor.SYSTEM -> systemPrimary ?: Color(0xFF3482FF)
    AppearanceAccentColor.CUSTOM -> customHueToSeedColor(appearance.customAccentHue)
    else -> appearance.accentColor.seedColor()
}

/**
 * 由主题种子色与明暗模式派生一套低饱和、高对比度的全局微染表面色阶。
 *
 * 浅色模式生成微带色温的柔和纸感底色 + 近白微染浮起卡片；
 * 深色模式生成深调微染氛围底色 + 分层卡片；开启 [pureBlack] 时主画布保持纯黑 `#000000`，
 * 仅卡片、气泡与按钮保留细腻主题微染。
 */
internal fun deriveTintedSurfacePalette(
    seed: Color,
    isDark: Boolean,
    pureBlack: Boolean = false,
): TintedSurfacePalette {
    val (h, s, l) = rgbToHsl(seed.red, seed.green, seed.blue)
    return if (!isDark) {
        val accent = hslColor(h, s.coerceIn(0.08f, 0.72f), l.coerceIn(0.36f, 0.50f))
        val onAccent = if (accent.luminance() > 0.5f) Color(0xE6000000) else Color.White
        val pageBg = hslColor(h, (s * 0.48f).coerceIn(0f, 0.32f), 0.962f)
        val cardBg = hslColor(h, (s * 0.25f).coerceIn(0f, 0.18f), 0.992f)
        val subtleBg = hslColor(h, (s * 0.42f).coerceIn(0f, 0.26f), 0.932f)
        val bubbleBg = hslColor(h, (s * 0.54f).coerceIn(0.08f, 0.38f), 0.902f)
        val outline = hslColor(h, (s * 0.28f).coerceIn(0f, 0.22f), 0.855f)
        TintedSurfacePalette(
            accent = accent,
            onAccent = onAccent,
            pageBg = pageBg,
            cardBg = cardBg,
            subtleBg = subtleBg,
            bubbleBg = bubbleBg,
            outline = outline,
            topBarButtonBg = cardBg.copy(alpha = 0.86f),
        )
    } else {
        val accent = hslColor(h, (s * 0.92f).coerceIn(0.16f, 0.72f), 0.68f)
        val onAccent = if (accent.luminance() > 0.5f) Color(0xE6000000) else Color.White
        val pageBg = if (pureBlack) {
            Color.Black
        } else {
            hslColor(h, (s * 0.34f).coerceIn(0f, 0.22f), 0.082f)
        }
        val cardBg = if (pureBlack) {
            hslColor(h, (s * 0.26f).coerceIn(0f, 0.18f), 0.095f)
        } else {
            hslColor(h, (s * 0.30f).coerceIn(0f, 0.20f), 0.132f)
        }
        val subtleBg = if (pureBlack) {
            hslColor(h, (s * 0.28f).coerceIn(0f, 0.20f), 0.125f)
        } else {
            hslColor(h, (s * 0.32f).coerceIn(0f, 0.22f), 0.162f)
        }
        val bubbleBg = if (pureBlack) {
            hslColor(h, (s * 0.40f).coerceIn(0.08f, 0.30f), 0.185f)
        } else {
            hslColor(h, (s * 0.42f).coerceIn(0.08f, 0.32f), 0.225f)
        }
        val outline = hslColor(h, (s * 0.24f).coerceIn(0f, 0.18f), 0.24f)
        val topBtnBase = if (pureBlack) {
            hslColor(h, (s * 0.22f).coerceIn(0f, 0.16f), 0.13f)
        } else {
            hslColor(h, (s * 0.28f).coerceIn(0f, 0.18f), 0.165f)
        }
        TintedSurfacePalette(
            accent = accent,
            onAccent = onAccent,
            pageBg = pageBg,
            cardBg = cardBg,
            subtleBg = subtleBg,
            bubbleBg = bubbleBg,
            outline = outline,
            topBarButtonBg = topBtnBase.copy(alpha = 0.80f),
        )
    }
}

private data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

private fun rgbToHsl(r: Float, g: Float, b: Float): Hsl {
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val l = (maxC + minC) * 0.5f
    if (delta <= 1e-6f) return Hsl(0f, 0f, l)
    val s = if (l > 0.5f) delta / (2f - maxC - minC) else delta / (maxC + minC)
    val rawHue = when (maxC) {
        r -> ((g - b) / delta) + (if (g < b) 6f else 0f)
        g -> ((b - r) / delta) + 2f
        else -> ((r - g) / delta) + 4f
    }
    return Hsl((rawHue * 60f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslColor(hueDegrees: Float, saturation: Float, lightness: Float): Color {
    val h = normalizeCustomAccentHue(hueDegrees)
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
    val m = l - c * 0.5f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}
