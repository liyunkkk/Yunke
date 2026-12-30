package io.github.mangi.eta.agent.browser.ported.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserEngineCompatTest {

    @Test
    fun desktopUserAgentUsesLocalKernelChromeToken() {
        val defaultUa = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.6778.135 Safari/537.36",
            BrowserEngineCompat.desktopUserAgent(defaultUa),
        )
    }

    @Test
    fun desktopUserAgentFallsBackWithoutChromeToken() {
        assertTrue(BrowserEngineCompat.desktopUserAgent(null).contains("Chrome/134.0.0.0"))
        assertTrue(BrowserEngineCompat.desktopUserAgent("").contains("Chrome/134.0.0.0"))
        assertTrue(BrowserEngineCompat.desktopUserAgent("SomeOtherBrowser/1.0")
            .contains("Chrome/134.0.0.0"))
    }

    @Test
    fun mobileUserAgentStripsWebViewMarkers() {
        val defaultUa = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        val mobile = BrowserEngineCompat.mobileUserAgent(defaultUa)!!
        assertFalse(mobile.contains("; wv)"))
        assertFalse(mobile.contains("Version/4.0"))
        assertTrue(mobile.contains("Chrome/131.0.6778.135"))
        assertNull(BrowserEngineCompat.mobileUserAgent(null))
        assertNull(BrowserEngineCompat.mobileUserAgent("  "))
    }

    @Test
    fun desktopViewportMetaLocksWidthAndScale() {
        val script = BrowserEngineCompat.desktopViewportMetaScript(1280)
        assertTrue(script.contains("width=1280"))
        assertTrue(script.contains("user-scalable=no"))
        assertTrue(script.contains("maximum-scale=1.0"))
        // Out-of-range widths are clamped, never injected raw.
        assertTrue(BrowserEngineCompat.desktopViewportMetaScript(10).contains("width=320"))
        assertTrue(BrowserEngineCompat.desktopViewportMetaScript(99999).contains("width=4096"))
    }

    @Test
    fun externalAppSchemesAreClassified() {
        assertTrue(BrowserEngineCompat.isExternalAppScheme("intent://scan#Intent;scheme=zxing;end"))
        assertTrue(BrowserEngineCompat.isExternalAppScheme("taobao://item/123"))
        assertTrue(BrowserEngineCompat.isExternalAppScheme("tel:+8613800000000"))
        assertTrue(BrowserEngineCompat.isExternalAppScheme("market://details?id=x"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("https://example.com/"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("http://example.com/"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("about:blank"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("minis://workspace/a.html"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("blob:https://example.com/id"))
        assertFalse(BrowserEngineCompat.isExternalAppScheme(null))
        assertFalse(BrowserEngineCompat.isExternalAppScheme(""))
        assertFalse(BrowserEngineCompat.isExternalAppScheme("example.com/path"))
    }

    @Test
    fun externalSchemeLabelNeverEchoesUrl() {
        assertEquals("intent", BrowserEngineCompat.externalSchemeLabel("intent://x?token=secret"))
        assertEquals("external", BrowserEngineCompat.externalSchemeLabel(null))
        assertEquals("external", BrowserEngineCompat.externalSchemeLabel("not a url"))
    }
}
