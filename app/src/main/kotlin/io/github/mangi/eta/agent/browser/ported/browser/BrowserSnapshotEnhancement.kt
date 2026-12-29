// Scoped port of Mangi-11/Eta ec8d78c5 + 608cb4c7 snapshot engine onto
// YuNke's browser stack: short-ref semantic snapshot, 9-point occlusion
// probe and offline Set-of-Marks annotation. Read-only return enhancement
// only — no new tool actions or parameters, and refs are descriptive
// labels (clicking still goes through the existing selector/coordinate
// paths, so ChildBrowserPolicy's action whitelist is unchanged).
package io.github.mangi.eta.agent.browser.ported.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One interactive element from a semantic snapshot, in top-frame CSS px. */
internal data class BrowserMark(
    val ref: String,
    val role: String,
    val name: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val inViewport: Boolean,
    val disabled: Boolean = false,
    val sensitive: Boolean = false,
    /** Null for the top frame / same-origin frames; `fN` for cross-origin. */
    val frameId: String? = null,
    val frameOrigin: String? = null,
)

/** Parsed result of [BrowserSnapshotEnhancement.captureScript]. */
internal data class BrowserSnapshotCapture(
    val marks: List<BrowserMark>,
    val iframeLayouts: List<BrowserFrameBridge.IframeRect>,
    val viewportWidth: Int,
    val viewportHeight: Int,
    val total: Int,
    val truncated: Boolean,
)

internal object BrowserSnapshotEnhancement {

    const val MAX_MARKS = 60

    // ARGB literals (Color.rgb values) so object init stays unit-test safe.
    private val BADGE_COLORS = intArrayOf(
        0xFF1565C0.toInt(),
        0xFFC62828.toInt(),
        0xFF2E7D32.toInt(),
        0xFF6A1B9A.toInt(),
        0xFFE65100.toInt(),
        0xFF00695C.toInt(),
    )

