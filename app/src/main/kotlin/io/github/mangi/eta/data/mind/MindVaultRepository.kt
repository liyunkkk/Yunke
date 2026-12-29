package io.github.mangi.eta.data.mind

import android.content.Context
import android.util.AtomicFile
import io.github.mangi.eta.data.model.AssistantStorage
import io.github.mangi.eta.data.repository.AgentMemoryException
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mind 卷仓储（阶段 1，移植自 Mangi-11/Eta c25c4193 并适配 YuNke 助手隔离）。
 *
 * 归属：YuNke 既有记忆按助手隔离（`memory/<assistantId>/MEMORY.md`），Mind 卷同范围隔离：
 * MEMORY 卷委托 [AgentMemoryRepository]，FOCUS/RAPPORT/briefs/墓碑位于
 * `memory/<assistantId>/mind/`，删助手时随记忆目录一并删除，不跨助手串读。
 *
 * 并发：每助手文件锁 + revision（内容 SHA-256）乐观校验。主会话 memory_write 与
 * mind_update 写同一 MEMORY.md 时，后写者 revision 不符得到 Conflict，不静默覆盖。
 */
internal object MindVaultRepository {
    const val MAX_BRIEF_BYTES = 64 * 1024
    const val MAX_BRIEFS_COUNT = 64
    const val TOMBSTONE_TTL_MS = 30L * 24 * 60 * 60 * 1_000L
    const val MAX_PROMPT_INDEX_CHARS = 4_000

    private const val MEMORY_ROOT_NAME = "memory"
    private const val MIND_DIR_NAME = "mind"
    private const val BRIEFS_DIR_NAME = "briefs"
    private const val TOMBSTONES_FILE_NAME = "tombstones.json"
    private const val TOMBSTONE_HASH_SALT = "eta-mind-tombstone:v1"
    private const val MAX_TOMBSTONES = 512
    private const val MAX_EXPORT_TOTAL_BYTES = 8L * 1024 * 1024

    private val SLUG_REGEX = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val NON_SLUG_CHARS = Regex("[^a-z0-9_-]+")

    private val vaultLock = Any()

    @Volatile
    private var rootDir: File? = null

    fun init(context: Context) {
        val filesDir = context.applicationContext.filesDir
        if (rootDir != filesDir) rootDir = filesDir
    }

    /** 单元测试注入临时根目录；生产代码走 [init]。 */
    internal fun initForTest(filesDir: File) {
        rootDir = filesDir
    }

    // ── 三卷文档 ──────────────────────────────────────────────────────────

    fun snapshot(assistantId: String, volume: MindVolume): MindVolumeSnapshot =
        withAssistantLock(assistantId) { snapshotLocked(assistantId, volume) }

    fun replaceVolumeIfRevision(
        assistantId: String,
        volume: MindVolume,
        content: String,
        expectedRevision: String,
    ): MindWriteResult = withAssistantLock(assistantId) {
        val current = snapshotLocked(assistantId, volume)
        if (current.revision != expectedRevision) {
            return@withAssistantLock MindWriteResult.Conflict(current)
        }
        if (current.content == content && !current.isDefaultSkeleton) {
            return@withAssistantLock MindWriteResult.Success(current)
        }
        commitVolumeLocked(assistantId, volume, content, expectedRevision)
    }

    fun upsertSectionItem(
        assistantId: String,
        volume: MindVolume,
        sectionTitle: String,
        itemText: String,
        replaceMatching: String? = null,
        expectedRevision: String? = null,
    ): MindWriteResult = withAssistantLock(assistantId) {
        val current = snapshotLocked(assistantId, volume)
        if (expectedRevision != null && current.revision != expectedRevision) {
            return@withAssistantLock MindWriteResult.Conflict(current)
        }
        val patch = MindMarkdownStructuredCodec.upsertSectionItem(
            markdown = current.content,
            sectionTitle = sectionTitle,
            newItemText = itemText,
            replaceMatching = replaceMatching,
            headingLevel = 2,
            createSectionIfMissing = true,
        )
        if (!patch.changed) return@withAssistantLock MindWriteResult.Success(current)
        when (val committed = commitVolumeLocked(assistantId, volume, patch.content, current.revision)) {
            is MindWriteResult.Success -> committed.copy(
                addedItems = listOfNotNull(patch.addedItem),
                removedItems = listOfNotNull(patch.replacedItem),
            )
            is MindWriteResult.Conflict -> committed
        }
    }

