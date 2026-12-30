package io.github.mangi.eta.data.mind

import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.MindPulseWatermarkEntity
import io.github.mangi.eta.data.model.AssistantPrompt

/**
 * Mind 脉搏会话信号采集（阶段 2a，会话-only）。
 *
 * 只采当前助手名下会话的 user/assistant 文本增量：最近 [MAX_CONVERSATIONS]
 * 个会话、每轮最多处理 [MAX_CONVERSATIONS_PER_PULSE] 个有新消息的会话、
 * 每会话尾部 [MAX_MESSAGES_PER_CONVERSATION] 条、单条截断
 * [MAX_MESSAGE_CHARS] 字。正在活跃的会话（最近 [ACTIVE_SKIP_MS] 内有更新）
 * 本轮跳过，避免采到写了一半的回复；YuNke 没有角色扮演会话标记，无需过滤。
 *
 * 水位线只在整轮写卷成功后由协调器提交（见 [Collection.pendingWatermarks]），
 * 采集本身不落盘，失败重跑不丢信号。
 */
internal object MindPulseCollector {
    const val MAX_CONVERSATIONS = 30
    const val MAX_CONVERSATIONS_PER_PULSE = 10
    const val MAX_MESSAGES_PER_CONVERSATION = 28
    const val MAX_MESSAGE_CHARS = 480
    const val MAX_SIGNAL_CHARS = 24_000
    const val ACTIVE_SKIP_MS = 2L * 60 * 1_000L

    internal data class SignalMessage(
        val role: String,
        val text: String,
    )

    internal data class SignalConversation(
        val conversationId: String,
        val title: String,
        val messages: List<SignalMessage>,
    )

    /** 阶段 2b 外部源信号：日历 T2 / 通知 T3，信任等级由代码打标。 */
    internal enum class ExternalSource { CALENDAR, NOTIFICATION }

    internal data class ExternalSignal(
        val source: ExternalSource,
        val trustLevel: String,
        val text: String,
    )

    internal data class Collection(
        val conversations: List<SignalConversation>,
        val pendingWatermarks: List<MindPulseWatermarkEntity>,
        val externalSignals: List<ExternalSignal> = emptyList(),
    ) {
        val isEmpty: Boolean
            get() = conversations.isEmpty() && externalSignals.isEmpty()
        val messageCount: Int
            get() = conversations.sumOf { it.messages.size } + externalSignals.size
        val hasConversationSignals: Boolean get() = conversations.isNotEmpty()
        val externalChars: Int get() = externalSignals.sumOf { it.text.length }
    }

    // ── 纯逻辑（单测覆盖） ────────────────────────────────────────────────

    /** 会话是否归当前助手：旧数据 assistant_id 为空时只归默认助手。 */
    fun belongsToAssistant(conversationAssistantId: String, assistantId: String): Boolean =
        conversationAssistantId == assistantId ||
            (conversationAssistantId.isBlank() && assistantId == AssistantPrompt.DEFAULT_ID)

    /**
     * 从一个会话的全部消息里切出水位线之后的新增 user/assistant 文本。
     * 返回新增消息与新的水位线位置（最后一条已处理消息）；无新增时水位线为 null。
     * 即使新增全是 tool/thinking 等非文本类型，也推进水位线，避免反复重扫。
     */
    fun sliceNewMessages(
        messages: List<ConversationMessageEntity>,
        watermark: MindPulseWatermarkEntity?,
    ): Pair<List<SignalMessage>, ConversationMessageEntity?> {
        if (messages.isEmpty()) return emptyList<SignalMessage>() to null
        val startIndex = if (watermark == null) {
            // 首次采集只看尾部窗口，不把整个历史喂给模型。
            maxOf(0, messages.size - MAX_MESSAGES_PER_CONVERSATION)
        } else {
            val byId = messages.indexOfFirst { it.id == watermark.lastMessageId }
            when {
                byId >= 0 -> byId + 1
                else -> messages.indexOfFirst { it.sortIndex > watermark.lastSortIndex }
                    .let { if (it < 0) messages.size else it }
            }
        }
        if (startIndex >= messages.size) return emptyList<SignalMessage>() to null
        val fresh = messages.subList(startIndex, messages.size)
        val signals = fresh
            .filter { it.type == "user" || it.type == "assistant" }
            .mapNotNull { message ->
                val text = message.content.trim()
                if (text.isEmpty()) null
                else SignalMessage(
                    role = message.type,
                    text = text.take(MAX_MESSAGE_CHARS),
                )
            }
            .takeLast(MAX_MESSAGES_PER_CONVERSATION)
        return signals to fresh.last()
    }

    /** 信号包总长钳制：从最旧会话开始整段丢弃，直到落入上限。 */
    fun clampSignalChars(
        conversations: List<SignalConversation>,
        maxChars: Int = MAX_SIGNAL_CHARS,
    ): List<SignalConversation> {
        var total = conversations.sumOf { conv -> conv.messages.sumOf { it.text.length } }
        if (total <= maxChars) return conversations
        val kept = conversations.toMutableList()
        while (kept.size > 1 && total > maxChars) {
            val dropped = kept.removeAt(0)
            total -= dropped.messages.sumOf { it.text.length }
        }
        return kept
    }

    // ── DB 采集 ───────────────────────────────────────────────────────────

    suspend fun collect(
        database: EtaDatabase,
        assistantId: String,
        nowMs: Long = System.currentTimeMillis(),
        suppressed: (String) -> Boolean = { false },
    ): Collection {
        val dao = database.conversationDao()
        val watermarks = database.mindPulseDao().watermarks(assistantId)
            .associateBy { it.conversationId }
        val candidates = dao.conversationEntities()
            .filter { belongsToAssistant(it.assistantId, assistantId) }
            .filter { nowMs - it.updatedAt >= ACTIVE_SKIP_MS }
            .sortedByDescending { it.updatedAt }
            .take(MAX_CONVERSATIONS)

        val signalConversations = mutableListOf<SignalConversation>()
        val pending = mutableListOf<MindPulseWatermarkEntity>()
        for (conversation in candidates) {
            if (signalConversations.size >= MAX_CONVERSATIONS_PER_PULSE) break
            val messages = dao.messagesForConversation(conversation.id)
            val (signals, lastProcessed) = sliceNewMessages(
                messages,
                watermarks[conversation.id],
            )
            if (lastProcessed == null) continue
            // 墓碑拦截：整段信号命中已遗忘主题时不进信号包，但水位线照常推进，
            // 否则同一批信号每轮都会被重新采集、重新拦截。
            val kept = signals.filterNot { suppressed(it.text) }
            pending += MindPulseWatermarkEntity(
                assistantId = assistantId,
                conversationId = conversation.id,
                lastMessageId = lastProcessed.id,
                lastSortIndex = lastProcessed.sortIndex,
                updatedAt = nowMs,
            )
            if (kept.isNotEmpty()) {
                signalConversations += SignalConversation(
                    conversationId = conversation.id,
                    title = conversation.title,
                    messages = kept,
                )
            }
        }
        val clamped = clampSignalChars(signalConversations)
        val clampedIds = clamped.map { it.conversationId }.toSet()
        val signalIds = signalConversations.map { it.conversationId }.toSet()
        // 被总长钳制整段丢弃的会话不推进水位线，留到下一轮再采，不丢信号。
        val committedPending = pending.filter {
            it.conversationId in clampedIds || it.conversationId !in signalIds
        }
        return Collection(
            conversations = clamped,
            pendingWatermarks = committedPending,
        )
    }
}