    /**
     * Semantic snapshot of the top frame, descending into open shadow roots
     * and same-origin iframes. Cross-origin iframes are reported as layout
     * rects for [BrowserFrameBridge] to fill in. Sensitive fields (password /
     * one-time-code / payment autocomplete) never contribute name or value.
     * Bounded by element count and a wall-clock deadline.
     */
    fun captureScript(limit: Int = MAX_MARKS): String {
        val safeLimit = limit.coerceIn(1, 120)
        return """
        (function() {
          var LIMIT = $safeLimit;
          var SENSITIVE = ['current-password','new-password','one-time-code','cc-number','cc-csc'];
          var SELECTOR = 'a[href],button,input:not([type="hidden"]),select,textarea,summary,[role],[contenteditable="true"],[contenteditable=""],[tabindex],[onclick]';
          function clean(val, max) {
            return String(val == null ? '' : val).replace(/\s+/g, ' ').trim().slice(0, max || 120);
          }
          function isSensitive(el) {
            if (!el || !el.getAttribute) return false;
            var ac = (el.getAttribute('autocomplete') || '').toLowerCase().split(/\s+/);
            for (var i = 0; i < ac.length; i++) if (SENSITIVE.indexOf(ac[i]) >= 0) return true;
            return el.tagName === 'INPUT' && (el.getAttribute('type') || 'text').toLowerCase() === 'password';
          }
          function parentOf(node) {
            if (!node) return null;
            if (node.parentElement) return node.parentElement;
            var root = node.getRootNode && node.getRootNode();
            return root && root.host ? root.host : null;
          }
          function isRendered(el) {
            var cur = el; var depth = 0;
            while (cur && depth < 32) {
              if (cur.hidden || cur.hasAttribute('inert') || cur.getAttribute('aria-hidden') === 'true') return false;
              var style = getComputedStyle(cur);
              if (style.display === 'none' || style.visibility === 'hidden' ||
                  style.visibility === 'collapse' || Number(style.opacity || 1) <= 0) return false;
              cur = parentOf(cur); depth++;
            }
            var rect = el.getBoundingClientRect();
            return rect.width > 0 && rect.height > 0 && el.getClientRects().length > 0;
          }
          function roleOf(el) {
            var explicit = el.getAttribute('role');
            if (explicit) return clean(explicit, 40).toLowerCase();
            var tag = (el.tagName || '').toLowerCase();
            if (tag === 'a') return 'link';
            if (tag === 'button' || tag === 'summary') return 'button';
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
          function nameOf(el, doc) {
            var lb = el.getAttribute('aria-labelledby');
            if (lb && doc) {
              var parts = lb.split(/\s+/).map(function(id) {
                var ref = doc.getElementById(id);
                return ref ? clean(ref.textContent, 80) : '';
              }).filter(Boolean);
              if (parts.length) return clean(parts.join(' '), 120);
            }
            var direct = el.getAttribute('aria-label') || el.getAttribute('alt') || el.getAttribute('title');
            if (direct) return clean(direct, 120);
            if (el.labels && el.labels.length) {
              var lbl = Array.from(el.labels).map(function(l) { return clean(l.textContent, 80); })
                .filter(Boolean).join(' ');
              if (lbl) return clean(lbl, 120);
            }
            var ph = el.getAttribute('placeholder');
            if (ph) return clean(ph, 120);
            if (isSensitive(el)) return '';
            return clean(el.textContent, 120);
          }
          var vw = window.innerWidth || 1;
          var vh = window.innerHeight || 1;
          var deadline = Date.now() + 450;
          var scanned = 0;
          var truncated = false;
          var seen = new Set();
          var candidates = [];
          var iframes = [];
          function traverse(root, doc, ox, oy) {
            var stack = [root];
            while (stack.length && !truncated) {
              var currentRoot = stack.pop();
              var walker = doc.createTreeWalker(currentRoot, NodeFilter.SHOW_ELEMENT);
              var node;
              while ((node = walker.nextNode())) {
                if (++scanned > 8000 || (scanned % 64 === 0 && Date.now() > deadline)) {
                  truncated = true; break;
                }
                if (node.tagName === 'IFRAME') {
                  var ir = node.getBoundingClientRect();
                  if (ir.width > 4 && ir.height > 4) {
                    var sameDoc = null;
                    try { sameDoc = node.contentDocument; } catch (_) { sameDoc = null; }
                    if (sameDoc && sameDoc.body) {
                      traverse(sameDoc.body, sameDoc, ox + ir.left, oy + ir.top);
                    } else {
                      var src = clean(node.getAttribute('src') || '', 320);
                      var origin = '';
                      try { origin = src ? new URL(src, doc.baseURI).origin : ''; } catch (_) {}
                      iframes.push({ src: src, origin: origin, x: ox + ir.left, y: oy + ir.top,
                                     width: ir.width, height: ir.height });
                    }
                  }
                  continue;
                }
                if (node.shadowRoot) stack.push(node.shadowRoot);
                var matched = false;
                try { matched = node.matches(SELECTOR); } catch (_) { matched = false; }
                if (matched && !seen.has(node)) {
                  seen.add(node);
                  candidates.push({ el: node, doc: doc, ox: ox, oy: oy });
                }
              }
            }
          }
          if (document.body) traverse(document.body, document, 0, 0);
          var items = [];
          for (var i = 0; i < candidates.length; i++) {
            if (Date.now() > deadline) { truncated = true; break; }
            var entry = candidates[i];
            var el = entry.el;
            if (!isRendered(el)) continue;
            var rect = el.getBoundingClientRect();
            var ax = rect.left + entry.ox;
            var ay = rect.top + entry.oy;
            var inVp = (ay + rect.height) > 0 && (ax + rect.width) > 0 && ay < vh && ax < vw;
            if (!inVp) continue;
            var sensitive = isSensitive(el);
            items.push({
              role: roleOf(el),
              name: nameOf(el, entry.doc),
              sensitive: sensitive,
              disabled: Boolean(el.disabled) || el.getAttribute('aria-disabled') === 'true',
              in_viewport: true,
              x: Math.round(ax), y: Math.round(ay),
              width: Math.round(rect.width), height: Math.round(rect.height),
              _sortY: ay, _sortX: ax
            });
          }
          items.sort(function(a, b) {
            if (Math.abs(a._sortY - b._sortY) > 12) return a._sortY - b._sortY;
            return a._sortX - b._sortX;
          });
          var total = items.length;
          var shown = items.slice(0, LIMIT);
          for (var j = 0; j < shown.length; j++) {
            shown[j].ref = 'e' + (j + 1);
            delete shown[j]._sortY; delete shown[j]._sortX;
          }
          return JSON.stringify({
            ok: true,
            viewport_width: Math.round(vw),
            viewport_height: Math.round(vh),
            total: total,
            truncated: truncated || total > shown.length,
            elements: shown,
            iframes: iframes
          });
        })();
        """.trimIndent()
    }

