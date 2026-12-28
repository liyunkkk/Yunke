package io.github.mangi.eta.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashCommandsTest {
    private fun ids(
        query: String,
        isStreaming: Boolean = false,
        canCompact: Boolean = true,
        canExport: Boolean = true,
    ) = SlashCommands.candidates(query, isStreaming, canCompact, canExport)

    @Test fun stopOnlyAppearsWhileStreaming() {
        assertTrue(ids("", isStreaming = false).none { it.spec.id == SlashCommandId.STOP })
        assertEquals(SlashCommandId.STOP, ids("", isStreaming = true).first().spec.id)
        assertEquals(
            listOf(SlashCommandId.STOP),
            ids("stop", isStreaming = true).map { it.spec.id },
        )
        assertTrue(ids("stop", isStreaming = false).isEmpty())
    }

    @Test fun compactAndExportGreyOutWithoutContent() {
        val candidates = ids("", canCompact = false, canExport = false)
        assertFalse(candidates.first { it.spec.id == SlashCommandId.COMPACT }.enabled)
        assertFalse(candidates.first { it.spec.id == SlashCommandId.EXPORT }.enabled)
        assertTrue(candidates.first { it.spec.id == SlashCommandId.TERMINAL }.enabled)
        assertTrue(candidates.first { it.spec.id == SlashCommandId.BROWSER }.enabled)
    }

    @Test fun chineseAliasesMatchAndResolve() {
        assertEquals(listOf(SlashCommandId.COMPACT), ids("压缩").map { it.spec.id })
        assertEquals(listOf(SlashCommandId.TERMINAL), ids("终端").map { it.spec.id })
        assertEquals(listOf(SlashCommandId.BROWSER), ids("浏览器").map { it.spec.id })
        assertEquals(listOf(SlashCommandId.EXPORT), ids("导出").map { it.spec.id })
        assertEquals(SlashCommandId.STOP, SlashCommands.resolve("/停止"))
        assertEquals(SlashCommandId.COMPACT, SlashCommands.resolve("／compact"))
        assertEquals(SlashCommandId.EXPORT, SlashCommands.resolve("export"))
        assertNull(SlashCommands.resolve("/unknown"))
        assertNull(SlashCommands.resolve("/"))
    }

    @Test fun fuzzyRankingPrefersPrefixOverSubsequence() {
        // "te" 是 terminal 前缀、export 仅子序列，terminal 应排前。
        val ranked = ids("te").map { it.spec.id }
        assertEquals(SlashCommandId.TERMINAL, ranked.first())
        assertTrue(ranked.indexOf(SlashCommandId.TERMINAL) < ranked.indexOf(SlashCommandId.EXPORT))
        // 子序列也能命中。
        assertEquals(listOf(SlashCommandId.TERMINAL), ids("tml").map { it.spec.id })
        assertTrue(ids("zzzz").isEmpty())
    }

    @Test fun blankQueryKeepsSpecOrder() {
        assertEquals(
            listOf(
                SlashCommandId.COMPACT,
                SlashCommandId.TERMINAL,
                SlashCommandId.BROWSER,
                SlashCommandId.EXPORT,
            ),
            ids("").map { it.spec.id },
        )
    }
}
