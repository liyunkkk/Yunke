package io.github.mangi.eta.ui.components

import io.github.mangi.eta.agent.deliverable.PresentFilesToolCatalog
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ErrorReconnectMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.isResumeAfterCompress
import io.github.mangi.eta.ui.model.isRetryableFailure
import io.github.mangi.eta.ui.model.isSteerSupplement
import io.github.mangi.eta.ui.model.withTerminalBodiesInOrder

// Bound each eagerly rendered work-process Column without dropping message data.
private const val WORK_PROCESS_UI_BATCH_LIMIT = 32

internal sealed interface AgentTimelineEntry {
    val key: String

    data class Message(
        val message: AgentChatMessageUi,
    ) : AgentTimelineEntry {
        override val key: String = message.id
    }

    data class WorkProcess(
        override val key: String,
        val messages: List<AgentChatMessageUi>,
    ) : AgentTimelineEntry
}

internal fun List<AgentChatMessageUi>.toTimelineEntries(): List<AgentTimelineEntry> = buildList(size) {
    val workMessages = ArrayList<AgentChatMessageUi>(WORK_PROCESS_UI_BATCH_LIMIT)
    val deliveries = ArrayList<AgentTimelineEntry.Message>()
    var terminal: AgentChatMessageUi? = null

    fun flushDeliveries() {
        if (deliveries.isEmpty()) return
        addAll(deliveries)
        deliveries.clear()
    }

    fun flushWorkProcess() {
        if (workMessages.isEmpty()) return
        val notice = terminal
        if (notice != null && workMessages.any { it.hasDifferentKnownOwner(notice) }) {
            // A run can resume with work and without another user bubble.
            flushDeliveries()
            terminal = null
        }
        // 纯重试记录没有相邻的思考/工具步骤时直接独立渲染，
        // 避免出现空壳「已完成分析」工作过程标题。
        if (workMessages.all {
                it is SystemNoticeMessageUi && it.code == SystemNoticeCode.ModelRetry
            }
        ) {
            workMessages.forEach { add(AgentTimelineEntry.Message(it)) }
            workMessages.clear()
            return
        }
        add(
            AgentTimelineEntry.WorkProcess(
                key = "work-${workMessages.first().id}",
                messages = workMessages.toList(),
            )
        )
        workMessages.clear()
    }

    this@toTimelineEntries.withTerminalBodiesInOrder().forEach { message ->
        if (message is UserMessageUi && message.isResumeAfterCompress()) {
            return@forEach
        }
        // 模型重试归入工作过程时间线原地收敛为单行节点，不再腰斩思考与工具链，
        // 也不再渲染为正文气泡（见 ModelRetryRow）。
        if (message.isWorkProcessMessage()) {
            workMessages += message
            if (workMessages.size >= WORK_PROCESS_UI_BATCH_LIMIT) flushWorkProcess()
        } else {
            flushWorkProcess()
            val delivery = message.isPresentedFileActivity()
            val notice = terminal
            val startsTurn = (message is UserMessageUi && !message.isSteerSupplement()) ||
                (notice != null && ((message is AgentMessageUi && message.content.isNotBlank()) ||
                    (delivery && message.hasDifferentKnownOwner(notice))))
            val endsTurn = message is SystemNoticeMessageUi ||
                (message is ErrorReconnectMessageUi && message.isRetryableFailure())
            // Keep cards outside work groups, after bodies and before the terminal
            // marker (if present) and the existing footer. The source order and IDs
            // remain untouched; a live answer can grow in front of its own card.
            if (startsTurn || endsTurn) flushDeliveries()
            if (startsTurn) terminal = null
            if (endsTurn) terminal = message
            val entry = AgentTimelineEntry.Message(message)
            if (delivery) deliveries += entry else add(entry)
        }
    }
    flushWorkProcess()
    flushDeliveries()
}

/** Use projected list indices, not raw message indices (work steps are grouped). */
internal fun initialTimelineItemIndex(
    timelineEntries: List<AgentTimelineEntry>,
    isCompressingContext: Boolean,
    isWaitingForCompression: Boolean,
    hasCompactingChildContext: Boolean,
): Int = timelineEntries.size +
    if (isCompressingContext || isWaitingForCompression || hasCompactingChildContext) 1 else 0

internal fun List<AgentTimelineEntry>.userMessageIndices(): List<Int> = mapIndexedNotNull { index, entry ->
    val user = (entry as? AgentTimelineEntry.Message)?.message as? UserMessageUi
    index.takeIf { user != null && !user.isResumeAfterCompress() }
}

internal fun AgentChatMessageUi.isPresentedFileActivity(): Boolean =
    this is ToolActivityMessageUi && toolName == PresentFilesToolCatalog.TOOL_NAME

private fun AgentChatMessageUi.isWorkProcessMessage(): Boolean =
    this is ThinkingMessageUi ||
        this is ToolSummaryMessageUi ||
        (this is ToolActivityMessageUi &&
            toolName != ImageGenToolCatalog.TOOL_NAME &&
            toolName != PresentFilesToolCatalog.TOOL_NAME) ||
        (this is SystemNoticeMessageUi && code == SystemNoticeCode.ModelRetry)