    /**
     * 9-point occlusion probe for a click target (selector or CSS point).
     * Report-only: YuNke deliberately allows clicking covered/hidden
     * elements (existing contract), so this never blocks the click — it
     * tells the model when a mask/sticky bar sits over the target.
     */
    fun occlusionScript(selector: String?, x: Int?, y: Int?): String {
        val selectorLit = selector?.let(JSONObject::quote) ?: "null"
        val xLit = x?.toString() ?: "null"
        val yLit = y?.toString() ?: "null"
        return """
        (function() {
          var SELECTOR = $selectorLit;
          var PX = $xLit; var PY = $yLit;
          var target = null;
          if (SELECTOR) target = document.querySelector(SELECTOR);
          else if (PX !== null && PY !== null) target = document.elementFromPoint(PX, PY);
          if (!target) return JSON.stringify({ found: false });
          var rect = target.getBoundingClientRect();
          if (rect.width <= 0 || rect.height <= 0) {
            return JSON.stringify({ found: true, visible_points: 0, total_points: 9, occluded: true });
          }
          function describe(node) {
            if (!node || !node.tagName) return 'unknown';
            var label = node.tagName.toLowerCase();
            if (node.id) label += '#' + String(node.id).slice(0, 40);
            var role = node.getAttribute && node.getAttribute('role');
            if (role) label += '[role=' + String(role).slice(0, 24) + ']';
            return label;
          }
          function hitAt(px, py) {
            var hit = document.elementFromPoint(px, py);
            var guard = 0;
            while (hit && hit.shadowRoot && guard++ < 8) {
              var inner = hit.shadowRoot.elementFromPoint(px, py);
              if (!inner || inner === hit) break;
              hit = inner;
            }
            return hit;
          }
          var fractions = [0.5, 0.15, 0.85];
          var visible = 0; var occluder = null;
          for (var i = 0; i < fractions.length; i++) {
            for (var j = 0; j < fractions.length; j++) {
              var px = rect.left + rect.width * fractions[j];
              var py = rect.top + rect.height * fractions[i];
              if (px < 0 || py < 0 || px >= window.innerWidth || py >= window.innerHeight) continue;
              var hit = hitAt(px, py);
              if (hit && (hit === target || target.contains(hit) || hit.contains(target))) {
                visible++;
              } else if (!occluder && hit) {
                occluder = hit;
              }
            }
          }
          return JSON.stringify({
            found: true,
            visible_points: visible,
            total_points: 9,
            occluded: visible === 0,
            occluder: occluder ? describe(occluder) : null
          });
        })();
        """.trimIndent()
    }

