package io.github.mangi.eta.ui.components.coui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CenteredTopBarLayoutTest {
    @Test
    fun symmetricButtonsPlaceTitleDeadCenterOfScreen() {
        val totalWidth = 1080
        val startInset = 180
        val endInset = 180
        val maxWidth = computeCenteredTopBarTitleMaxWidth(totalWidth, startInset, endInset)
        assertEquals(720, maxWidth)

        val measured = 300
        val x = computeCenteredTopBarTitleX(totalWidth, startInset, endInset, measured)
        assertEquals(390, x)
        assertEquals(totalWidth - (x + measured), x)
    }

    @Test
    fun asymmetricRightActionsStillKeepShortTitleCenteredWithoutCollision() {
        val totalWidth = 1080
        val startInset = 180
        val endInset = 320
        val maxWidth = computeCenteredTopBarTitleMaxWidth(totalWidth, startInset, endInset)
        assertEquals(440, maxWidth)

        val measured = 260
        val x = computeCenteredTopBarTitleX(totalWidth, startInset, endInset, measured)
        assertEquals(410, x)
        assertTrue(x >= startInset)
        assertTrue(x + measured <= totalWidth - endInset)
    }

    @Test
    fun narrowWindowFallsBackToAvailableSlotWithoutDisappearing() {
        val totalWidth = 600
        val startInset = 140
        val endInset = 280
        val maxWidth = computeCenteredTopBarTitleMaxWidth(totalWidth, startInset, endInset)
        // Symmetric would be 40px, whereas available is 180px: fallback preserves full 180px.
        assertEquals(180, maxWidth)

        val measured = 160
        val x = computeCenteredTopBarTitleX(totalWidth, startInset, endInset, measured)
        assertTrue(x >= startInset)
        assertTrue(x + measured <= totalWidth - endInset)
    }
}
