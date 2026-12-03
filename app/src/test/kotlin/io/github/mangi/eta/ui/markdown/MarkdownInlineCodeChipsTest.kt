package io.github.mangi.eta.ui.markdown

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownInlineCodeChipsTest {
    @Test fun longInlineCodeWrapsAsSelectableTextWithOneChipPerLine() {
        val code = "proot-distro login ubuntu --shared-tmp --no-kill-on-exit"
        val source = "普通正文 **局部强调**，用 `$code` 然后继续阅读。"
        val parser = DocumentGfmParserSession()
        val live = parser.parse(source, isComplete = false).document.blocks.single() as MarkdownParagraph
        val finished = parser.parse(source, isComplete = true).document.blocks.single() as MarkdownParagraph
        val reopened = DocumentGfmParserSession().parse(source, isComplete = true)
            .document.blocks.single() as MarkdownParagraph
        assertEquals(finished.text, live.text)
        assertEquals(finished.text, reopened.text)
        val text = finished.text
        val chip = text.getStringAnnotations(DOCUMENT_INLINE_CODE_TAG, 0, text.length).single()
        assertEquals(code, text.text.substring(chip.start, chip.end).trim())
        assertTrue(text.spanStyles.any { it.start == chip.start && it.end == chip.end && it.item.fontFamily == FontFamily.Monospace })
        assertFalse(text.spanStyles.any { it.start == 0 && it.item.fontWeight == FontWeight.SemiBold })

        val body = chatMarkdownBodyStyle(MarkdownTone.Answer, Color.Black)
        assertEquals(FontWeight.Normal, body.fontWeight)
        assertEquals(16.sp, body.fontSize)
        assertEquals(26.sp, body.lineHeight)
        for (scale in listOf(1f, 1.3f)) {
            val measurer = TextMeasurer(
                defaultFontFamilyResolver = createFontFamilyResolver(RuntimeEnvironment.getApplication()),
                defaultDensity = Density(1f, scale),
                defaultLayoutDirection = LayoutDirection.Ltr,
            )
            val layout = measurer.measure(text, body, constraints = Constraints(maxWidth = 174))
            val bounds = layout.inlineCodeChipBounds(listOf(chip), horizontalPadding = 1f, verticalInset = 3f)
            assertTrue(bounds.size > 1)
            assertTrue(bounds.all { it.left >= 0f && it.right <= layout.size.width && it.width > 0f && it.height > 0f })
            assertTrue(bounds.zipWithNext().all { (first, next) -> first.bottom < next.top })
        }
    }

    @Test fun closingBacktickDoesNotChangeChipRangeAtEndOfParagraph() {
        val parser = DocumentGfmParserSession()
        val live = parser.parse("运行 `proot-distro", isComplete = false).document.blocks.single() as MarkdownParagraph
        val done = parser.parse("运行 `proot-distro`", isComplete = true).document.blocks.single() as MarkdownParagraph
        assertEquals(done.text, live.text)
        val chip = done.text.getStringAnnotations(DOCUMENT_INLINE_CODE_TAG, 0, done.text.length).single()
        assertEquals("proot-distro", done.text.text.substring(chip.start, chip.end).trim())
    }
}