    fun deleteSectionItem(
        assistantId: String,
        volume: MindVolume,
        startLine: Int,
        endLine: Int = startLine,
        expectedText: String? = null,
        expectedRevision: String? = null,
    ): MindWriteResult = withAssistantLock(assistantId) {
        val current = snapshotLocked(assistantId, volume)
        if (expectedRevision != null && current.revision != expectedRevision) {
            return@withAssistantLock MindWriteResult.Conflict(current)
        }
        val updatedContent = MindMarkdownStructuredCodec.deleteItem(
            markdown = current.content,
            startLine = startLine,
            endLine = endLine,
            expectedText = expectedText,
            pruneEmptySubSectionHeading = volume == MindVolume.MEMORY,
        )
        when (val committed = commitVolumeLocked(assistantId, volume, updatedContent, current.revision)) {
            is MindWriteResult.Success -> committed.copy(
                removedItems = listOfNotNull(expectedText?.trim()?.takeIf { it.isNotEmpty() }),
            )
            is MindWriteResult.Conflict -> committed
        }
    }

    fun replaceSectionItem(
        assistantId: String,
        volume: MindVolume,
        startLine: Int,
        endLine: Int = startLine,
        expectedText: String? = null,
        newItemText: String,
        expectedRevision: String? = null,
    ): MindWriteResult = withAssistantLock(assistantId) {
        val current = snapshotLocked(assistantId, volume)
        if (expectedRevision != null && current.revision != expectedRevision) {
            return@withAssistantLock MindWriteResult.Conflict(current)
        }
        val updatedContent = MindMarkdownStructuredCodec.replaceItem(
            markdown = current.content,
            startLine = startLine,
            endLine = endLine,
            expectedText = expectedText,
            newItemText = newItemText,
            isBullet = true,
        )
        when (val committed = commitVolumeLocked(assistantId, volume, updatedContent, current.revision)) {
            is MindWriteResult.Success -> committed.copy(
                addedItems = listOfNotNull(newItemText.trim().takeIf { it.isNotEmpty() }),
                removedItems = listOfNotNull(expectedText?.trim()?.takeIf { it.isNotEmpty() }),
            )
            is MindWriteResult.Conflict -> committed
        }
    }

    // ── 简报 ──────────────────────────────────────────────────────────────

    fun isValidBriefSlug(slug: String): Boolean = SLUG_REGEX.matches(slug)

    fun sanitizeBriefSlug(raw: String, fallback: String = "brief"): String {
        val cleaned = raw.trim()
            .lowercase(Locale.ROOT)
            .replace(NON_SLUG_CHARS, "-")
            .trim('-', '_')
            .take(64)
            .trimEnd('-', '_')
        val candidate = when {
            cleaned.isEmpty() -> fallback
            cleaned[0].isLetterOrDigit() -> cleaned
            else -> "b-$cleaned".take(64)
        }
        return if (isValidBriefSlug(candidate)) candidate else "brief"
    }

    fun writeBrief(
        assistantId: String,
        slug: String,
        content: String,
        expectedRevision: String? = null,
        topicKey: String = "",
    ): MindBriefDocument = withAssistantLock(assistantId) {
        writeBriefLocked(assistantId, slug, content, expectedRevision, topicKey)
    }

    fun readBrief(assistantId: String, slug: String): MindBriefDocument? =
        withAssistantLock(assistantId) { readBriefLocked(assistantId, slug) }

    fun listBriefs(assistantId: String, limit: Int = 50): List<MindBriefSummary> =
        withAssistantLock(assistantId) {
            listAllBriefsLocked(assistantId).take(limit.coerceIn(1, MAX_BRIEFS_COUNT))
        }

    fun deleteBrief(assistantId: String, slug: String): Boolean =
        withAssistantLock(assistantId) { deleteBriefLocked(assistantId, slug) }

    // ── 级联遗忘与墓碑 ────────────────────────────────────────────────────

    fun computeSuppressionFingerprint(scope: String, rawValue: String): String {
        val base = if (scope == SCOPE_ITEM_TEXT || scope == SCOPE_TOPIC) {
            MindMarkdownStructuredCodec.stripItemDecorations(rawValue).ifEmpty { rawValue.trim() }
        } else {
            rawValue.trim()
        }
        val normalized = base.replace(WHITESPACE_REGEX, " ").lowercase(Locale.ROOT)
        return sha256("$TOMBSTONE_HASH_SALT:$scope:$normalized".toByteArray(Charsets.UTF_8))
    }

