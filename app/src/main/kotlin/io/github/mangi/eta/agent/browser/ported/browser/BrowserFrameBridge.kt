// Scoped port of Mangi-11/Eta ec8d78c5 cross-origin iframe aggregation,
// narrowed to YuNke's security boundary: READ-ONLY snapshot collection.
// Upstream's sub-frame click/fill/select commands are deliberately not
// ported — they would add a write surface the ChildBrowserPolicy whitelist
// never granted. Interaction with frame elements still goes through the
// existing coordinate click/type paths using the mapped top-frame coords.
package io.github.mangi.eta.agent.browser.ported.browser

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * DocumentStartJS + WebMessageListener bridge that aggregates interactive
 * elements from cross-origin sub-frames (captcha widgets, embedded players)
 * which the top frame cannot read directly.
 *
 * Security posture:
 * - Feature-detected; unsupported WebViews degrade to top-frame snapshots.
 * - The injected script carries no secret and exposes no privileged API: it
 *   can only answer a snapshot request. Native requests carry an unguessable
 *   per-request id sent solely over that frame's reply proxy, and responses
 *   without a pending id are dropped. A hostile frame can therefore only
 *   pollute its own snapshot entries — page content is untrusted anyway and
 *   is never treated as instructions.
 * - Frame origin is taken from the platform-reported source origin, not
 *   from anything the page claims. Message size, frame count and elements
 *   per frame are all capped; sensitive fields contribute no name/value.
 * - Main-frame navigation invalidates every sub-frame channel.
 */
internal class BrowserFrameBridge {

    private data class SubFrameChannel(
        val frameId: String,
        val origin: String,
        val frameHref: String,
        val replyProxy: JavaScriptReplyProxy,
        val generation: Long,
    )

    /** Random per-tab object name; collision avoidance, not a secret. */
    private val bridgeObjectName: String = run {
        val bytes = ByteArray(6).also { SecureRandom().nextBytes(it) }
        "__etaFrameBridge_" + bytes.joinToString("") { "%02x".format(it) }
    }
    private val frameSequence = AtomicInteger(0)
    private val generation = AtomicLong(1L)
    private val subFrames = ConcurrentHashMap<String, SubFrameChannel>()
    private val pendingRequests = ConcurrentHashMap<String, CompletableFuture<JSONObject>>()

    @Volatile
    var attached: Boolean = false
        private set

    /** Attach on the main thread. Safe to call repeatedly; no-op if unsupported. */
    fun attachOnMain(view: WebView) {
        if (attached) return
        if (!BrowserEngineCompat.frameBridgeSupported()) return
        runCatching {
            WebViewCompat.addWebMessageListener(
                view,
                bridgeObjectName,
                setOf("*"),
            ) { _, message, sourceOrigin, isMainFrame, replyProxy ->
                if (!isMainFrame) {
                    handleSubFrameMessage(message.data, sourceOrigin, replyProxy)
                }
            }
            WebViewCompat.addDocumentStartJavaScript(
                view,
                buildDocumentStartScript(bridgeObjectName),
                setOf("*"),
            )
            attached = true
        }
    }

