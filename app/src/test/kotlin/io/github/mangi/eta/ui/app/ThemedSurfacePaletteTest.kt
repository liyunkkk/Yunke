package io.github.mangi.eta.ui.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.DEFAULT_CUSTOM_ACCENT_HUE
import io.github.mangi.eta.data.model.normalizeCustomAccentHue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemedSurfacePaletteTest {
    @Test
    fun lightModeTintedPaletteLiftsCardsAbovePageAndKeepsSoftTint() {
        val dusk = deriveTintedSurfacePalette(AppearanceAccentColor.DUSK.seedColor(), isDark = false)
        assertTrue("pageBg should stay light and readable", dusk.pageBg.luminance() > 0.85f)
        assertTrue("cardBg should be brighter than pageBg", dusk.cardBg.luminance() > dusk.pageBg.luminance())
        assertTrue("bubbleBg should be deeper than pageBg", dusk.bubbleBg.luminance() < dusk.pageBg.luminance())
        assertNotEquals("pageBg should carry theme tint rather than flat pure white", Color.White, dusk.pageBg)
    }

    @Test
    fun darkModeTintedPaletteStepsUpFromCanvasToCardAndBubble() {
        val mist = deriveTintedSurfacePalette(AppearanceAccentColor.MIST.seedColor(), isDark = true, pureBlack = false)
        assertTrue("dark pageBg should stay deep", mist.pageBg.luminance() < 0.05f)
        assertTrue("dark cardBg should lift above pageBg", mist.cardBg.luminance() > mist.pageBg.luminance())
        assertTrue("dark bubbleBg should stand out above cardBg", mist.bubbleBg.luminance() > mist.cardBg.luminance())
        assertTrue("dark accent should be luminous for contrast", mist.accent.luminance() > 0.25f)
    }

    @Test
    fun pureBlackModePreservesTrueBlackCanvasWhileTintingCards() {
        val daiqing = deriveTintedSurfacePalette(AppearanceAccentColor.DAIQING.seedColor(), isDark = true, pureBlack = true)
        assertEquals(Color.Black, daiqing.pageBg)
        assertNotEquals(Color.Black, daiqing.cardBg)
        assertNotEquals(Color.Black, daiqing.bubbleBg)
    }

    @Test
    fun differentAccentSeedsProduceDistinctCanvasTints() {
        val mist = deriveTintedSurfacePalette(AppearanceAccentColor.MIST.seedColor(), isDark = false)
        val amber = deriveTintedSurfacePalette(AppearanceAccentColor.AMBER.seedColor(), isDark = false)
        assertNotEquals(mist.pageBg, amber.pageBg)
        assertTrue("amber light canvas should lean warmer (red > blue)", amber.pageBg.red > amber.pageBg.blue)
        assertTrue("mist light canvas should lean cooler (blue > red)", mist.pageBg.blue > mist.pageBg.red)
    }

    @Test
    fun customHueNormalizesAndResolvesEffectiveSeed() {
        assertEquals(DEFAULT_CUSTOM_ACCENT_HUE, normalizeCustomAccentHue(Float.NaN))
        assertEquals(350f, normalizeCustomAccentHue(-10f), 0.01f)
        assertEquals(30f, normalizeCustomAccentHue(390f), 0.01f)

        val systemColor = Color(0xFF123456)
        assertEquals(
            systemColor,
            resolveEffectiveAccentSeed(AppearanceSettings(accentColor = AppearanceAccentColor.SYSTEM), systemPrimary = systemColor),
        )
        assertEquals(
            customHueToSeedColor(140f),
            resolveEffectiveAccentSeed(AppearanceSettings(accentColor = AppearanceAccentColor.CUSTOM, customAccentHue = 140f)),
        )
    }
}