    /** 阶段 2 后台重扫接入前先供测试与后续调用；墓碑为无明文 SHA-256。 */
    fun isSuppressed(
        assistantId: String,
        queryOrTopic: String? = null,
        topicKey: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = withAssistantLock(assistantId) {
        val hashes = buildList {
            queryOrTopic?.trim()?.takeIf { it.isNotEmpty() }?.let {
                add(computeSuppressionFingerprint(SCOPE_TOPIC, it))
                add(computeSuppressionFingerprint(SCOPE_ITEM_TEXT, it))
            }
            topicKey?.trim()?.takeIf { it.isNotEmpty() }?.let {
                add(computeSuppressionFingerprint(SCOPE_TOPIC, it))
            }
        }.toSet()
        if (hashes.isEmpty()) return@withAssistantLock false
        readTombstonesLocked(assistantId).any { it.expiresAtMs > nowMs && it.fingerprint in hashes }
    }

    /** 导出文件版墓碑，供脉搏同步进 Room（阶段 2a）；文件仍是事实源。 */
    fun exportTombstones(assistantId: String): List<Tombstone> =
        withAssistantLock(assistantId) { readTombstonesLocked(assistantId) }

    fun cascadeForget(
        assistantId: String,
        query: String = "",
        topicKey: String? = null,
        briefSlug: String? = null,
        cleanRapport: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): MindCascadeForgetResult = withAssistantLock(assistantId) {
        val needle = query.trim()
        val cleanTopic = topicKey?.trim()?.takeIf { it.isNotEmpty() }
        val cleanBrief = briefSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (needle.isEmpty() && cleanTopic == null && cleanBrief == null) {
            throw MindVaultException("MIND_FORGET_EMPTY_TARGET", "请提供要遗忘的内容或主题标识")
        }
        val strippedNeedle = MindMarkdownStructuredCodec.stripItemDecorations(needle)
        val effectiveQuery = strippedNeedle.ifEmpty { needle }.ifEmpty { cleanTopic.orEmpty() }
        val removedTexts = mutableListOf<String>()
        val deletedBriefSlugs = linkedSetOf<String>()
        var removedMemory = 0
        var removedFocus = 0
        var removedRapport = 0
        var deletedBriefs = 0

        if (effectiveQuery.isNotEmpty()) {
            removedMemory = removeMatchingFromVolumeLocked(
                assistantId, MindVolume.MEMORY, effectiveQuery, removedTexts,
            )
            removedFocus = removeMatchingFromVolumeLocked(
                assistantId, MindVolume.FOCUS, effectiveQuery, removedTexts,
            )
            if (cleanRapport) {
                removedRapport = removeMatchingFromVolumeLocked(
                    assistantId, MindVolume.RAPPORT, effectiveQuery, removedTexts,
                )
            }
        }
        if (cleanBrief != null && isValidBriefSlug(cleanBrief) &&
            deleteBriefLocked(assistantId, cleanBrief)
        ) {
            deletedBriefs++
            deletedBriefSlugs += cleanBrief
        }
        if (cleanTopic != null || needle.isNotEmpty()) {
            val matchQuery = strippedNeedle.ifEmpty { needle }
            listAllBriefsLocked(assistantId).forEach { summary ->
                val topicMatches = cleanTopic != null &&
                    summary.topicKey.equals(cleanTopic, ignoreCase = true)
                val queryMatches = matchQuery.isNotEmpty() && (
                    summary.title.contains(matchQuery, ignoreCase = true) ||
                        summary.summary.contains(matchQuery, ignoreCase = true)
                    )
                if ((topicMatches || queryMatches) && deleteBriefLocked(assistantId, summary.slug)) {
                    deletedBriefs++
                    deletedBriefSlugs += summary.slug
                }
            }
        }

        val expiresAt = nowMs + TOMBSTONE_TTL_MS
        val newTombstones = linkedMapOf<String, Tombstone>()
        fun addTombstone(scope: String, rawValue: String?) {
            val value = rawValue?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val hash = computeSuppressionFingerprint(scope, value)
            newTombstones[hash] = Tombstone(hash, scope, nowMs, expiresAt)
        }
        addTombstone(SCOPE_TOPIC, cleanTopic)
        addTombstone(SCOPE_TOPIC, needle)
        addTombstone(SCOPE_ITEM_TEXT, needle)
        addTombstone(SCOPE_BRIEF, cleanBrief)
        deletedBriefSlugs.forEach { addTombstone(SCOPE_BRIEF, it) }
        removedTexts.forEach { addTombstone(SCOPE_ITEM_TEXT, it) }
        if (newTombstones.isNotEmpty()) {
            val merged = (readTombstonesLocked(assistantId).filter { it.expiresAtMs > nowMs } +
                newTombstones.values)
                .associateBy { it.fingerprint }
                .values
                .sortedByDescending { it.createdAtMs }
                .take(MAX_TOMBSTONES)
            writeTombstonesLocked(assistantId, merged)
        }
        MindCascadeForgetResult(
            removedMemoryItems = removedMemory,
            removedFocusItems = removedFocus,
            removedRapportItems = removedRapport,
            deletedBriefs = deletedBriefs,
            writtenTombstones = newTombstones.size,
        )
    }

    // ── 提示索引 ──────────────────────────────────────────────────────────

    /**
     * 开启 Mind 时注入系统提示的卷索引：FOCUS/RAPPORT 条目与简报标题，
     * 总长不超过 [maxChars]；全文按需用 mind_read 读取。无实际内容时返回空串。
     */
    fun promptIndex(assistantId: String, maxChars: Int = MAX_PROMPT_INDEX_CHARS): String =
        withAssistantLock(assistantId) {
            val focus = snapshotLocked(assistantId, MindVolume.FOCUS)
            val rapport = snapshotLocked(assistantId, MindVolume.RAPPORT)
            val briefs = listAllBriefsLocked(assistantId).take(10)
            val focusItems = MindMarkdownStructuredCodec.parse(focus.content).allItems()
            val rapportItems = MindMarkdownStructuredCodec.parse(rapport.content).allItems()
            if (focusItems.isEmpty() && rapportItems.isEmpty() && briefs.isEmpty()) {
                return@withAssistantLock ""
            }
            buildString {
                appendLine("主动记忆卷索引（全文与 revision 用 mind_read 读取，更新用 mind_update）：")
                if (focusItems.isNotEmpty()) {
                    appendLine("FOCUS.md（正在跟进/近期动态/待办想法）revision=${focus.revision}")
                    focusItems.forEach { appendLine("- [${it.sectionTitle}] ${it.text.take(160)}") }
                }
                if (rapportItems.isNotEmpty()) {
                    appendLine("RAPPORT.md（打扰时机/回复风格/偏好记录）revision=${rapport.revision}")
                    rapportItems.forEach { appendLine("- [${it.sectionTitle}] ${it.text.take(160)}") }
                }
                if (briefs.isNotEmpty()) {
                    appendLine("探索笔记 briefs/：")
                    briefs.forEach { appendLine("- ${it.slug}：${it.title.take(80)}") }
                }
            }.trim().take(maxChars.coerceAtLeast(0))
        }

    // ── 备份 / 复制 ───────────────────────────────────────────────────────

    /**
     * 导出全部助手的 Mind 卷（不含 MEMORY.md，它走既有 assistantMemories 字段，避免双写）。
     * 键：focus / rapport / briefs/<slug> / tombstones。
     */
    fun exportAll(): Map<String, Map<String, String>> = synchronized(vaultLock) {
        val memoryRoot = File(ensureRoot(), MEMORY_ROOT_NAME)
        if (!memoryRoot.isDirectory || Files.isSymbolicLink(memoryRoot.toPath())) {
            return@synchronized emptyMap()
        }
        val exported = linkedMapOf<String, Map<String, String>>()
        var totalBytes = 0L
        memoryRoot.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") && !Files.isSymbolicLink(it.toPath()) }
            .sortedBy { it.name }
            .forEach { assistantDir ->
                val id = runCatching { AssistantStorage.id(assistantDir.name) }.getOrNull()
                    ?: return@forEach
                val files = exportAssistantLocked(id)
                if (files.isNotEmpty()) {
                    totalBytes += files.values.sumOf { it.toByteArray(Charsets.UTF_8).size }
                    require(totalBytes <= MAX_EXPORT_TOTAL_BYTES) { "Mind 卷超过备份限制" }
                    exported[id] = files
                }
            }
        exported
    }

    /**
     * 全量替换 Mind 卷（与 MEMORY importAll 语义一致）：不在 [volumes] 中的助手
     * 其 mind 目录被删除。旧备份没有该字段时调用方不调用本方法，现有卷保留。
     */
    fun importAll(volumes: Map<String, Map<String, String>>) = synchronized(vaultLock) {
        val retained = volumes.keys.map { AssistantStorage.id(it) }.toSet()
        val memoryRoot = File(ensureRoot(), MEMORY_ROOT_NAME)
        memoryRoot.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") && it.name !in retained }
            .forEach { File(it, MIND_DIR_NAME).deleteRecursively() }
        volumes.forEach { (id, files) -> importAssistantLocked(id, files) }
    }

    fun copy(fromAssistantId: String, toAssistantId: String) = synchronized(vaultLock) {
        val files = exportAssistantLocked(fromAssistantId)
        if (files.isNotEmpty()) importAssistantLocked(toAssistantId, files)
    }

    // ── 内部实现 ──────────────────────────────────────────────────────────

    internal data class Tombstone(
        val fingerprint: String,
        val scope: String,
        val createdAtMs: Long,
        val expiresAtMs: Long,
    )

    private data class StoredBriefMeta(
        val slug: String,
        val title: String,
        val summary: String,
        val topicKey: String,
        val updatedAtMs: Long,
    )

    private fun ensureRoot(): File =
        checkNotNull(rootDir) { "MindVaultRepository.init(context) must be called in Application.onCreate()" }

    private fun assistantMemoryDir(assistantId: String): File =
        File(ensureRoot(), "$MEMORY_ROOT_NAME/${AssistantStorage.id(assistantId)}")

    private fun mindDir(assistantId: String): File = File(assistantMemoryDir(assistantId), MIND_DIR_NAME)

    private fun briefsDir(assistantId: String): File = File(mindDir(assistantId), BRIEFS_DIR_NAME)

    private fun <T> withAssistantLock(assistantId: String, block: () -> T): T = synchronized(vaultLock) {
        val id = AssistantStorage.id(assistantId)
        val lockDir = File(ensureRoot(), "$MEMORY_ROOT_NAME/.memory-locks")
        check(lockDir.mkdirs() || lockDir.isDirectory) { "无法创建记忆锁目录" }
        RandomAccessFile(File(lockDir, "$id-mind.lock"), "rw").use { file ->
            file.channel.lock().use {
                if (File(lockDir, "$id.deleted").exists()) {
                    throw MindVaultException("ASSISTANT_DELETED", "助手已删除，Mind 操作未执行")
                }
                block()
            }
        }
    }

    private fun snapshotLocked(assistantId: String, volume: MindVolume): MindVolumeSnapshot {
        if (volume == MindVolume.MEMORY) {
            val memory = try {
                AgentMemoryRepository.snapshot(assistantId)
            } catch (failure: AgentMemoryException) {
                throw MindVaultException(failure.code, failure.message ?: "无法读取记忆文件", failure)
            }
            val file = File(assistantMemoryDir(assistantId), MindVolume.MEMORY.fileName)
            return MindVolumeSnapshot(
                volume = volume,
                content = memory.content,
                revision = memory.revision,
                byteSize = memory.byteSize,
                lineCount = memory.lineCount,
                updatedAtMs = file.takeIf { it.isFile }?.lastModified() ?: 0L,
            )
        }
        val file = volumeFileLocked(assistantId, volume)
        if (!file.isFile) {
            val skeleton = MindMarkdownStructuredCodec.defaultSkeleton(volume)
            val bytes = skeleton.toByteArray(Charsets.UTF_8)
            return MindVolumeSnapshot(
                volume = volume,
                content = skeleton,
                revision = sha256(bytes),
                byteSize = bytes.size,
                lineCount = lineCountOf(skeleton),
                updatedAtMs = 0L,
                isDefaultSkeleton = true,
            )
        }
        val bytes = readBoundedBytes(file, volume.maxBytes)
        val content = MindMarkdownStructuredCodec.migrateLegacyTerminology(
            volume,
            bytes.toString(Charsets.UTF_8),
        )
        val effectiveBytes = content.toByteArray(Charsets.UTF_8)
        return MindVolumeSnapshot(
            volume = volume,
            content = content,
            revision = sha256(effectiveBytes),
            byteSize = effectiveBytes.size,
            lineCount = lineCountOf(content),
            updatedAtMs = file.lastModified(),
        )
    }

    private fun commitVolumeLocked(
        assistantId: String,
        volume: MindVolume,
        newContent: String,
        expectedRevision: String,
    ): MindWriteResult {
        val bytes = newContent.toByteArray(Charsets.UTF_8)
        if (bytes.size > volume.maxBytes) {
            throw MindVaultException(
                code = "MIND_VOLUME_TOO_LARGE",
                message = "${volume.fileName} 不能超过 ${volume.maxBytes / 1024} KiB",
            )
        }
        if (volume == MindVolume.MEMORY) {
            // 与主会话 memory_write 共用同一 revision 契约：并发写入一方必然冲突。
            return try {
                AgentMemoryRepository.replaceAll(newContent, assistantId, expectedRevision)
                MindWriteResult.Success(snapshotLocked(assistantId, volume))
            } catch (failure: AgentMemoryException) {
                if (failure.code == "MEMORY_CONFLICT") {
                    MindWriteResult.Conflict(snapshotLocked(assistantId, volume))
                } else {
                    throw MindVaultException(failure.code, failure.message ?: "记忆写入失败", failure)
                }
            }
        }
        writeAtomicBytes(volumeFileLocked(assistantId, volume), bytes)
        return MindWriteResult.Success(snapshotLocked(assistantId, volume))
    }

    private fun removeMatchingFromVolumeLocked(
        assistantId: String,
        volume: MindVolume,
        query: String,
        removedCollector: MutableList<String>,
    ): Int {
        val current = snapshotLocked(assistantId, volume)
        if (current.isDefaultSkeleton) return 0
        val removal = MindMarkdownStructuredCodec.removeMatchingItems(
            markdown = current.content,
            query = query,
            pruneEmptySubSections = volume == MindVolume.MEMORY,
        )
        if (removal.removedItems.isEmpty()) return 0
        when (val committed = commitVolumeLocked(assistantId, volume, removal.content, current.revision)) {
            is MindWriteResult.Success -> {
                removedCollector += removal.removedItems.map { it.text }
                return removal.removedItems.size
            }
            is MindWriteResult.Conflict -> throw MindVaultException(
                "MIND_CONFLICT",
                "${volume.fileName} 已发生变化，请重试遗忘操作",
            )
        }
    }

    private fun volumeFileLocked(assistantId: String, volume: MindVolume): File {
        require(volume != MindVolume.MEMORY) { "MEMORY 卷委托 AgentMemoryRepository 存储" }
        val dir = mindDir(assistantId)
        ensureSafeDirectory(dir)
        val file = File(dir, volume.fileName)
        if (Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            Files.isSymbolicLink(file.toPath())
        ) {
            throw MindVaultException("MIND_UNSAFE_PATH", "${volume.fileName} 不能为符号链接")
        }
        return file
    }

    private fun writeBriefLocked(
        assistantId: String,
        slug: String,
        content: String,
        expectedRevision: String?,
        topicKey: String,
    ): MindBriefDocument {
        val briefFile = resolveBriefFileLocked(assistantId, slug)
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BRIEF_BYTES) {
            throw MindVaultException(
                code = "MIND_BRIEF_TOO_LARGE",
                message = "单篇简报不能超过 ${MAX_BRIEF_BYTES / 1024} KiB",
            )
        }
        if (expectedRevision != null) {
            val existingRevision = if (briefFile.isFile) {
                sha256(readBoundedBytes(briefFile, MAX_BRIEF_BYTES))
            } else {
                sha256(ByteArray(0))
            }
            if (existingRevision != expectedRevision) {
                throw MindVaultException("MIND_BRIEF_CONFLICT", "简报已发生变化，请重新读取后再更新")
            }
        }
        writeAtomicBytes(briefFile, bytes)
        val nowMs = System.currentTimeMillis()
        val (title, summary) = MindMarkdownStructuredCodec.extractBriefTitleAndSummary(content, slug)
        val meta = StoredBriefMeta(
            slug = slug,
            title = title,
            summary = summary,
            topicKey = topicKey.trim().take(128),
            updatedAtMs = nowMs,
        )
        runCatching {
            val json = JSONObject()
                .put("slug", meta.slug)
                .put("title", meta.title)
                .put("summary", meta.summary)
                .put("topic_key", meta.topicKey)
                .put("updated_at_ms", meta.updatedAtMs)
            writeAtomicBytes(
                resolveBriefMetaFileLocked(assistantId, slug),
                json.toString().toByteArray(Charsets.UTF_8),
            )
        }
        pruneBriefsIfNeededLocked(assistantId, protectedSlug = slug)
        return MindBriefDocument(
            slug = slug,
            title = title,
            summary = summary,
            content = content,
            revision = sha256(bytes),
            byteSize = bytes.size,
            lineCount = lineCountOf(content),
            updatedAtMs = nowMs,
            topicKey = meta.topicKey,
        )
    }

