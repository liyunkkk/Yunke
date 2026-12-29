package io.github.mangi.eta.agent.browser.ported.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSnapshotEnhancementTest {

    private fun mark(ref: String, x: Float, y: Float, w: Float = 100f, h: Float = 40f) =
        BrowserMark(ref = ref, role = "button", name = ref, x = x, y = y,
            width = w, height = h, inViewport = true)

    @Test
    fun captureScriptIsBoundedAndRedactsSensitiveFields() {
        val script = BrowserSnapshotEnhancement.captureScript()
        assertTrue(script.contains("current-password"))
        assertTrue(script.contains("one-time-code"))
        assertTrue(script.contains("deadline"))
        assertTrue(script.contains("8000"))
        // Values are never collected, sensitive or otherwise.
        assertFalse(script.contains("el.value"))
    }

    @Test
    fun occlusionScriptSamplesNinePoints() {
        val script = BrowserSnapshotEnhancement.occlusionScript("#submit", null, null)
        assertTrue(script.contains("0.5, 0.15, 0.85"))
        assertTrue(script.contains("elementFromPoint"))
        assertTrue(script.contains("total_points: 9"))
    }

    @Test
    fun parseCaptureReadsMarksAndIframes() {
        val raw = """
            {"ok":true,"viewport_width":1280,"viewport_height":800,"total":2,
             "truncated":false,
             "elements":[
               {"ref":"e1","role":"button","name":"登录","x":10,"y":20,
                "width":80,"height":32,"in_viewport":true,"disabled":false,
                "sensitive":false},
               {"ref":"e2","role":"textbox","name":"","x":10,"y":60,
                "width":200,"height":32,"in_viewport":true,"disabled":true,
                "sensitive":true}],
             "iframes":[{"src":"https://captcha.example/widget","origin":"https://captcha.example",
                         "x":100,"y":200,"width":300,"height":80}]}
        """.trimIndent()
        val capture = BrowserSnapshotEnhancement.parseCapture(raw)!!
        assertEquals(1280, capture.viewportWidth)
        assertEquals(800, capture.viewportHeight)
        assertEquals(2, capture.marks.size)
        assertEquals("e1", capture.marks[0].ref)
        assertTrue(capture.marks[1].sensitive)
        assertEquals(1, capture.iframeLayouts.size)
        assertEquals(100f, capture.iframeLayouts[0].left)
        assertNull(BrowserSnapshotEnhancement.parseCapture(null))
        assertNull(BrowserSnapshotEnhancement.parseCapture("null"))
        assertNull(BrowserSnapshotEnhancement.parseCapture("""{"ok":false}"""))
        assertNull(BrowserSnapshotEnhancement.parseCapture("not json"))
    }

    @Test
    fun countMarksInRegionCountsOnlyVisibleCrop() {
        val marks = listOf(
            mark("e1", 0f, 0f),
            mark("e2", 600f, 400f),
            mark("e3", 1200f, 700f),
            mark("e4", 10f, 10f, w = 2f, h = 2f), // too small to draw
        )
        // Whole 1280x800 viewport: e1, e2, e3 drawn.
        assertEquals(3, BrowserSnapshotEnhancement.countMarksInRegion(marks, 1280, 800))
        // Top-left 640x400 crop: only e1 intersects.
        assertEquals(
            1,
            BrowserSnapshotEnhancement.countMarksInRegion(
                marks, 1280, 800, crop = intArrayOf(0, 0, 640, 400),
            ),
        )
        // Bottom-right crop: e2 (600..700, 400..440) and e3 intersect.
        assertEquals(
            2,
            BrowserSnapshotEnhancement.countMarksInRegion(
                marks, 1280, 800, crop = intArrayOf(640, 400, 640, 400),
            ),
        )
        assertEquals(0, BrowserSnapshotEnhancement.countMarksInRegion(marks, 0, 800))
    }

    @Test
    fun formatMarksShowsRefsRolesAndFrames() {
        val text = BrowserSnapshotEnhancement.formatMarks(
            listOf(
                mark("e1", 640f, 400f),
                BrowserMark(ref = "f1:e1", role = "checkbox", name = "verify",
                    x = 110f, y = 210f, width = 24f, height = 24f,
                    inViewport = true, frameId = "f1",
                    frameOrigin = "https://captcha.example"),
            ),
        )
        assertTrue(text.contains("[e1] button"))
        assertTrue(text.contains("@640,400"))
        assertTrue(text.contains("[f1:e1] checkbox"))
        assertTrue(text.contains("frame=f1"))
        assertEquals("", BrowserSnapshotEnhancement.formatMarks(emptyList()))
    }

    @Test
    fun mergeMarksCapsTotal() {
        val top = (1..50).map { mark("e$it", 0f, 0f) }
        val frames = (1..50).map { mark("f1:e$it", 0f, 0f) }
        assertEquals(
            BrowserSnapshotEnhancement.MAX_MARKS,
            BrowserSnapshotEnhancement.mergeMarks(top, frames).size,
        )
    }
}
