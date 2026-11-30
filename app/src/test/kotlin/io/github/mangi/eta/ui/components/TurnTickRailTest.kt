package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnTickRailTest {

    @Test
    fun `resolveVisibleTurn returns -1 when no boundaries`() {
        assertEquals(-1f, resolveVisibleTurn(0f, emptyList(), 10), 0.0001f)
    }

    @Test
    fun `resolveVisibleTurn clamps before first boundary to 0`() {
        assertEquals(0f, resolveVisibleTurn(0f, listOf(2, 6, 10), 14), 0.0001f)
        assertEquals(0f, resolveVisibleTurn(1.5f, listOf(2, 6, 10), 14), 0.0001f)
    }

    @Test
    fun `resolveVisibleTurn interpolates between boundaries`() {
        // 边界 2 与 6 之间是第 0 轮到第 1 轮：位置 4 正好是中点 0.5（0-based 插值，
        // 与实现 i + (pos-start)/(end-start) 一致；旧期望 1.5/1.25 是按 1-based
        // 误写的，CI 2026-11-11 run 260 因此失败，已修正）。
        assertEquals(0.5f, resolveVisibleTurn(4f, listOf(2, 6, 10), 14), 0.0001f)
        assertEquals(0.25f, resolveVisibleTurn(3f, listOf(2, 6, 10), 14), 0.0001f)
    }

    @Test
    fun `resolveVisibleTurn clamps at last turn`() {
        // 末轮跨度 totalItems - lastBoundary = 14 - 10 = 4；位置 14 应为末轮 2.0。
        assertEquals(2f, resolveVisibleTurn(14f, listOf(2, 6, 10), 14), 0.0001f)
        assertEquals(2f, resolveVisibleTurn(99f, listOf(2, 6, 10), 14), 0.0001f)
    }

    @Test
    fun `resolveVisibleTurn handles single boundary`() {
        assertEquals(0f, resolveVisibleTurn(5f, listOf(5), 9), 0.0001f)
    }

    // ── buildTurnTicks ────────────────────────────────────────────────────
    // 构造参数已核对：UserMessageUi(id, content, ...)、AgentMessageUi(id, content, ...)
    // 其余字段都有默认值；AgentTimelineEntry.Message(message) 只需要一个 AgentChatMessageUi。

    @Test
    fun `buildTurnTicks closes a turn on the next user message`() {
        val ticks = buildTurnTicks(
            listOf(
                userEntry(0, "u1", "第一问"),
                agentEntry(1, "a1", "第一答"),
                userEntry(2, "u2", "第二问"),
                agentEntry(3, "a2", "第二答"),
            ),
        )
        assertEquals(2, ticks.size)
        // 刻度记录的是该轮首条用户消息的 ID，跳转靠它换算行下标。
        assertEquals("u1", ticks[0].firstUserMessageId)
        assertEquals(0, ticks[0].timelineIndex)
        assertEquals("u2", ticks[1].firstUserMessageId)
        assertEquals(2, ticks[1].timelineIndex)
        // 输入取用户原文，输出取本轮最后一条助手消息。
        assertEquals("第一问", ticks[0].inputSummary)
        assertEquals("第一答", ticks[0].outputSummary)
    }

    @Test
    fun `buildTurnTicks keeps the last assistant message as output`() {
        val ticks = buildTurnTicks(
            listOf(
                userEntry(0, "u1", "问"),
                agentEntry(1, "a1", "答一"),
                agentEntry(2, "a2", "答二"),
            ),
        )
        assertEquals(1, ticks.size)
        assertEquals("答二", ticks[0].outputSummary)
    }

    @Test
    fun `buildTurnTicks ignores an assistant message that has no user before it`() {
        val ticks = buildTurnTicks(
            listOf(
                agentEntry(0, "a0", "开场白"),
                userEntry(1, "u1", "问"),
                agentEntry(2, "a1", "答"),
            ),
        )
        assertEquals(1, ticks.size)
        assertEquals("u1", ticks[0].firstUserMessageId)
    }

    @Test
    fun `buildTurnTicks collapses whitespace and truncates long input`() {
        val long = "  多行\n\n文本 " + "x".repeat(200)
        val ticks = buildTurnTicks(
            listOf(
                userEntry(0, "u1", long),
                agentEntry(1, "a1", "答"),
            ),
        )
        assertEquals(1, ticks.size)
        // 折叠空白后超过 160 字符会截断并加省略号。
        assertTrue(ticks[0].inputSummary.endsWith("…"))
        assertTrue(ticks[0].inputSummary.length <= 161)
        assertFalse(ticks[0].inputSummary.contains("\n"))
    }

    @Test
    fun `buildTurnTicks returns empty list for no entries`() {
        assertTrue(buildTurnTicks(emptyList()).isEmpty())
    }

    @Test
    fun `buildTurnTicks extracts turnNumber timestamp attachments workSteps edited and streaming`() {
        val ts1 = 1_730_000_000_000L
        val ts2 = 1_730_000_060_000L
        val ticks = buildTurnTicks(
            listOf(
                AgentTimelineEntry.Message(
                    UserMessageUi(
                        id = "u1",
                        content = "帮我分析这两张图",
                        images = listOf("a.png", "b.png"),
                        isEdited = true,
                    ),
                ),
                AgentTimelineEntry.WorkProcess(
                    key = "work-1",
                    messages = listOf(
                        ThinkingMessageUi(id = "th1", content = "推理", isStreaming = false),
                        ToolSummaryMessageUi(id = "ts1", tools = listOf("read_image", "shell")),
                    ),
                ),
                AgentTimelineEntry.Message(
                    AgentMessageUi(id = "a1", content = "第一段", generatedAtMillis = ts1),
                ),
                AgentTimelineEntry.Message(
                    AgentMessageUi(id = "a2", content = "最终结论", generatedAtMillis = ts2),
                ),
                AgentTimelineEntry.Message(
                    UserMessageUi(id = "u2", content = "继续生成"),
                ),
                AgentTimelineEntry.Message(
                    AgentMessageUi(id = "a3", content = "输出中", isStreaming = true),
                ),
            ),
        )
        assertEquals(2, ticks.size)

        val first = ticks[0]
        assertEquals(1, first.turnNumber)
        assertEquals(ts2, first.timestampMillis)
        assertEquals(2, first.imageCount)
        assertEquals(0, first.fileCount)
        assertEquals(2, first.workStepCount)
        assertTrue(first.isEdited)
        assertTrue(first.hasAttachments)
        assertTrue(first.hasWorkSteps)
        assertFalse(first.isStreaming)

        val second = ticks[1]
        assertEquals(2, second.turnNumber)
        assertNull(second.timestampMillis)
        assertEquals(0, second.workStepCount)
        assertFalse(second.hasAttachments)
        assertFalse(second.hasWorkSteps)
        assertTrue(second.isStreaming)
    }

    @Test
    fun `turnTickFisheyeWeight peaks at center and decays monotonically`() {
        val center = turnTickFisheyeWeight(0f)
        val near = turnTickFisheyeWeight(1f)
        val mid = turnTickFisheyeWeight(2f)
        val far = turnTickFisheyeWeight(5f)
        assertEquals(1f, center, 0.0001f)
        assertTrue(center > near)
        assertTrue(near > mid)
        assertTrue(mid > far)
        assertTrue(far > 0f)
        assertEquals(near, turnTickFisheyeWeight(-1f), 0.0001f)
    }

    @Test
    fun `formatTurnBadge pads single digit when total is at least 10`() {
        assertEquals("#3 / 8", formatTurnBadge(3, 8))
        assertEquals("#08 / 24", formatTurnBadge(8, 24))
        assertEquals("#12 / 24", formatTurnBadge(12, 24))
    }

    @Test
    fun `formatTurnTimestamp uses HHmm on same day and MMdd HHmm on earlier days`() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 30)
        val sameDayMs = ZonedDateTime.of(2026, 11, 30, 14, 32, 0, 0, zone).toInstant().toEpochMilli()
        val prevDayMs = ZonedDateTime.of(2026, 11, 28, 9, 5, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("14:32", formatTurnTimestamp(sameDayMs, zone = zone, today = today))
        assertEquals("11-28 09:05", formatTurnTimestamp(prevDayMs, zone = zone, today = today))
        assertNull(formatTurnTimestamp(null, zone = zone, today = today))
        assertNull(formatTurnTimestamp(0L, zone = zone, today = today))
    }

    @Test
    fun `filterTurnTicks filters by category and keyword`() {
        val sample = listOf(
            TurnTick(0, "u1", "优化液态玻璃", "复用 VoiceGlassTokens", turnNumber = 1, imageCount = 1),
            TurnTick(2, "u2", "排查掉帧", "检查离屏模糊", turnNumber = 2, workStepCount = 4),
            TurnTick(4, "u3", "修改文案", "已更新标题", turnNumber = 3, isEdited = true),
        )
        assertEquals(3, filterTurnTicks(sample, TurnOutlineFilter.All, "").size)
        assertEquals(listOf("u1"), filterTurnTicks(sample, TurnOutlineFilter.Media, "").map { it.firstUserMessageId })
        assertEquals(listOf("u2"), filterTurnTicks(sample, TurnOutlineFilter.Tools, "").map { it.firstUserMessageId })
        assertEquals(listOf("u3"), filterTurnTicks(sample, TurnOutlineFilter.Edited, "").map { it.firstUserMessageId })
        assertEquals(listOf("u1"), filterTurnTicks(sample, TurnOutlineFilter.All, "voiceglass").map { it.firstUserMessageId })
        assertEquals(listOf("u2"), filterTurnTicks(sample, TurnOutlineFilter.All, "#2").map { it.firstUserMessageId })
    }

    // 时间线条目下标由列表顺序决定，不需要显式传入，避免未使用参数告警。
    private fun userEntry(@Suppress("UNUSED_PARAMETER") index: Int, id: String, text: String) =
        AgentTimelineEntry.Message(UserMessageUi(id = id, content = text))

    private fun agentEntry(@Suppress("UNUSED_PARAMETER") index: Int, id: String, text: String) =
        AgentTimelineEntry.Message(AgentMessageUi(id = id, content = text))
}
