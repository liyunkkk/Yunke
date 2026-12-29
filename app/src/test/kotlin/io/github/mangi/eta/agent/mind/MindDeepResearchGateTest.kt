package io.github.mangi.eta.agent.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindDeepResearchGateTest {
    private val candidate = MindDeepResearch.Candidate("课题", "kotlin coroutines 最新变化")
    // 2026-12-29 12:00 本地时间附近的正午时间戳由测试运行时区决定，
    // 门禁的夜间判断单独测 isQuietHour 的边界逻辑，此处用 manual 绕过。
    private val now = 1_800_000_000_000L

    @Test
    fun disabledByDefaultGate() {
        assertEquals(
            MindDeepResearch.GateReason.DISABLED,
            MindDeepResearch.gate(false, true, candidate, 0L, 0, 40_000, now),
        )
    }

    @Test
    fun budgetReserveEnforced() {
        assertEquals(
            MindDeepResearch.GateReason.BUDGET,
            MindDeepResearch.gate(true, true, candidate, 0L, 35_000, 40_000, now),
        )
        assertEquals(
            MindDeepResearch.GateReason.ALLOWED,
            MindDeepResearch.gate(true, true, candidate, 0L, 0, 40_000, now),
        )
    }

    @Test
    fun cooldownForAutoOnly() {
        assertEquals(
            MindDeepResearch.GateReason.COOLDOWN,
            MindDeepResearch.gate(true, false, candidate, now - 1_000L, 0, 40_000, now),
        )
    }

    @Test
    fun invalidCandidatesRejected() {
        assertFalse(MindDeepResearch.isValidCandidate(
            MindDeepResearch.Candidate("t", "api_key=abcdef123456")))
        assertFalse(MindDeepResearch.isValidCandidate(
            MindDeepResearch.Candidate("t", "验证码 123456")))
        assertFalse(MindDeepResearch.isValidCandidate(
            MindDeepResearch.Candidate("t", "https://example.com/x")))
        assertTrue(MindDeepResearch.isValidCandidate(candidate))
    }

    @Test
    fun dailyCapIsQuarterBudgetCapped() {
        assertEquals(10_000, MindDeepResearch.dailyResearchCap(40_000))
        assertEquals(12_000, MindDeepResearch.dailyResearchCap(120_000))
    }

    @Test
    fun slugStable() {
        assertEquals(
            MindDeepResearch.briefSlug("课题", now),
            MindDeepResearch.briefSlug("课题", now),
        )
        assertTrue(MindDeepResearch.briefSlug("课题", now).startsWith("research-"))
    }
}
