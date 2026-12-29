package io.github.mangi.eta.data.mind

import io.github.mangi.eta.config.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mind 脉搏 token 预算账本（阶段 2a）。
 *
 * 滚动 24 小时窗口：每轮脉搏把估算/实际输入 token 记一笔，自动轮次
 * 在窗口用量达到日预算时直接跳过，手动触发只提示不拦截（用户主动
 * 点击视为知情）。账本存本地 Prefs（随备份走），最多保留 96 笔。
 *
 * 纯逻辑部分（[usedInWindow] / [prune] / 编解码）与存储分离，便于单测。
 */
internal object MindPulseBudget {
    const val DEFAULT_DAILY_BUDGET = 40_000
    const val MIN_DAILY_BUDGET = 10_000
    const val MAX_DAILY_BUDGET = 1_000_000
    const val WINDOW_MS = 24L * 60 * 60 * 1_000L
    const val MAX_ENTRIES = 96

    private const val LEDGER_KEY = "agent_mind_pulse_budget_ledger"
    private const val LAST_AUTO_PULSE_KEY = "agent_mind_pulse_last_auto_at"

    internal data class Entry(val atMs: Long, val inputTokens: Int)

    // ── 纯逻辑 ────────────────────────────────────────────────────────────

    fun usedInWindow(entries: List<Entry>, nowMs: Long): Int =
        entries.filter { it.atMs > nowMs - WINDOW_MS && it.atMs <= nowMs }
            .sumOf { it.inputTokens.coerceAtLeast(0) }

    fun prune(entries: List<Entry>, nowMs: Long): List<Entry> =
        entries.filter { it.atMs > nowMs - WINDOW_MS }
            .sortedBy { it.atMs }
            .takeLast(MAX_ENTRIES)

    fun encode(entries: List<Entry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().put("at", entry.atMs).put("tokens", entry.inputTokens))
        }
        return array.toString()
    }

    fun decode(raw: String?): List<Entry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val atMs = item.optLong("at", 0L)
                    val tokens = item.optInt("tokens", 0)
                    if (atMs > 0L && tokens > 0) add(Entry(atMs, tokens))
                }
            }
        }.getOrDefault(emptyList())
    }

    // ── 存储 ──────────────────────────────────────────────────────────────

    fun dailyBudget(): Int = Prefs.mindPulseDailyBudget()

    fun usedLast24h(nowMs: Long = System.currentTimeMillis()): Int =
        usedInWindow(loadEntries(), nowMs)

    /** 自动轮次是否还有预算；手动触发不走这个门禁，只做提示。 */
    fun hasBudgetForAuto(nowMs: Long = System.currentTimeMillis()): Boolean =
        usedLast24h(nowMs) < dailyBudget()

    @Synchronized
    fun record(inputTokens: Int, nowMs: Long = System.currentTimeMillis()) {
        if (inputTokens <= 0) return
        val updated = prune(loadEntries() + Entry(nowMs, inputTokens), nowMs)
        Prefs.putString(LEDGER_KEY, encode(updated))
    }

    fun lastAutoPulseAtMs(): Long =
        Prefs.getString(LAST_AUTO_PULSE_KEY).toLongOrNull() ?: 0L

    fun markAutoPulse(nowMs: Long = System.currentTimeMillis()) {
        Prefs.putString(LAST_AUTO_PULSE_KEY, nowMs.toString())
    }

    private fun loadEntries(): List<Entry> = decode(Prefs.getString(LEDGER_KEY))
}
