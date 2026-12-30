// Scoped port of Mangi-11/Eta ec8d78c5 + 039a1356 + 608cb4c7 (Browser Use
// engine) onto YuNke's OpenMinis-derived browser stack. Stage UI and the
// second VirtualDisplay stack are deliberately not ported; see
// patches/batchB-report.md. All androidx.webkit calls are feature-detected
// and degrade to the pre-existing evaluateJavascript behaviour.
package io.github.mangi.eta.agent.browser.ported.browser

import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.util.Locale

/**
 * User-agent / Client-Hints / viewport-meta / external-scheme helpers shared
 * by every agent tab (parent and research child alike).
 *
 * The desktop UA keeps YuNke's existing X11/Linux identity (the upstream
 * macOS identity would contradict the Client Hints we can truthfully send),
 * but the Chrome token now comes from the device's real WebView kernel
 * instead of a hardcoded version that drifts away from the engine and is
 * trivially fingerprintable as fake.
 */
internal object BrowserEngineCompat {

    /** Fallback only when the platform default UA carries no Chrome token. */
    private const val FALLBACK_CHROME_TOKEN = "Chrome/134.0.0.0"

    private val CHROME_TOKEN_REGEX = Regex("""Chrome/\d+(?:\.\d+){0,3}""")

    /** Schemes the agent WebView may load itself; anything else is external. */
    private val INTERNAL_SCHEMES = setOf(
        "http", "https", "about", "data", "blob", "javascript", "minis", "file",
    )

    fun chromeToken(defaultUserAgent: String?): String =
        defaultUserAgent?.let { CHROME_TOKEN_REGEX.find(it)?.value } ?: FALLBACK_CHROME_TOKEN

    /** Desktop UA with the local kernel's Chrome version. Pure; unit-tested. */
    fun desktopUserAgent(defaultUserAgent: String?): String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "${chromeToken(defaultUserAgent)} Safari/537.36"

    /**
     * Mobile UA derived from the platform default: drop the `; wv)` WebView
     * marker and the legacy `Version/4.0` token so mobile sites do not treat
     * the tab as a crippled embedded browser, and guarantee a Chrome token.
     * Returns null when there is no usable default (caller keeps its UA).
     */
    fun mobileUserAgent(defaultUserAgent: String?): String? {
        val raw = defaultUserAgent?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val cleaned = raw
            .replace("; wv)", ")")
            .replace("Version/4.0 ", "")
            .trim()
        if (cleaned.isEmpty()) return null
        return if (cleaned.contains("Chrome/")) cleaned
        else cleaned + " ${chromeToken(raw)} Mobile Safari/537.36"
    }

    /**
     * Apply [profile]'s UA string plus matching Client Hints metadata.
     * A custom UA is applied verbatim and its hints are left untouched (we
     * cannot know what identity the user is claiming). Client Hints are
     * feature-detected; unsupported WebViews simply keep the UA string.
     * Must be called on the main thread (WebView settings).
     */
    fun applyUserAgent(webView: WebView, profile: UserAgentProfile, customUA: String? = null) {
        val settings = webView.settings
        if (profile == UserAgentProfile.CUSTOM) {
            if (!customUA.isNullOrEmpty()) settings.userAgentString = customUA
            return
        }
        val defaultUa = runCatching { WebSettings.getDefaultUserAgent(webView.context) }
            .getOrNull()
        settings.userAgentString = when (profile) {
            UserAgentProfile.DESKTOP_CHROME -> desktopUserAgent(defaultUa)
            UserAgentProfile.MOBILE_CHROME ->
                mobileUserAgent(defaultUa) ?: profile.userAgentString
            UserAgentProfile.CUSTOM -> customUA
        }
        applyClientHints(settings, desktop = profile == UserAgentProfile.DESKTOP_CHROME)
    }

    private fun applyClientHints(settings: WebSettings, desktop: Boolean) {
        runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
            val existing = WebSettingsCompat.getUserAgentMetadata(settings)
            val builder = UserAgentMetadata.Builder(existing).setMobile(!desktop)
            if (desktop) {
                // Matches the X11/Linux desktop UA string above.
                builder.setPlatform("Linux")
                builder.setArchitecture("x86")
                builder.setBitness(64)
                builder.setModel("")
                runCatching {
                    builder.setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_DESKTOP))
                }
            } else {
                builder.setPlatform("Android")
                runCatching {
                    builder.setFormFactors(listOf(UserAgentMetadata.FORM_FACTOR_MOBILE))
                }
            }
            WebSettingsCompat.setUserAgentMetadata(settings, builder.build())
        }
    }

    /** Off-screen pre-raster for detached tabs, when the WebView supports it. */
    fun applyOffscreenPreRaster(webView: WebView) {
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
                WebSettingsCompat.setOffscreenPreRaster(webView.settings, true)
            }
        }
    }

    /** True when DocumentStartJS + WebMessageListener are both available. */
    fun frameBridgeSupported(): Boolean = runCatching {
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }.getOrDefault(false)

    /**
     * Desktop viewport lock script (039a1356/608cb4c7): pin the layout width
     * to the agent viewport and disable page scaling so responsive sites lay
     * out at the full desktop width instead of collapsing to the device CSS
     * width on high-density phones. Injected after page finish in desktop
     * profile only; mobile pages keep their own viewport declaration.
     */
    fun desktopViewportMetaScript(cssWidth: Int): String {
        val width = cssWidth.coerceIn(320, 4096)
        val content = "width=$width, initial-scale=1.0, minimum-scale=1.0, " +
            "maximum-scale=1.0, user-scalable=no"
        return """
            (function() {
              try {
                var head = document.head || document.documentElement;
                if (!head) return;
                var meta = document.querySelector('meta[name="viewport"]');
                if (!meta) {
                  meta = document.createElement('meta');
                  meta.setAttribute('name', 'viewport');
                  head.appendChild(meta);
                }
                if (meta.getAttribute('content') !== '$content') {
                  meta.setAttribute('content', '$content');
                }
              } catch (_) {}
            })();
        """.trimIndent()
    }

    /**
     * True for external-app deep links (`intent://`, `taobao://`, `tel:`, …)
     * that must never silently pull the user out of the agent browser.
     * Pure string classification; no URL is echoed back to the model beyond
     * the scheme label (deep links can carry tokens in the query).
     */
    fun isExternalAppScheme(url: String?): Boolean {
        val scheme = schemeOf(url) ?: return false
        return scheme !in INTERNAL_SCHEMES
    }

    /** Short scheme label safe to report to the model, e.g. `intent`. */
    fun externalSchemeLabel(url: String?): String =
        schemeOf(url)?.take(32)?.ifBlank { null } ?: "external"

    private fun schemeOf(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val colon = raw.indexOf(':')
        if (colon <= 0) return null
        val candidate = raw.substring(0, colon)
        if (!candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
            return null
        }
        if (!candidate.first().isLetter()) return null
        return candidate.lowercase(Locale.ROOT)
    }
}
