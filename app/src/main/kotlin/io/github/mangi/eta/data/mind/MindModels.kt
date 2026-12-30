package io.github.mangi.eta.data.mind

/**
 * Mind 主动记忆阶段 1 的核心卷模型（移植自 Mangi-11/Eta c25c4193，裁掉后台脉搏相关类型）。
 *
 * YuNke 的记忆按助手隔离，Mind 卷跟随同一范围：
 * - MEMORY 卷委托既有 `memory/<assistantId>/MEMORY.md`（[io.github.mangi.eta.data.repository.AgentMemoryRepository]）；
 * - FOCUS / RAPPORT / briefs 位于 `memory/<assistantId>/mind/`。
 */
internal enum class MindVolume(
    val wireName: String,
    val fileName: String,
    val maxBytes: Int,
) {
    MEMORY(wireName = "memory", fileName = "MEMORY.md", maxBytes = 1024 * 1024),
    FOCUS(wireName = "focus", fileName = "FOCUS.md", maxBytes = 128 * 1024),
    RAPPORT(wireName = "rapport", fileName = "RAPPORT.md", maxBytes = 64 * 1024);

    companion object {
        fun fromWireName(raw: String?): MindVolume? {
            val normalized = raw?.trim()?.lowercase() ?: return null
            return entries.firstOrNull {
                it.wireName == normalized || it.fileName.lowercase() == normalized
            }
        }
    }
}

/** 单卷文档的原子读取快照；[revision] 为内容 SHA-256，与既有记忆 revision 语义一致。 */
internal data class MindVolumeSnapshot(
    val volume: MindVolume,
    val content: String,
    val revision: String,
    val byteSize: Int,
    val lineCount: Int,
    val updatedAtMs: Long,
    val isDefaultSkeleton: Boolean = false,
)

/** 卷宗乐观并发写入结果：revision 不符返回 [Conflict]，绝不静默覆盖。 */
internal sealed interface MindWriteResult {
    data class Success(
        val snapshot: MindVolumeSnapshot,
        val addedItems: List<String> = emptyList(),
        val removedItems: List<String> = emptyList(),
    ) : MindWriteResult

    data class Conflict(val snapshot: MindVolumeSnapshot) : MindWriteResult
}

internal data class MindBriefSummary(
    val slug: String,
    val title: String,
    val summary: String,
    val revision: String,
    val byteSize: Int,
    val updatedAtMs: Long,
    val topicKey: String = "",
)

internal data class MindBriefDocument(
    val slug: String,
    val title: String,
    val summary: String,
    val content: String,
    val revision: String,
    val byteSize: Int,
    val lineCount: Int,
    val updatedAtMs: Long,
    val topicKey: String = "",
) {
    fun toSummary(): MindBriefSummary = MindBriefSummary(
        slug = slug,
        title = title,
        summary = summary,
        revision = revision,
        byteSize = byteSize,
        updatedAtMs = updatedAtMs,
        topicKey = topicKey,
    )
}

/**
 * 级联遗忘统计。阶段 1 没有主动来信表，[dismissedDispatches] 恒为 0；
 * 墓碑先落文件（mind/tombstones.json），阶段 2 建表时再导入。
 */
internal data class MindCascadeForgetResult(
    val removedMemoryItems: Int,
    val removedFocusItems: Int,
    val removedRapportItems: Int,
    val deletedBriefs: Int,
    val writtenTombstones: Int,
)

internal class MindVaultException(
    val code: String,
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)