    private fun readBriefLocked(assistantId: String, slug: String): MindBriefDocument? {
        if (!isValidBriefSlug(slug)) return null
        val briefFile = runCatching { resolveBriefFileLocked(assistantId, slug) }.getOrNull()
            ?: return null
        if (!briefFile.isFile || Files.isSymbolicLink(briefFile.toPath())) return null
        val bytes = runCatching { readBoundedBytes(briefFile, MAX_BRIEF_BYTES) }.getOrNull()
            ?: return null
        val content = bytes.toString(Charsets.UTF_8)
        val meta = readBriefMetaLocked(assistantId, slug)
        val (parsedTitle, parsedSummary) =
            MindMarkdownStructuredCodec.extractBriefTitleAndSummary(content, slug)
        return MindBriefDocument(
            slug = slug,
            title = meta?.title?.takeIf { it.isNotBlank() } ?: parsedTitle,
            summary = meta?.summary?.takeIf { it.isNotBlank() } ?: parsedSummary,
            content = content,
            revision = sha256(bytes),
            byteSize = bytes.size,
            lineCount = lineCountOf(content),
            updatedAtMs = meta?.updatedAtMs?.takeIf { it > 0L } ?: briefFile.lastModified(),
            topicKey = meta?.topicKey.orEmpty(),
        )
    }

