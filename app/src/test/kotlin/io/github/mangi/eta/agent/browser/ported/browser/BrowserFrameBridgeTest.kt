package io.github.mangi.eta.agent.browser.ported.browser

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserFrameBridgeTest {

    @Test
    fun documentStartScriptIsReadOnlySnapshotOnly() {
        val script = BrowserFrameBridge.buildDocumentStartScript("__etaFrameBridge_test")
        assertTrue(script.contains("msg.cmd !== 'snapshot'"))
        assertTrue(script.contains("type: 'hello'"))
        // No write surface may exist in sub-frames: interaction stays on the
        // existing selector/coordinate paths under ChildBrowserPolicy.
        assertFalse(script.contains(".click()"))
        assertFalse(script.contains("requestSubmit"))
        assertFalse(script.contains("dispatchEvent"))
        assertFalse(script.contains("fill"))
        assertFalse(script.contains("set_checked"))
        assertFalse(script.contains("select_option"))
        // Sensitive fields contribute no name.
        assertTrue(script.contains("current-password"))
        assertFalse(script.contains("el.value"))
    }

    @Test
    fun parseIframeLayoutsSkipsDegenerateRects() {
        val array = JSONArray(
            """
            [{"src":"https://a.example/","origin":"https://a.example",
              "x":10,"y":20,"width":300,"height":80},
             {"src":"https://b.example/","origin":"https://b.example",
              "x":0,"y":0,"width":0,"height":80},
             {"src":"","origin":"","x":0,"y":0,"width":10,"height":0}]
            """.trimIndent(),
        )
        val layouts = BrowserFrameBridge.parseIframeLayouts(array)
        assertEquals(1, layouts.size)
        assertEquals("https://a.example", layouts[0].origin)
        assertEquals(300f, layouts[0].width)
        assertTrue(BrowserFrameBridge.parseIframeLayouts(null).isEmpty())
    }

    @Test
    fun scrollScriptIsInstantAndReportsMovement() {
        val script = BrowserUseJS.scroll(ScrollDirection.DOWN, 500, null)
        assertTrue(script.contains("behavior: 'instant'"))
        assertTrue(script.contains("moved"))
        assertTrue(script.contains("before"))
        assertTrue(script.contains("after"))
        // Inner scroll-container probe is retained.
        assertTrue(script.contains("overflowY"))
    }
}
