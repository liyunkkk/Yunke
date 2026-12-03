package io.github.mangi.eta.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceAccentColor
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w480dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TintedBackdropDrawTest {
    @get:Rule val compose = createComposeRule()

    @Test fun duskCornerLightsMatchReferenceAndRespectDisabledAndOledModes() {
        val seed = AppearanceAccentColor.DUSK.seedColor()
        val light = deriveTintedSurfacePalette(seed, isDark = false, choice = AppearanceAccentColor.DUSK).backdrop
        val oled = deriveTintedSurfacePalette(seed, isDark = true, pureBlack = true, choice = AppearanceAccentColor.DUSK).backdrop
        val state = mutableStateOf<TintedPageBackdrop?>(light)
        val neutral = Color(0xFFF5F5F7)
        compose.setContent {
            Box(Modifier.size(324.dp, 720.dp).background(neutral).drawTintedBackdrop(state.value).testTag("tint-frame"))
        }
        fun pixels() = compose.onNodeWithTag("tint-frame").captureToImage().toPixelMap()
        val dusk = pixels()
        // 324 x 720 has the same aspect ratio as the 1080 x 2400 reference.
        assertNear(Color(0xFFEBE8F7), dusk[4, 4])
        assertNear(Color(0xFFE0DAF0), dusk[298, 4])
        assertNear(Color(0xFFF1E4ED), dusk[4, 717])
        assertNear(Color(0xFFF7F2F7), dusk[317, 717])
        compose.runOnIdle { state.value = null }
        assertEquals(neutral, pixels()[298, 4])
        compose.runOnIdle { state.value = oled }
        assertEquals(Color.Black, pixels()[298, 4])
        assertEquals(Color.Black, pixels()[4, 717])
    }

    private fun assertNear(expected: Color, actual: Color) {
        // Reference JPEG and Skia rasterization can round each channel differently.
        assertTrue("expected $expected within 4 channels of $actual",
            abs(expected.red - actual.red) <= 4f / 255f &&
                abs(expected.green - actual.green) <= 4f / 255f &&
                abs(expected.blue - actual.blue) <= 4f / 255f)
    }
}
