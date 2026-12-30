package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ModelRetryInfoUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentChatFinalResultTest {
    @Test fun failureStaysClosedWhileRetryStreamsAndAfterItCompletes() {
        val messages = listOf(
            UserMessageUi("user-run-old", "task"),
            AgentMessageUi("assistant-run-old-1", "partial"),
            io.github.mangi.eta.ui.model.SystemNoticeMessageUi("failure",
                io.github.mangi.eta.ui.model.SystemNoticeCode.RuntimeFailed),
            AgentMessageUi("assistant-run-new-1", "new result"),
        )
        assertEquals(setOf("failure"), resolveFinalResultMessageIds(messages, isStreaming = true))
        assertEquals(setOf("failure", "assistant-run-new-1"), resolveFinalResultMessageIds(messages))
    }


    @Test
    fun onlyLastAgentMessageOfEachTurnIsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "查一下资料"),
            AgentMessageUi(id = "agent-1", content = "我来帮你搜索。"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-2", content = "从搜索结果可以看到……"),
            toolActivity("tool-2"),
            AgentMessageUi(id = "agent-3", content = "最终答案"),
        )

        assertEquals(setOf("agent-3"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun multipleTurnsEachHaveTheirOwnFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "第二问"),
            AgentMessageUi(id = "agent-2", content = "中间步骤"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-3", content = "第二答"),
        )

        assertEquals(setOf("agent-1", "agent-3"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun turnInterruptedAfterToolKeepsPreviousAgentMessageAsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "我先试试。"),
            toolActivity("tool-1"),
        )

        assertEquals(setOf("agent-1"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun turnWithoutAgentMessageProducesNoFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            toolActivity("tool-1"),
        )

        assertEquals(emptySet<String>(), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun streamingTurnDoesNotMarkIntermediateMessageAsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "我来帮你搜索。"),
            toolActivity("tool-1"),
        )

        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
    }

    @Test
    fun streamingKeepsFinalResultOfCompletedEarlierTurns() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "第二问"),
            AgentMessageUi(id = "agent-2", content = "中间步骤"),
            toolActivity("tool-1"),
        )

        assertEquals(
            setOf("agent-1"),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
    }

    @Test
    fun streamingEndRestoresFinalResultOfLastTurn() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "中间步骤"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-2", content = "最终答案"),
        )

        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
        assertEquals(
            setOf("agent-2"),
            resolveFinalResultMessageIds(messages, isStreaming = false),
        )
    }

    @Test
    fun modelRetryIsNotTurnTerminalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "你好"),
            AgentMessageUi(id = "agent-1", content = "正常回答"),
            SystemNoticeMessageUi(
                id = "retry-1",
                code = SystemNoticeCode.ModelRetry,
                retryInfo = ModelRetryInfoUi(1, 8, 2_000, recovered = true),
            ),
        )
        assertEquals(setOf("agent-1"), resolveFinalResultMessageIds(messages, isStreaming = false))
    }

    @Test
    fun modelRetryStaysInsideWorkProcessTimelineWhenAdjacentToSteps() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "写网页"),
            ThinkingMessageUi(id = "t-1", content = "先想一下", isStreaming = false),
            SystemNoticeMessageUi(
                id = "assistant-r-retry-2",
                code = SystemNoticeCode.ModelRetry,
                retryInfo = ModelRetryInfoUi(attempt = 2, maxAttempts = 8, delayMs = 4_000, recovered = true),
            ),
            ThinkingMessageUi(id = "t-2", content = "继续分析", isStreaming = false),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-1", content = "完成"),
        )
        val entries = messages.toTimelineEntries()
        assertEquals(3, entries.size)
        val work = entries[1] as AgentTimelineEntry.WorkProcess
        assertEquals(4, work.messages.size)
    }

    @Test
    fun standaloneModelRetryRendersWithoutEmptyWorkProcessWrapper() {
        val retry = SystemNoticeMessageUi(
            id = "assistant-r-retry-2",
            code = SystemNoticeCode.ModelRetry,
            retryInfo = ModelRetryInfoUi(attempt = 1, maxAttempts = 8, delayMs = 2_000, recovered = true),
        )
        val entries = listOf(
            AgentMessageUi(id = "agent-partial", content = "半截"),
            retry,
            AgentMessageUi(id = "agent-final", content = "完整回答"),
        ).toTimelineEntries()
        assertEquals(3, entries.size)
        assertEquals(AgentTimelineEntry.Message(retry), entries[1])
    }

    private fun toolActivity(id: String): AgentChatMessageUi = ToolActivityMessageUi(
        id = id,
        toolName = "browser_use",
        status = ToolActivityStatusUi.Success,
        argumentsSummary = "query",
    )

    @Test
    fun steerSupplementDoesNotCloseTurnWhileContinuing() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "我先做这一步。"),
            UserMessageUi(id = "user-run-1-supplement-0", content = "再加上这个"),
            AgentMessageUi(id = "agent-2", content = "继续输出中"),
        )
        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
        assertEquals(
            setOf("agent-2"),
            resolveFinalResultMessageIds(messages, isStreaming = false),
        )
    }

    @Test
    fun steerSupplementKeepsEarlierTurnFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "第二问"),
            AgentMessageUi(id = "agent-2", content = "被打断"),
            UserMessageUi(id = "user-run-2-supplement-0", content = "补充"),
        )
        assertEquals(
            setOf("agent-1"),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
        assertEquals(
            setOf("agent-1", "agent-2"),
            resolveFinalResultMessageIds(messages, isStreaming = false),
        )
    }

    @Test
    fun compressingTurnDoesNotMarkCurrentResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "写故事"),
            AgentMessageUi(id = "agent-1", content = "写到一半"),
        )
        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isCompressingContext = true),
        )
        assertEquals(
            setOf("agent-1"),
            resolveFinalResultMessageIds(messages, isCompressingContext = false),
        )
    }

    @Test
    fun compressingKeepsFinalResultOfCompletedEarlierTurns() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "写故事"),
            AgentMessageUi(id = "agent-2", content = "写到一半"),
        )
        assertEquals(
            setOf("agent-1"),
            resolveFinalResultMessageIds(messages, isCompressingContext = true),
        )
    }
}
