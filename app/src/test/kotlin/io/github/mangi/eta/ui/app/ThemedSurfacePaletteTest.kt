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
    fun duskUsesDshGoPresetNotAnApproximationOfTheOldYunkePurple() {
        val choice = AppearanceAccentColor.DUSK
        val light = deriveTintedSurfacePalette(choice.seedColor(), isDark = false, choice = choice)
        assertEquals(Color(0xFF726291), light.accent)
        assertEquals(Color(0xFFF1EFFB), light.backdrop.top)
        assertEquals(Color(0xFFF8F6FA), light.backdrop.bottom)
        assertEquals(Color(0xFFC8BDE1).copy(alpha = 0.42f), light.backdrop.upperGlow)
        assertEquals(Color(0xFFE6C7D7).copy(alpha = 0.38f), light.backdrop.lowerGlow)
        assertEquals(Color(0xFFE6E1F1), light.bubbleBg)
        assertEquals(Color(0xFF24212B), light.ink)
        assertEquals(Color(0xFFF0EFF5), light.codeBg)
        assertEquals(Color(0xFFEBEAF1), light.codeHeader)
        val dark = deriveTintedSurfacePalette(choice.seedColor(), isDark = true, choice = choice)
        assertEquals(Color(0xFF22212A), dark.backdrop.top)
        assertEquals(Color(0xFF1E1B21), dark.backdrop.bottom)
        assertEquals(Color(0xFFB8ABD2), dark.accent)
        assertEquals(Color(0xFF332F3B), dark.bubbleBg)
    }

    @Test
    fun customColorUsesTheSameChromaAndContrastRules() {
        val seed = Color(0xFF674FA3)
        val light = deriveTintedSurfacePalette(seed, isDark = false)
        assertEquals(Color(0xFFF1EFFA), light.backdrop.top)
        assertEquals(Color(0xFFE5E0FB), light.bubbleBg)
        assertEquals(Color(0xFFE2C7E1).copy(alpha = 0.38f), light.backdrop.lowerGlow)
        val dark = deriveTintedSurfacePalette(seed, isDark = true)
        assertEquals(Color(0xFFAA9BDF), dark.accent)
        for (palette in listOf(light, dark)) {
            val a = palette.accent.luminance()
            val b = palette.onAccent.luminance()
            assertTrue((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
        }
    }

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
