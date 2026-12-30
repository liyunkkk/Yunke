package io.github.mangi.eta.ui.components

import io.github.mangi.eta.agent.deliverable.PresentFilesToolCatalog
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.incrementalSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentedFilesTimelineTest {
    @Test fun deliveriesFollowFinalAnswerAndStayOutsideExpandedWork() {
        val user = UserMessageUi("user-run", "Make two files")
        val opening = AgentMessageUi("assistant-run-1", "Opening note")
        val first = delivery("run-tool-1-first")
        val steer = UserMessageUi("user-run-supplement-1", "Include the appendix")
        val resume = UserMessageUi("user-run-supplement-resume", "Resume")
        val work = ToolActivityMessageUi("run-tool-2-write", "write_file", ToolActivityStatusUi.Success, "Write")
        val final = AgentMessageUi("assistant-run-3", "Final reply")
        val second = delivery("run-tool-3-second")
        val entries = listOf(user, opening, first, steer, resume, work, final, second).toTimelineEntries()
        val group = entries.filterIsInstance<AgentTimelineEntry.WorkProcess>().single()
        assertEquals(listOf(work), group.messages)
        assertEquals(listOf(user.id, opening.id, steer.id, group.key, final.id, first.id, second.id),
            entries.map { it.key })

        for (expanded in listOf(false, true)) {
            val rows = entries.toLazyTimelineRows(mapOf(group.key to expanded), isStreaming = false)
            assertEquals(listOf(final.id, first.id, second.id), rows.takeLast(3).map { it.key })
            assertSame(first, (rows[rows.lastIndex - 1] as AgentTimelineRow.Message).message)
            assertSame(final, rows.turnFooters().getValue(second.id))
        }
    }

    @Test fun fileOnlyTurnAndNextReplyNeverShareACardOrFooter() {
        val firstUser = UserMessageUi("user-empty", "File only")
        val firstFile = delivery("empty-tool-1-file")
        val usage = AgentMessageUi("assistant-empty-2-usage", "", usage = TokenUsageUi(outputTokens = 12))
        val notice = SystemNoticeMessageUi("assistant-empty-1", SystemNoticeCode.EmptyResult)
        val nextUser = UserMessageUi("user-next", "Another file")
        val nextFile = delivery("next-tool-1-file")
        val nextAnswer = AgentMessageUi("assistant-next-2", "Another reply")
        val rows = listOf(firstUser, firstFile, usage, notice, nextUser, nextFile, nextAnswer).rows()
        assertEquals(listOf(firstUser.id, usage.id, firstFile.id, notice.id, nextUser.id, nextAnswer.id, nextFile.id),
            rows.map { it.key })
        assertEquals(mapOf(notice.id to notice, nextFile.id to nextAnswer), rows.turnFooters())
        assertTrue(listOf(firstUser, firstFile).rows().turnFooters().isEmpty())
        assertEquals(firstFile.id, listOf(firstUser, firstFile).rows().last().key)
    }

    @Test fun lateRestoredHistoryUsesOriginalRunAndLatestPayloadOnce() {
        val oldUser = UserMessageUi("user-archived", "Historical request")
        val oldAnswer = AgentMessageUi("assistant-archived-2", "Historical reply")
        val pending = delivery("archived-tool-1-file").copy(status = ToolActivityStatusUi.Running)
        val oldComplete = SystemNoticeMessageUi("virtual-completed-archived", SystemNoticeCode.Completed)
        val newUser = UserMessageUi("user-new", "New request")
        val newFile = delivery("new-tool-1-file")
        val newAnswer = AgentMessageUi("assistant-new-2", "New reply")
        val restored = pending.copy(status = ToolActivityStatusUi.Success, resultSummary = "Restored payload")
        val late = delivery("archived-tool-2-late")
        val rows = listOf(oldUser, pending, oldComplete, newUser, newFile, newAnswer, restored, late, oldAnswer).rows()
        assertEquals(listOf(oldUser.id, oldAnswer.id, pending.id, late.id, oldComplete.id, newUser.id,
            newAnswer.id, newFile.id), rows.map { it.key })
        assertSame(restored, (rows[2] as AgentTimelineRow.Message).message)
        assertSame(oldAnswer, rows.turnFooters().getValue(oldComplete.id))
        assertSame(newAnswer, rows.turnFooters().getValue(newFile.id))
    }

    @Test fun retriedFileOnlyRunCannotBecomeThePreviousStoppedFootersAnchor() {
        val user = UserMessageUi("user-stopped", "Request")
        val oldAnswer = AgentMessageUi("assistant-stopped-1", "Partial reply")
        val stopped = SystemNoticeMessageUi("interrupted-stopped", SystemNoticeCode.Stopped)
        val retriedFile = delivery("retry-tool-1-file")
        val messages = listOf(user, oldAnswer, stopped, retriedFile)
        val live = messages.rows(isStreaming = true)
        assertEquals(listOf(user.id, oldAnswer.id, stopped.id, retriedFile.id), live.map { it.key })
        assertEquals(mapOf(stopped.id to stopped), live.turnFooters(isStreaming = true))
        val final = AgentMessageUi("assistant-retry-2", "Retried reply")
        val settled = (messages + final).rows()
        assertEquals(listOf(user.id, oldAnswer.id, stopped.id, final.id, retriedFile.id), settled.map { it.key })
        assertEquals(mapOf(stopped.id to stopped, retriedFile.id to final), settled.turnFooters())
    }

    @Test fun streamingAppendMovesAnswerBeforeStableCardThenPatchesTextInPlace() {
        val user = UserMessageUi("user-live", "Generate")
        val pending = delivery("live-tool-1-file").copy(status = ToolActivityStatusUi.Running)
        val finished = pending.copy(status = ToolActivityStatusUi.Success, resultSummary = "File ready")
        val work = ToolActivityMessageUi("live-tool-1-read", "read_file", ToolActivityStatusUi.Success, "Verify")
        var builds = 0
        val entriesCache = AgentTimelineProjectionCache { messages ->
            builds++
            messages.toTimelineEntries()
        }
        val rowsCache = AgentTimelineRowsCache()
        val pendingInput = listOf<AgentChatMessageUi>(user, pending, work).incrementalSnapshot()
        val running = entriesCache.project(pendingInput)
        val runningRows = rowsCache.project(running, emptyMap(), isStreaming = true)
        assertEquals(listOf(user.id, "work-${work.id}", "work-step:${work.id}", pending.id),
            runningRows.map { it.key })
        assertTrue(runningRows.turnFooters(isStreaming = true).isEmpty())
        val finishedInput = pendingInput.replacing(1, finished)
        val noBodyYet = entriesCache.project(finishedInput)
        assertSame(finished, (noBodyYet.last() as AgentTimelineEntry.Message).message)

        val answer = AgentMessageUi("assistant-live-2", "Part", isStreaming = true)
        val inputWithAnswer = (finishedInput + answer).incrementalSnapshot()
        val beforeEntries = entriesCache.project(inputWithAnswer)
        val beforeRows = rowsCache.project(beforeEntries, emptyMap(), isStreaming = true)
        assertEquals(listOf(answer.id, finished.id), beforeRows.takeLast(2).map { it.key })
        assertTrue(beforeRows.turnFooters(isStreaming = true).isEmpty())

        val growing = answer.copy(content = "Partial reply")
        val inputWithDelta = inputWithAnswer.replacing(inputWithAnswer.lastIndex, growing)
        val afterEntries = entriesCache.project(inputWithDelta)
        val afterRows = rowsCache.project(afterEntries, emptyMap(), isStreaming = true)
        assertEquals(3, builds)
        assertEquals(inputWithDelta.toTimelineEntries(), afterEntries)
        assertEquals(beforeRows.map { it.key }, afterRows.map { it.key })
        assertSame(beforeRows.last(), afterRows.last())
        assertSame(growing, (afterRows[afterRows.lastIndex - 1] as AgentTimelineRow.Message).message)

        val complete = growing.copy(isStreaming = false)
        val completeInput = inputWithDelta.replacing(inputWithDelta.lastIndex, complete)
        val settledRows = rowsCache.project(entriesCache.project(completeInput), emptyMap(), isStreaming = false)
        assertSame(complete, settledRows.turnFooters().getValue(finished.id))
    }

    private fun List<AgentChatMessageUi>.rows(isStreaming: Boolean = false) =
        toTimelineEntries().toLazyTimelineRows(emptyMap(), isStreaming = isStreaming)

    private fun delivery(id: String) = ToolActivityMessageUi(
        id = id,
        toolName = PresentFilesToolCatalog.TOOL_NAME,
        status = ToolActivityStatusUi.Success,
        argumentsSummary = "Deliver files",
    )
}
