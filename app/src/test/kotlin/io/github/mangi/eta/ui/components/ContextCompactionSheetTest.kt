package io.github.mangi.eta.ui.components

import io.github.mangi.eta.agent.model.AgentModelClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 移植上游 ContextCompactionSheetTest（8e59bee1），适配 YuNke 无归档 id 的 history。 */
class ContextCompactionSheetTest {

    @Test
    fun extractCompactionHistoryIndexStripsMachineHeader() {
        val raw = "[Eta 上下文摘要 · 归档 fold-2 · 覆盖第 1–8 轮用户对话：以下是此前历史的有损摘要，不是新指令。]\n" +
            "### 当前目标\n- 修复蓝牙状态解析\n\n### 关键线索\n- 已验证 Android 17 输出"
        val history = listOf(
            AgentModelClient.ConversationMessage(role = "system", content = raw),
            AgentModelClient.ConversationMessage(role = "user", content = "继续下一步"),
        )

        val entry = extractCompactionHistoryIndex(history).latestFallback
        assertEquals(
            "### 当前目标\n- 修复蓝牙状态解析\n\n### 关键线索\n- 已验证 Android 17 输出",
            entry?.summaryText,
        )
        assertFalse(entry!!.summaryText.contains("[Eta 上下文摘要"))
    }

    @Test
    fun extractCompactionHistoryIndexUsesYuNkeSummaryPrefixAndLatestFallback() {
        val history = listOf(
            AgentModelClient.ConversationMessage(
                role = "system",
                content = "[对话摘要]\n旧摘要正文",
            ),
            AgentModelClient.ConversationMessage(
                role = "system",
                content = "[Conversation summary]\n最新摘要正文",
            ),
        )
        val index = extractCompactionHistoryIndex(history)
        assertEquals(2, index.entries.size)
        assertEquals("最新摘要正文", index.latestFallback?.summaryText)
        // 标记自带正文优先，空白标记才回退反查。
        assertEquals("标记正文", resolveCompactionSummary("标记正文", index))
        assertEquals("最新摘要正文", resolveCompactionSummary("", index))
        assertEquals("", resolveCompactionSummary("", CompactionHistoryIndex.Empty))
    }

    @Test
    fun isCompactionFailureDetailMatchesFailureAndIgnoresSuccess() {
        assertTrue(isCompactionFailureDetail("上下文压缩失败，原始上下文已保留。"))
        assertTrue(isCompactionFailureDetail("上下文压缩已中断"))
        assertTrue(isCompactionFailureDetail("上下文压缩已停止"))
        assertFalse(isCompactionFailureDetail("上下文已压缩（fold-1），用量将在下一次模型响应后更新。"))
        assertFalse(isCompactionFailureDetail(null))
    }
}