    /** Parse [captureScript] output; null on any malformed payload. */
    fun parseCapture(raw: String?): BrowserSnapshotCapture? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (!json.optBoolean("ok")) return null
        val elements = json.optJSONArray("elements") ?: JSONArray()
        val marks = buildList {
            for (i in 0 until elements.length()) {
                val obj = elements.optJSONObject(i) ?: continue
                val ref = obj.optString("ref").takeIf { it.isNotBlank() } ?: continue
                add(
                    BrowserMark(
                        ref = ref,
                        role = obj.optString("role", "generic"),
                        name = obj.optString("name", ""),
                        x = obj.optDouble("x", 0.0).toFloat(),
                        y = obj.optDouble("y", 0.0).toFloat(),
                        width = obj.optDouble("width", 0.0).toFloat(),
                        height = obj.optDouble("height", 0.0).toFloat(),
                        inViewport = obj.optBoolean("in_viewport", true),
                        disabled = obj.optBoolean("disabled", false),
                        sensitive = obj.optBoolean("sensitive", false),
                    ),
                )
            }
        }
        return BrowserSnapshotCapture(
            marks = marks,
            iframeLayouts = BrowserFrameBridge.parseIframeLayouts(json.optJSONArray("iframes")),
            viewportWidth = json.optInt("viewport_width", 0),
            viewportHeight = json.optInt("viewport_height", 0),
            total = json.optInt("total", marks.size),
            truncated = json.optBoolean("truncated", false),
        )
    }

    /**
     * Count marks actually drawn inside a crop region (608cb4c7): the
     * reported `marks_count` must describe the returned image, not the
     * full page. Coordinates are CSS px against the snapshot viewport;
     * [crop] is (left, top, width, height) in the same space, or null for
     * the whole viewport. Pure; unit-tested.
     */
    fun countMarksInRegion(
        marks: List<BrowserMark>,
        viewportWidth: Int,
        viewportHeight: Int,
        crop: IntArray? = null,
        maxMarks: Int = MAX_MARKS,
    ): Int {
        if (viewportWidth <= 0 || viewportHeight <= 0) return 0
        val cropLeft = (crop?.getOrNull(0) ?: 0).toFloat()
        val cropTop = (crop?.getOrNull(1) ?: 0).toFloat()
        val cropRight = cropLeft + (crop?.getOrNull(2) ?: viewportWidth).toFloat()
        val cropBottom = cropTop + (crop?.getOrNull(3) ?: viewportHeight).toFloat()
        var drawn = 0
        var inCrop = 0
        for (mark in marks) {
            if (drawn >= maxMarks) break
            if (!mark.inViewport || mark.width < 3f || mark.height < 3f) continue
            drawn++
            val intersects = mark.x + mark.width > cropLeft && mark.x < cropRight &&
                mark.y + mark.height > cropTop && mark.y < cropBottom
            if (intersects) inCrop++
        }
        return inCrop
    }

    /**
     * Draw Set-of-Marks boxes + ref badges onto a copy of [source].
     * [marks] are CSS px in a [viewportWidth]x[viewportHeight] viewport;
     * they are scaled onto the bitmap. Caller recycles both bitmaps.
     * Returns the copy and how many marks were actually drawn.
     */
    fun annotate(
        source: Bitmap,
        marks: List<BrowserMark>,
        viewportWidth: Int,
        viewportHeight: Int,
        maxMarks: Int = MAX_MARKS,
    ): Pair<Bitmap, Int> {
        val annotated = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source to 0
        if (viewportWidth <= 0 || viewportHeight <= 0) return annotated to 0
        val canvas = Canvas(annotated)
        val imgW = annotated.width.toFloat().coerceAtLeast(1f)
        val imgH = annotated.height.toFloat().coerceAtLeast(1f)
        val scaleX = imgW / viewportWidth
        val scaleY = imgH / viewportHeight
        val densityScale = (imgW / 390f).coerceIn(0.8f, 3.2f)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * densityScale
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * densityScale
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val badgePadH = 4f * densityScale
        val badgePadV = 2.5f * densityScale
        val corner = 3f * densityScale

        var drawn = 0
        for (mark in marks) {
            if (drawn >= maxMarks) break
            if (!mark.inViewport) continue
            val left = (mark.x * scaleX).coerceIn(0f, imgW - 1f)
            val top = (mark.y * scaleY).coerceIn(0f, imgH - 1f)
            val right = ((mark.x + mark.width) * scaleX).coerceIn(left + 1f, imgW)
            val bottom = ((mark.y + mark.height) * scaleY).coerceIn(top + 1f, imgH)
            if (right - left < 4f || bottom - top < 4f) continue

            val baseColor = BADGE_COLORS[drawn % BADGE_COLORS.size]
            borderPaint.color = baseColor
            fillPaint.color = Color.argb(26, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            badgePaint.color = baseColor

            val box = RectF(left, top, right, bottom)
            canvas.drawRoundRect(box, corner, corner, fillPaint)
            canvas.drawRoundRect(box, corner, corner, borderPaint)

            val tag = mark.ref
            val textWidth = textPaint.measureText(tag)
            val fm = textPaint.fontMetrics
            val badgeH = (fm.descent - fm.ascent) + badgePadV * 2f
            val badgeW = textWidth + badgePadH * 2f
            val badgeLeft = left.coerceIn(0f, max(0f, imgW - badgeW))
            val badgeTop = if (top >= badgeH) top - badgeH
                else top.coerceIn(0f, max(0f, imgH - badgeH))
            canvas.drawRoundRect(
                RectF(badgeLeft, badgeTop, badgeLeft + badgeW, badgeTop + badgeH),
                corner, corner, badgePaint,
            )
            canvas.drawText(tag, badgeLeft + badgePadH, badgeTop + badgePadV - fm.ascent, textPaint)
            drawn++
        }
        return annotated to drawn
    }

    /** Compact ref list for tool-result text, e.g. `[e1] button "登录" @640,400 120x40`. */
    fun formatMarks(marks: List<BrowserMark>, maxShown: Int = MAX_MARKS): String {
        if (marks.isEmpty()) return ""
        return buildString {
            appendLine("Interactive elements (short refs, viewport CSS px):")
            marks.take(maxShown).forEach { mark ->
                append("  [").append(mark.ref).append("] ").append(mark.role)
                if (mark.name.isNotBlank()) append(" \"").append(mark.name.take(80)).append('"')
                append(" @").append(mark.x.roundToInt()).append(',').append(mark.y.roundToInt())
                append(' ').append(mark.width.roundToInt()).append('x').append(mark.height.roundToInt())
                mark.frameId?.let { append(" frame=").append(it) }
                if (mark.disabled) append(" disabled")
                appendLine()
            }
            if (marks.size > maxShown) {
                appendLine("  … ${marks.size - maxShown} more not shown")
            }
        }.trimEnd()
    }

    /** Merge top-frame marks with cross-origin frame marks, refs unchanged. */
    fun mergeMarks(
        topFrame: List<BrowserMark>,
        subFrames: List<BrowserMark>,
        maxMarks: Int = MAX_MARKS,
    ): List<BrowserMark> = (topFrame + subFrames).take(max(0, min(maxMarks, topFrame.size + subFrames.size)))
}