    /** Invalidate sub-frame channels when the main frame navigates. */
    fun onMainNavigationStarted() {
        generation.incrementAndGet()
        subFrames.clear()
        val iterator = pendingRequests.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            iterator.remove()
            entry.value.cancel(true)
        }
    }

    fun detach() {
        attached = false
        onMainNavigationStarted()
    }

    fun trackedFrameCount(): Int = subFrames.size

    /**
     * Collect interactive elements from live cross-origin sub-frames and map
     * them into top-frame CSS coordinates using the iframe layout rects the
     * top-frame snapshot measured. Blocking (bounded by [timeoutMs]); call
     * off the main thread.
     */
    fun collectSubFrameMarks(
        iframeLayouts: List<IframeRect>,
        timeoutMs: Long = 550L,
    ): List<BrowserMark> {
        if (!attached || subFrames.isEmpty()) return emptyList()
        val currentGen = generation.get()
        val channels = subFrames.values.filter { it.generation == currentGen }
        if (channels.isEmpty()) return emptyList()

        val futures = channels.mapNotNull { channel ->
            val requestId = UUID.randomUUID().toString()
            val future = CompletableFuture<JSONObject>()
            pendingRequests[requestId] = future
            val payload = JSONObject()
                .put("id", requestId)
                .put("cmd", "snapshot")
                .put("frameId", channel.frameId)
            val posted = runCatching {
                channel.replyProxy.postMessage(payload.toString())
                true
            }.getOrDefault(false)
            if (!posted) {
                pendingRequests.remove(requestId)
                subFrames.remove(channel.frameId)
                null
            } else {
                Triple(channel, requestId, future)
            }
        }

        val collected = mutableListOf<BrowserMark>()
        val deadline = System.currentTimeMillis() + timeoutMs
        for ((channel, requestId, future) in futures) {
            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(10L)
            val response = try {
                future.get(remaining, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                null
            } finally {
                pendingRequests.remove(requestId)
            }
            val items = response?.optJSONArray("elements") ?: continue
            val frameRect = matchIframeRect(channel, iframeLayouts)
            val offsetX = frameRect?.left ?: 0f
            val offsetY = frameRect?.top ?: 0f
            for (index in 0 until minOf(items.length(), MAX_ELEMENTS_PER_FRAME)) {
                val obj = items.optJSONObject(index) ?: continue
                val localRef = obj.optString("ref").takeIf { it.isNotBlank() } ?: continue
                collected += BrowserMark(
                    ref = "${channel.frameId}:$localRef",
                    role = obj.optString("role", "generic").take(40),
                    name = obj.optString("name", "").take(120),
                    x = obj.optDouble("x", 0.0).toFloat() + offsetX,
                    y = obj.optDouble("y", 0.0).toFloat() + offsetY,
                    width = obj.optDouble("width", 0.0).toFloat().coerceAtLeast(0f),
                    height = obj.optDouble("height", 0.0).toFloat().coerceAtLeast(0f),
                    inViewport = frameRect != null || obj.optBoolean("inViewport", true),
                    disabled = obj.optBoolean("disabled", false),
                    sensitive = obj.optBoolean("sensitive", false),
                    frameId = channel.frameId,
                    frameOrigin = channel.origin,
                )
            }
        }
        return collected
    }

    private fun handleSubFrameMessage(
        rawData: String?,
        sourceOrigin: Uri,
        replyProxy: JavaScriptReplyProxy,
    ) {
        if (rawData.isNullOrBlank() || rawData.length > MAX_BRIDGE_MESSAGE_CHARS) return
        val json = runCatching { JSONObject(rawData) }.getOrNull() ?: return
        when (json.optString("type")) {
            "hello" -> {
                if (subFrames.size >= MAX_TRACKED_SUBFRAMES) return
                val frameId = "f${frameSequence.incrementAndGet()}"
                subFrames[frameId] = SubFrameChannel(
                    frameId = frameId,
                    // Platform-reported origin; never trust the page's claim.
                    origin = sourceOrigin.toString().take(160),
                    frameHref = json.optString("href", "").take(320),
                    replyProxy = replyProxy,
                    generation = generation.get(),
                )
            }
            "response" -> {
                val pending = pendingRequests.remove(json.optString("id")) ?: return
                pending.complete(json)
            }
        }
    }

    private fun matchIframeRect(
        channel: SubFrameChannel,
        layouts: List<IframeRect>,
    ): IframeRect? {
        if (layouts.isEmpty()) return null
        return layouts.firstOrNull { it.src.isNotBlank() && it.src == channel.frameHref }
            ?: layouts.firstOrNull { it.origin.isNotBlank() && it.origin == channel.origin }
            ?: layouts.singleOrNull()
    }

    /** Cross-origin iframe rect measured by the top-frame snapshot (CSS px). */
    internal data class IframeRect(
        val src: String,
        val origin: String,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    )

    internal companion object {
        private const val MAX_TRACKED_SUBFRAMES = 16
        private const val MAX_BRIDGE_MESSAGE_CHARS = 256 * 1024
        private const val MAX_ELEMENTS_PER_FRAME = 40

        fun parseIframeLayouts(array: JSONArray?): List<IframeRect> {
            if (array == null) return emptyList()
            return buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val w = obj.optDouble("width", 0.0).toFloat()
                    val h = obj.optDouble("height", 0.0).toFloat()
                    if (w <= 0f || h <= 0f) continue
                    add(
                        IframeRect(
                            src = obj.optString("src", ""),
                            origin = obj.optString("origin", ""),
                            left = obj.optDouble("x", 0.0).toFloat(),
                            top = obj.optDouble("y", 0.0).toFloat(),
                            width = w,
                            height = h,
                        ),
                    )
                }
            }
        }

        /**
         * Minimal sub-frame script: announce the frame, then answer snapshot
         * scans only. No click/fill/select handlers exist here by design.
         */
        internal fun buildDocumentStartScript(bridgeName: String): String =
            """
            (function() {
              if (window === window.top) return;
              var bridge = window[${JSONObject.quote(bridgeName)}];
              if (!bridge || typeof bridge.postMessage !== 'function') return;
              var SENSITIVE = ['current-password','new-password','one-time-code','cc-number','cc-csc'];
              function isSensitive(el) {
                if (!el || !el.getAttribute) return false;
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase().split(/\s+/);
                for (var i = 0; i < ac.length; i++) if (SENSITIVE.indexOf(ac[i]) >= 0) return true;
                return el.tagName === 'INPUT' && (el.getAttribute('type') || 'text').toLowerCase() === 'password';
              }
              function roleOf(el) {
                var explicit = el.getAttribute('role');
                if (explicit) return String(explicit).slice(0, 40).toLowerCase();
                var tag = (el.tagName || '').toLowerCase();
                if (tag === 'a') return 'link';
                if (tag === 'button') return 'button';
                if (tag === 'select') return 'combobox';
                if (tag === 'textarea') return 'textbox';
                if (tag === 'input') {
                  var t = (el.getAttribute('type') || 'text').toLowerCase();
                  if (t === 'checkbox' || t === 'radio') return t;
                  if (t === 'button' || t === 'submit' || t === 'reset') return 'button';
                  if (t === 'search') return 'searchbox';
                  return 'textbox';
                }
                return el.isContentEditable ? 'textbox' : 'generic';
              }
              function nameOf(el) {
                var label = el.getAttribute('aria-label') || el.getAttribute('title') ||
                  el.getAttribute('placeholder') || '';
                if (!label && !isSensitive(el)) label = (el.textContent || '');
                return String(label).replace(/\s+/g, ' ').trim().slice(0, 120);
              }
              function isVisible(el) {
                if (!el || !(el instanceof Element)) return false;
                var s = getComputedStyle(el);
                if (s.display === 'none' || s.visibility === 'hidden' ||
                    s.visibility === 'collapse' || Number(s.opacity) <= 0) return false;
                var r = el.getBoundingClientRect();
                return r.width > 0 && r.height > 0 && el.getClientRects().length > 0;
              }
              function scanSnapshot() {
                var sel = 'a[href],button,input:not([type="hidden"]),select,textarea,[role],[contenteditable="true"],[contenteditable=""],[tabindex],[onclick]';
                var nodes = document.querySelectorAll(sel);
                var out = [];
                for (var i = 0; i < nodes.length && out.length < $MAX_ELEMENTS_PER_FRAME; i++) {
                  var el = nodes[i];
                  if (!isVisible(el)) continue;
                  var r = el.getBoundingClientRect();
                  out.push({
                    ref: 'e' + (out.length + 1),
                    role: roleOf(el),
                    name: nameOf(el),
                    sensitive: isSensitive(el),
                    disabled: Boolean(el.disabled) || el.getAttribute('aria-disabled') === 'true',
                    inViewport: r.bottom > 0 && r.right > 0 && r.top < innerHeight && r.left < innerWidth,
                    x: Math.round(r.left), y: Math.round(r.top),
                    width: Math.round(r.width), height: Math.round(r.height)
                  });
                }
                return { ok: true, elements: out };
              }
              bridge.onmessage = function(ev) {
                try {
                  var msg = JSON.parse(String(ev.data || '{}'));
                  if (msg.cmd !== 'snapshot' || !msg.id) return;
                  var result = scanSnapshot();
                  result.type = 'response';
                  result.id = msg.id;
                  bridge.postMessage(JSON.stringify(result));
                } catch (e) {}
              };
              function announce() {
                try {
                  bridge.postMessage(JSON.stringify({
                    type: 'hello',
                    href: String(location.href || '').slice(0, 320)
                  }));
                } catch (_) {}
              }
              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', announce, { once: true });
              } else {
                announce();
              }
            })();
            """.trimIndent()
    }
}
