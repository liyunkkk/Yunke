package io.github.mangi.eta.ui.app

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.normalizeCustomAccentHue
import kotlin.math.abs

/** Shared roles for both UI skins, enabled only by the tinted-background switch. */
@Immutable
internal data class TintedSurfacePalette(
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val pageBg: Color,
    val backdrop: TintedPageBackdrop,
    val cardBg: Color,
    val sheetBg: Color,
    val subtleBg: Color,
    val strongestBg: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val bubbleBg: Color,
    val ink: Color,
    val mutedInk: Color,
    val faintInk: Color,
    val outline: Color,
    val fieldOutline: Color,
    val scrim: Color,
    val topBarButtonBg: Color,
    val chromeHairline: Color,
    val chromeShadow: Color,
    val cardFill: Color,
    val pillFill: Color,
    val codeBg: Color,
    val codeHeader: Color,
    val codeOutline: Color,
)

/** Legacy hue slider input; the DSH Go mode uses this sRGB seed as input to its OKLCH derivation. */
internal fun customHueToSeedColor(hueDegrees: Float): Color {
    val hue = normalizeCustomAccentHue(hueDegrees)
    val chroma = (1f - abs(2f * 0.45f - 1f)) * 0.52f
    val x = chroma * (1f - abs(((hue / 60f) % 2f) - 1f))
    val m = 0.45f - chroma * 0.5f
    val (r, g, b) = when {
        hue < 60f -> Triple(chroma, x, 0f)
        hue < 120f -> Triple(x, chroma, 0f)
        hue < 180f -> Triple(0f, chroma, x)
        hue < 240f -> Triple(0f, x, chroma)
        hue < 300f -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}

internal fun resolveEffectiveAccentSeed(
    appearance: AppearanceSettings,
    systemPrimary: Color? = null,
): Color = when (appearance.accentColor) {
    AppearanceAccentColor.SYSTEM -> systemPrimary ?: DshAccent.Mist.light.primary
    AppearanceAccentColor.CUSTOM -> customHueToSeedColor(appearance.customAccentHue)
    else -> appearance.accentColor.seedColor()
}

/** The base neutrals and surface layers match DSH Go v1.6.1 palette.dart and surfaces.dart. */
internal fun deriveTintedSurfacePalette(
    seed: Color,
    isDark: Boolean,
    pureBlack: Boolean = false,
    choice: AppearanceAccentColor? = null,
): TintedSurfacePalette {
    val accent = DshAccent.resolve(choice, seed)
    val tones = accent.tones(isDark)
    fun neutral(rgb: Long): Color = accent.neutral(Color(rgb))
    val oled = isDark && pureBlack
    val backdrop = if (oled) {
        TintedPageBackdrop(Color.Black, Color.Black, Color.Transparent, Color.Transparent)
    } else {
        TintedPageBackdrop(
            neutral(if (isDark) 0xFF1D222C else 0xFFEBF1FE),
            neutral(if (isDark) 0xFF1B1C23 else 0xFFF6F7FC),
            tones.glow.copy(alpha = if (isDark) 0.28f else 0.42f),
            tones.haze.copy(alpha = if (isDark) 0.24f else 0.38f),
        )
    }
    val shadow = neutral(if (isDark) 0xFF03060D else 0xFF0B152D)
    val lightRaised = neutral(0xFFFBFCFF)
    val smoke = neutral(0xFF292E39)
    return TintedSurfacePalette(
        accent = tones.primary,
        onAccent = tones.onPrimary,
        accentContainer = tones.container,
        onAccentContainer = tones.onContainer,
        pageBg = if (oled) Color.Black else neutral(if (isDark) 0xFF1C1F28 else 0xFFF0F4FD),
        backdrop = backdrop,
        cardBg = if (isDark) neutral(0xFF272C36) else lightRaised,
        sheetBg = neutral(if (isDark) 0xFF232832 else 0xFFF6F9FE),
        subtleBg = neutral(if (isDark) 0xFF2D323C else 0xFFE7EBF4),
        strongestBg = neutral(if (isDark) 0xFF343944 else 0xFFDFE4EE),
        secondary = neutral(if (isDark) 0xFFB3BED2 else 0xFF545E6F),
        secondaryContainer = if (isDark) Color(0x17FFFFFF) else neutral(0xFFE2E6F0),
        bubbleBg = tones.bubble,
        ink = neutral(if (isDark) 0xFFE6E9F0 else 0xFF1E232E),
        mutedInk = neutral(if (isDark) 0xFFB6BBC5 else 0xFF4F5562),
        faintInk = neutral(if (isDark) 0xFF9A9EA9 else 0xFF646974),
        outline = neutral(if (isDark) 0xFF343841 else 0xFFDCE0E8),
        fieldOutline = neutral(if (isDark) 0xFF737781 else 0xFF7E838D),
        scrim = if (isDark) Color.Black.copy(alpha = 0.48f) else neutral(0xFF0B111F).copy(alpha = 0.32f),
        topBarButtonBg = if (isDark) smoke.copy(alpha = 0.97f) else lightRaised.copy(alpha = 0.96f),
        chromeHairline = if (isDark) Color.White.copy(alpha = 0.09f) else shadow.copy(alpha = 0.08f),
        chromeShadow = shadow,
        cardFill = Color.White.copy(alpha = if (isDark) 0.05f else 0.62f),
        pillFill = Color.White.copy(alpha = if (isDark) 0.06f else 0.55f),
        codeBg = neutral(if (isDark) 0xFF14171E else 0xFFEDF0F6),
        codeHeader = neutral(if (isDark) 0xFF1A1E26 else 0xFFE7EBF3),
        codeOutline = neutral(if (isDark) 0xFF2F333A else 0xFFDBDEE5),
    )
}