    private fun listAllBriefsLocked(assistantId: String): List<MindBriefSummary> {
        val dir = briefsDir(assistantId)
        if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) return emptyList()
        val canonicalRoot = runCatching { dir.canonicalFile.toPath() }.getOrNull() ?: return emptyList()
        return dir.listFiles().orEmpty()
            .asSequence()
            .filter { file ->
                file.isFile && file.name.endsWith(".md") &&
                    !Files.isSymbolicLink(file.toPath()) &&
                    runCatching { file.canonicalFile.toPath().startsWith(canonicalRoot) }
                        .getOrDefault(false)
            }
            .mapNotNull { file ->
                val slug = file.name.removeSuffix(".md")
                if (!isValidBriefSlug(slug)) return@mapNotNull null
                readBriefLocked(assistantId, slug)?.toSummary()
            }
            .sortedByDescending { it.updatedAtMs }
            .toList()
    }

    private fun deleteBriefLocked(assistantId: String, slug: String): Boolean {
        if (!isValidBriefSlug(slug)) return false
        val briefFile = runCatching { resolveBriefFileLocked(assistantId, slug) }.getOrNull()
            ?: return false
        val existed = briefFile.isFile
        if (existed) {
            AtomicFile(briefFile).delete()
        }
        runCatching {
            AtomicFile(resolveBriefMetaFileLocked(assistantId, slug)).delete()
        }
        return existed && !briefFile.exists()
    }

    private fun pruneBriefsIfNeededLocked(assistantId: String, protectedSlug: String) {
        val briefs = listAllBriefsLocked(assistantId)
        if (briefs.size <= MAX_BRIEFS_COUNT) return
        briefs.sortedBy { it.updatedAtMs }
            .filter { it.slug != protectedSlug }
            .take(briefs.size - MAX_BRIEFS_COUNT)
            .forEach { deleteBriefLocked(assistantId, it.slug) }
    }

    private fun readBriefMetaLocked(assistantId: String, slug: String): StoredBriefMeta? {
        val metaFile = runCatching { resolveBriefMetaFileLocked(assistantId, slug) }.getOrNull()
            ?: return null
        if (!metaFile.isFile || Files.isSymbolicLink(metaFile.toPath())) return null
        return runCatching {
            val json = JSONObject(readBoundedBytes(metaFile, 16 * 1024).toString(Charsets.UTF_8))
            StoredBriefMeta(
                slug = json.optString("slug", slug),
                title = json.optString("title"),
                summary = json.optString("summary"),
                topicKey = json.optString("topic_key"),
                updatedAtMs = json.optLong("updated_at_ms"),
            )
        }.getOrNull()
    }

    private fun resolveBriefFileLocked(assistantId: String, slug: String): File =
        resolveSafeChildInBriefsLocked(assistantId, "$slug.md", slug)

    private fun resolveBriefMetaFileLocked(assistantId: String, slug: String): File =
        resolveSafeChildInBriefsLocked(assistantId, "$slug.meta.json", slug)

    private fun resolveSafeChildInBriefsLocked(
        assistantId: String,
        fileName: String,
        slug: String,
    ): File {
        require(isValidBriefSlug(slug)) { "简报 slug 无效：$slug" }
        val dir = briefsDir(assistantId)
        ensureSafeDirectory(dir)
        val canonicalDir = dir.canonicalFile
        val target = File(canonicalDir, fileName)
        if (target.canonicalFile.parentFile != canonicalDir) {
            throw MindVaultException("MIND_UNSAFE_PATH", "简报路径越界")
        }
        if (Files.exists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            Files.isSymbolicLink(target.toPath())
        ) {
            throw MindVaultException("MIND_UNSAFE_PATH", "简报文件不能为符号链接")
        }
        return target
    }

    private fun readTombstonesLocked(assistantId: String): List<Tombstone> {
        val file = File(mindDir(assistantId), TOMBSTONES_FILE_NAME)
        if (!file.isFile || Files.isSymbolicLink(file.toPath())) return emptyList()
        return runCatching {
            val array = JSONArray(readBoundedBytes(file, 256 * 1024).toString(Charsets.UTF_8))
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val fingerprint = item.optString("fingerprint")
                    if (fingerprint.isEmpty()) continue
                    add(
                        Tombstone(
                            fingerprint = fingerprint,
                            scope = item.optString("scope"),
                            createdAtMs = item.optLong("created_at_ms"),
                            expiresAtMs = item.optLong("expires_at_ms"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeTombstonesLocked(assistantId: String, tombstones: List<Tombstone>) {
        val dir = mindDir(assistantId)
        ensureSafeDirectory(dir)
        val array = JSONArray()
        tombstones.forEach { tombstone ->
            array.put(
                JSONObject()
                    .put("fingerprint", tombstone.fingerprint)
                    .put("scope", tombstone.scope)
                    .put("created_at_ms", tombstone.createdAtMs)
                    .put("expires_at_ms", tombstone.expiresAtMs),
            )
        }
        writeAtomicBytes(
            File(dir, TOMBSTONES_FILE_NAME),
            array.toString().toByteArray(Charsets.UTF_8),
        )
    }

    private fun exportAssistantLocked(assistantId: String): Map<String, String> {
        val dir = mindDir(assistantId)
        if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) return emptyMap()
        val files = linkedMapOf<String, String>()
        listOf(MindVolume.FOCUS, MindVolume.RAPPORT).forEach { volume ->
            val file = File(dir, volume.fileName)
            if (file.isFile && !Files.isSymbolicLink(file.toPath())) {
                files[volume.wireName] =
                    readBoundedBytes(file, volume.maxBytes).toString(Charsets.UTF_8)
            }
        }
        listAllBriefsLocked(assistantId).forEach { summary ->
            readBriefLocked(assistantId, summary.slug)?.let { brief ->
                files["$BRIEFS_DIR_NAME/${brief.slug}"] = brief.content
            }
        }
        val tombstones = File(dir, TOMBSTONES_FILE_NAME)
        if (tombstones.isFile && !Files.isSymbolicLink(tombstones.toPath())) {
            files["tombstones"] = readBoundedBytes(tombstones, 256 * 1024).toString(Charsets.UTF_8)
        }
        return files
    }

    private fun importAssistantLocked(assistantId: String, files: Map<String, String>) {
        val id = AssistantStorage.id(assistantId)
        val dir = mindDir(id)
        ensureSafeDirectory(dir)
        listOf(MindVolume.FOCUS, MindVolume.RAPPORT).forEach { volume ->
            val content = files[volume.wireName]
            val file = File(dir, volume.fileName)
            if (content == null) {
                if (file.exists()) AtomicFile(file).delete()
            } else {
                val bytes = content.toByteArray(Charsets.UTF_8)
                require(bytes.size <= volume.maxBytes) { "${volume.fileName} 超过备份限制" }
                writeAtomicBytes(file, bytes)
            }
        }
        val briefEntries = files.entries.filter { it.key.startsWith("$BRIEFS_DIR_NAME/") }
        require(briefEntries.size <= MAX_BRIEFS_COUNT) { "简报数量超过备份限制" }
        val retainedSlugs = briefEntries.map { it.key.removePrefix("$BRIEFS_DIR_NAME/") }.toSet()
        listAllBriefsLocked(id).forEach { summary ->
            if (summary.slug !in retainedSlugs) deleteBriefLocked(id, summary.slug)
        }
        briefEntries.forEach { (key, content) ->
            val slug = key.removePrefix("$BRIEFS_DIR_NAME/")
            require(isValidBriefSlug(slug)) { "简报 slug 无效" }
            writeBriefLocked(id, slug, content, expectedRevision = null, topicKey = "")
        }
        val tombstones = files["tombstones"]
        val tombstoneFile = File(dir, TOMBSTONES_FILE_NAME)
        if (tombstones == null) {
            if (tombstoneFile.exists()) AtomicFile(tombstoneFile).delete()
        } else {
            val bytes = tombstones.toByteArray(Charsets.UTF_8)
            require(bytes.size <= 256 * 1024) { "墓碑文件超过备份限制" }
            // 只接受合法 JSON 数组，避免把任意内容写进墓碑文件。
            JSONArray(tombstones)
            writeAtomicBytes(tombstoneFile, bytes)
        }
        val unknownKeys = files.keys - setOf("focus", "rapport", "tombstones") -
            briefEntries.map { it.key }.toSet()
        require(unknownKeys.isEmpty()) { "Mind 备份存在未知条目" }
    }

    private fun ensureSafeDirectory(dir: File) {
        if (Files.exists(dir.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            Files.isSymbolicLink(dir.toPath())
        ) {
            throw MindVaultException("MIND_UNSAFE_PATH", "Mind 目录不能为符号链接")
        }
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            throw MindVaultException("MIND_WRITE_FAILED", "无法创建 Mind 目录")
        }
        // mind 目录必须位于该助手记忆目录内，防符号链接父级穿越。
        val canonical = dir.canonicalFile
        val memoryRoot = File(ensureRoot(), MEMORY_ROOT_NAME).canonicalFile
        if (!canonical.toPath().startsWith(memoryRoot.toPath())) {
            throw MindVaultException("MIND_UNSAFE_PATH", "Mind 目录路径越界")
        }
    }

    private fun readBoundedBytes(file: File, maxBytes: Int): ByteArray {
        val bytes = try {
            AtomicFile(file).openRead().use { it.readNBytes(maxBytes + 1) }
        } catch (failure: IOException) {
            throw MindVaultException("MIND_READ_FAILED", "无法读取 ${file.name}", failure)
        }
        if (bytes.size > maxBytes) {
            throw MindVaultException("MIND_TOO_LARGE", "${file.name} 超过大小上限")
        }
        return bytes
    }

    private fun writeAtomicBytes(target: File, bytes: ByteArray) {
        target.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
                throw MindVaultException("MIND_WRITE_FAILED", "无法创建目录")
            }
        }
        val atomicFile = AtomicFile(target)
        val output = try {
            atomicFile.startWrite()
        } catch (failure: IOException) {
            throw MindVaultException("MIND_WRITE_FAILED", "无法开始写入 ${target.name}", failure)
        }
        try {
            output.write(bytes)
            atomicFile.finishWrite(output)
        } catch (failure: Throwable) {
            atomicFile.failWrite(output)
            throw MindVaultException("MIND_WRITE_FAILED", "无法保存 ${target.name}", failure)
        }
    }

    private fun lineCountOf(content: String): Int =
        if (content.isEmpty()) 0 else content.count { it == '\n' } + 1

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(separator = "") { byte ->
                (byte.toInt() and 0xff).toString(16).padStart(2, '0')
            }

    private const val SCOPE_TOPIC = "topic"
    private const val SCOPE_ITEM_TEXT = "item_text"
    private const val SCOPE_BRIEF = "brief"
}
