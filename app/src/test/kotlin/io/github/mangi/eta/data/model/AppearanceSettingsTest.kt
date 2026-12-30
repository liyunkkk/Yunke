package io.github.mangi.eta.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {
    @Test
    fun defaultsMatchPreferredAppearance() {
        val settings = AppearanceSettings()

        assertEquals(AppearanceThemeMode.LIGHT, settings.themeMode)
        assertEquals(AppearancePaletteStyle.NEUTRAL, settings.paletteStyle)
        assertEquals(AppearanceAccentColor.SYSTEM, settings.accentColor)
        assertFalse(settings.tintedBackgroundEnabled)
        assertEquals(DEFAULT_CUSTOM_ACCENT_HUE, settings.customAccentHue)
        assertFalse(settings.monetEnabled)
        assertTrue(settings.blurEnabled)
        assertEquals(AppearanceTopBarBlurStyle.GAUSSIAN, settings.topBarBlurStyle)
        assertTrue(settings.swipeDismissEnabled)
        assertEquals(false, settings.predictiveBackEnabled)
        assertEquals(DEFAULT_INTERFACE_SCALE, settings.interfaceScale)
        assertEquals(AppearanceAppIcon.PEARL, settings.appIcon)
    }

    @Test
    fun invalidPersistedEnumsFallBackToStableDefaults() {
        assertEquals(AppearanceThemeMode.LIGHT, AppearanceThemeMode.fromPersistedValue("unknown"))
        assertEquals(AppearancePaletteStyle.NEUTRAL, AppearancePaletteStyle.fromPersistedValue(null))
        assertEquals(AppearanceAccentColor.SYSTEM, AppearanceAccentColor.fromPersistedValue(""))
        assertEquals(
            AppearanceTopBarBlurStyle.GAUSSIAN,
            AppearanceTopBarBlurStyle.fromPersistedValue("future_style"),
        )
        assertEquals(AppearanceAppIcon.PEARL, AppearanceAppIcon.fromPersistedValue(null))
        assertEquals(AppearanceAppIcon.PEARL, AppearanceAppIcon.fromPersistedValue(""))
        assertEquals(AppearanceAppIcon.PEARL, AppearanceAppIcon.fromPersistedValue("unknown"))
        assertEquals(AppearanceAppIcon.OBSIDIAN, AppearanceAppIcon.fromPersistedValue("obsidian"))
        assertEquals(AppearanceAppIcon.PEARL, AppearanceAppIcon.fromPersistedValue("pearl"))
        assertEquals(AppearanceAppIcon.INDIGO, AppearanceAppIcon.fromPersistedValue("indigo"))
    }

    @Test
    fun interfaceScaleIsFiniteAndClamped() {
        assertEquals(MIN_INTERFACE_SCALE, normalizeInterfaceScale(0.2f))
        assertEquals(MAX_INTERFACE_SCALE, normalizeInterfaceScale(2f))
        assertEquals(DEFAULT_INTERFACE_SCALE, normalizeInterfaceScale(Float.NaN))
        assertEquals(DEFAULT_INTERFACE_SCALE, normalizeInterfaceScale(Float.POSITIVE_INFINITY))
        assertEquals(0.95f, normalizeInterfaceScale(0.95f))
    }
}
