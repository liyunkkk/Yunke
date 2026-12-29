package io.github.mangi.eta.agent.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MindOrientPlannerTest {
    @Test
    fun parsePlanReadsFocusAndMemoryItems() {
        val plan = MindOrientPlanner.parsePlan(
            """
            好的，这是计划：
            {"focus":[{"section":"正在跟进","text":"用户在推进 YuNke 移植"}],
             "memory":[{"text":"用户偏好中文交流"}]}
            """.trimIndent(),
        )
        assertEquals(1, plan?.focusItems?.size)
        assertEquals("正在跟进", plan?.focusItems?.single()?.section)
        assertEquals("用户在推进 YuNke 移植", plan?.focusItems?.single()?.text)
        assertEquals(1, plan?.memoryItems?.size)
    }

    @Test
    fun parsePlanCapsItemCountsAndRejectsGarbage() {
        val many = (0 until 20).joinToString(",") { """{"section":"近期动态","text":"条目$it"}""" }
        val plan = MindOrientPlanner.parsePlan("""{"focus":[$many],"memory":[]}""")
        assertEquals(MindOrientPlanner.MAX_FOCUS_ITEMS, plan?.focusItems?.size)
        assertNull(MindOrientPlanner.parsePlan("没有 JSON"))
        assertNull(MindOrientPlanner.parsePlan("{坏掉的"))
    }

    @Test
    fun sanitizeRejectsSecretsAndShortItems() {
        assertNull(MindOrientPlanner.sanitizeItem("短"))
        assertNull(MindOrientPlanner.sanitizeItem("用户的 api_key = abcdefgh12345678"))
        assertNull(MindOrientPlanner.sanitizeItem("token: sk-1234567890abcdefghij"))
        assertNull(MindOrientPlanner.sanitizeItem("验证码是 123456 请记住"))
        assertEquals(
            "用户在推进 YuNke 移植",
            MindOrientPlanner.sanitizeItem("-  用户在推进   YuNke 移植 "),
        )
    }

    @Test
    fun autoGateBlocksEachCondition() {
        val now = 1_800_000_000_000L
        fun gate(
            pulseEnabled: Boolean = true,
            powerSaveMode: Boolean = false,
            batteryPercent: Int? = 80,
            charging: Boolean = false,
            lastAutoPulseAtMs: Long = 0L,
            budgetAvailable: Boolean = true,
        ) = MindPulseCoordinator.autoGate(
            pulseEnabled = pulseEnabled,
            powerSaveMode = powerSaveMode,
            batteryPercent = batteryPercent,
            charging = charging,
            lastAutoPulseAtMs = lastAutoPulseAtMs,
            budgetAvailable = budgetAvailable,
            nowMs = now,
        )
        assertNull(gate())
        assertEquals(
            MindPulseCoordinator.SkipReason.DISABLED,
            gate(pulseEnabled = false),
        )
        assertEquals(
            MindPulseCoordinator.SkipReason.POWER_SAVE,
            gate(powerSaveMode = true),
        )
        assertEquals(
            MindPulseCoordinator.SkipReason.LOW_BATTERY,
            gate(batteryPercent = 10),
        )
        assertNull(gate(batteryPercent = 10, charging = true))
        assertEquals(
            MindPulseCoordinator.SkipReason.COOLDOWN,
            gate(lastAutoPulseAtMs = now - 60_000),
        )
        assertEquals(
            MindPulseCoordinator.SkipReason.BUDGET_EXHAUSTED,
            gate(budgetAvailable = false),
        )
    }
}
