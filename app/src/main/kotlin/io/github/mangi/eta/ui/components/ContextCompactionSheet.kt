package io.github.mangi.eta.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentContextCompactor
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.core.AppStrings

/**
 * 上下文压缩摘要的历史反查（移植上游 8e59bee1，适配 YuNke 数据模型）。
 *
 * YuNke 的压缩标记 [io.github.mangi.eta.ui.model.ContextCompactedMessageUi] 本身就
 * 落库摘要正文（content 列），运行期也由压缩后的 history 直接生成标记，摘要已真贯通，
 * 无需上游的事件/wire 透传。这里补的是兼容面：升级前或导入的历史标记可能没有正文，
 * 点击时从当前会话 history 反查摘要并剥离机器头，避免点开是空的。
 *
 * YuNke 的 history 摘要没有归档 id / 覆盖轮数字段，因此索引只保留按出现顺序的条目，
 * 无正文标记回退到最近一条摘要（与上游无标签通知的 fallback 语义一致）。
 */
@Immutable
internal data class CompactionHistoryEntry(
    val summaryText: String,
)

@Immutable
internal data class CompactionHistoryIndex(
    val entries: List<CompactionHistoryEntry> = emptyList(),
) {
    val latestFallback: CompactionHistoryEntry? get() = entries.lastOrNull()

    companion object {
        val Empty = CompactionHistoryIndex()
    }
}

/** 当前会话 history 中的压缩摘要索引，由聊天主体提供给时间线标记。 */
internal val LocalCompactionHistorySummaries =
    staticCompositionLocalOf { CompactionHistoryIndex.Empty }

internal fun extractCompactionHistoryIndex(
    history: List<AgentModelClient.ConversationMessage>,
): CompactionHistoryIndex {
    if (history.isEmpty()) return CompactionHistoryIndex.Empty
    val entries = history.mapNotNull { message ->
        val isSummary = AgentContextCompactor.isCompressionSummary(message) ||
            message.content.trimStart().startsWith(COMPACTION_HEADER_PREFIX)
        if (!isSummary) return@mapNotNull null
        val cleaned = stripCompactionMachineHeader(
            AgentContextCompactor.displaySummary(message.content),
        )
        cleaned.takeIf(String::isNotBlank)?.let(::CompactionHistoryEntry)
    }
    return if (entries.isEmpty()) CompactionHistoryIndex.Empty
    else CompactionHistoryIndex(entries)
}

/** 剥离注入给模型阅读的内部归档指令头，让面板中直接展示清晰可读的摘要正文。 */
internal fun stripCompactionMachineHeader(content: String): String {
    val trimmed = content.trim()
    if (!trimmed.startsWith(COMPACTION_HEADER_PREFIX)) return trimmed
    val headerEnd = trimmed.indexOf("]\n")
    return if (headerEnd >= 0) trimmed.substring(headerEnd + 2).trim() else trimmed
}

/** 标记自带正文优先；为空时回退 history 反查的最近摘要。 */
internal fun resolveCompactionSummary(
    markerSummary: String,
    historyIndex: CompactionHistoryIndex,
): String = markerSummary.takeIf(String::isNotBlank)
    ?: historyIndex.latestFallback?.summaryText.orEmpty()

internal fun isCompactionFailureDetail(detail: String?): Boolean {
    val text = detail?.trim().orEmpty()
    if (text.isEmpty()) return false
    return text.startsWith("上下文压缩失败") ||
        text.startsWith("上下文压缩已中断") ||
        text.startsWith("上下文压缩已停止") ||
        text == AppStrings.get(R.string.ui_misc_compaction_failed, "上下文压缩失败") ||
        text == AppStrings.get(R.string.ui_misc_compaction_interrupted, "上下文压缩已中断") ||
        text == AppStrings.get(R.string.ui_misc_compaction_stopped, "上下文压缩已停止")
}

private const val COMPACTION_HEADER_PREFIX = "[Eta 上下文摘要"
