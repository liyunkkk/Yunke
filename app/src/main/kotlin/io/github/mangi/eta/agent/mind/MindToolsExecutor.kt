package io.github.mangi.eta.agent.mind

import io.github.mangi.eta.agent.model.AgentMindToolCatalog
import io.github.mangi.eta.data.mind.MindMarkdownStructuredCodec
import io.github.mangi.eta.data.mind.MindVaultException
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.mind.MindVolume
import io.github.mangi.eta.data.mind.MindWriteResult
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mind 四工具执行器（移植自 Mangi-11/Eta c25c4193 阶段 1）。
 *
 * [enabled] 为总开关与助手记忆开关的合取，执行时再查一次（目录隐藏之外 fail-closed）；
 * 卷内容不写日志，结果由敏感工具策略标记不进持久会话。
 */
internal class MindToolsExecutor(
    private val assistantId: String,
    private val enabled: () -> Boolean,
) {
    fun execute(toolName: String, args: JSONObject): String {
        if (!enabled()) {
            return errorJson("MIND_DISABLED", "主动记忆已关闭，本次未执行")
        }
        return try {
            when (toolName) {
                AgentMindToolCatalog.READ -> executeRead(args)
                AgentMindToolCatalog.UPDATE -> executeUpdate(args)
                AgentMindToolCatalog.WRITE_BRIEF -> executeWriteBrief(args)
                AgentMindToolCatalog.FORGET -> executeForget(args)
                else -> errorJson("UNKNOWN_TOOL", "未知 Mind 工具：$toolName")
            }
        } catch (failure: MindVaultException) {
            errorJson(failure.code, failure.message ?: "Mind 操作失败")
        } catch (failure: IllegalArgumentException) {
            errorJson("INVALID_ARGUMENT", failure.message ?: "参数无效")
        }
    }

    private fun executeRead(args: JSONObject): String {
        val rawSlug = args.optString("slug").trim().take(64)
        val rawVolume = args.optString("volume", "focus").trim().lowercase(Locale.ROOT)
        val query = args.optString("query").trim().take(300)
        val maxChars = args.optInt("max_chars", DEFAULT_READ_MAX_CHARS)
            .coerceIn(MIN_READ_MAX_CHARS, MAX_READ_MAX_CHARS)

        if (rawSlug.isNotEmpty()) {
            val cleanSlug = MindVaultRepository.sanitizeBriefSlug(rawSlug)
            val brief = MindVaultRepository.readBrief(assistantId, cleanSlug)
                ?: return errorJson("MIND_BRIEF_NOT_FOUND", "未找到探索笔记：$cleanSlug")
            val body = filterAndBoundContent(brief.content, query, maxChars)
            return JSONObject()
                .put("ok", true)
                .put("volume", "briefs")
                .put("slug", brief.slug)
                .put("title", brief.title)
                .put("summary", brief.summary)
                .put("revision", brief.revision)
                .put("updated_at_ms", brief.updatedAtMs)
                .put("topic_key", brief.topicKey)
                .put("content", body.text)
                .put("has_more", body.truncated)
                .also { if (body.matchedCount != null) it.put("matched_count", body.matchedCount) }
                .toString()
        }

        if (rawVolume == "brief" || rawVolume == "briefs") {
            val briefs = MindVaultRepository.listBriefs(assistantId, limit = 50)
            val filtered = if (query.isEmpty()) {
                briefs
            } else {
                briefs.filter { item ->
                    item.title.contains(query, ignoreCase = true) ||
                        item.summary.contains(query, ignoreCase = true) ||
                        item.slug.contains(query, ignoreCase = true) ||
                        item.topicKey.contains(query, ignoreCase = true)
                }
            }
            val array = JSONArray().also { arr ->
                filtered.forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("slug", item.slug)
                            .put("title", item.title)
                            .put("summary", item.summary)
                            .put("topic_key", item.topicKey)
                            .put("updated_at_ms", item.updatedAtMs)
                            .put("revision", item.revision),
                    )
                }
            }
            return JSONObject()
                .put("ok", true)
                .put("volume", "briefs")
                .put("briefs", array)
                .put("count", array.length())
                .also { if (query.isNotEmpty()) it.put("matched_count", array.length()) }
                .toString()
        }

        if (rawVolume == "all") {
            val perVolumeCap = (maxChars / 3).coerceAtLeast(800)
            val volumesObj = JSONObject()
            var totalMatched = 0
            for (volume in listOf(MindVolume.FOCUS, MindVolume.RAPPORT, MindVolume.MEMORY)) {
                val snapshot = MindVaultRepository.snapshot(assistantId, volume)
                val projected = filterAndBoundContent(snapshot.content, query, perVolumeCap)
                if (projected.matchedCount != null) totalMatched += projected.matchedCount
                volumesObj.put(
                    volume.wireName,
                    JSONObject()
                        .put("file", volume.fileName)
                        .put("revision", snapshot.revision)
                        .put("content", projected.text)
                        .put("has_more", projected.truncated),
                )
            }
            val recentBriefs = JSONArray().also { arr ->
                MindVaultRepository.listBriefs(assistantId, limit = 10).forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("slug", item.slug)
                            .put("title", item.title)
                            .put("summary", item.summary),
                    )
                }
            }
            return JSONObject()
                .put("ok", true)
                .put("volume", "all")
                .put("volumes", volumesObj)
                .put("recent_briefs", recentBriefs)
                .also { if (query.isNotEmpty()) it.put("matched_count", totalMatched) }
                .toString()
        }

        val volume = MindVolume.fromWireName(rawVolume)
            ?: return errorJson(
                "INVALID_ARGUMENT",
                "不支持的 volume：$rawVolume（可选 focus、rapport、memory、briefs、all）",
            )
        val snapshot = MindVaultRepository.snapshot(assistantId, volume)
        val projected = filterAndBoundContent(snapshot.content, query, maxChars)
        return JSONObject()
            .put("ok", true)
            .put("volume", volume.wireName)
            .put("file", volume.fileName)
            .put("revision", snapshot.revision)
            .put("line_count", snapshot.lineCount)
            .put("content", projected.text)
            .put("has_more", projected.truncated)
            .also { if (projected.matchedCount != null) it.put("matched_count", projected.matchedCount) }
            .toString()
    }

    private fun executeUpdate(args: JSONObject): String {
        val rawVolume = args.optString("volume").trim()
        val volume = MindVolume.fromWireName(rawVolume)
            ?: return errorJson("INVALID_ARGUMENT", "无效的目标卷：$rawVolume（可选 focus、rapport、memory）")
        val action = args.optString("action").trim().lowercase(Locale.ROOT)
        val expectedRevision = args.optString("expected_revision").trim().takeIf { it.isNotEmpty() }
        if (expectedRevision != null && expectedRevision.length != 64) {
            return errorJson("INVALID_ARGUMENT", "expected_revision 必须是 64 位 SHA-256")
        }
        val section = args.optString("section").trim().take(80)
            .ifEmpty { defaultSectionFor(volume) }
        val content = args.optString("content").trim().take(2_000)
        val oldText = args.optString("old_text").trim().take(2_000).takeIf { it.isNotEmpty() }
        val startLine = args.optInt("start_line", -1)
        val endLine = args.optInt("end_line", startLine).coerceAtLeast(startLine)

        if (containsObviousSecret(content)) {
            return errorJson("SECRET_REJECTED", "禁止向记忆卷写入密钥、令牌或一次性验证码")
        }

        return when (action) {
            "upsert", "add" -> {
                if (content.isEmpty()) {
                    return errorJson("INVALID_ARGUMENT", "$action 操作必须提供非空 content")
                }
                toWriteResultJson(
                    volume,
                    action,
                    MindVaultRepository.upsertSectionItem(
                        assistantId = assistantId,
                        volume = volume,
                        sectionTitle = section,
                        itemText = content,
                        replaceMatching = if (action == "upsert") oldText else null,
                        expectedRevision = expectedRevision,
                    ),
                )
            }

            "replace" -> {
                if (startLine > 0) {
                    toWriteResultJson(
                        volume,
                        action,
                        MindVaultRepository.replaceSectionItem(
                            assistantId = assistantId,
                            volume = volume,
                            startLine = startLine,
                            endLine = endLine,
                            expectedText = oldText,
                            newItemText = content,
                            expectedRevision = expectedRevision,
                        ),
                    )
                } else if (oldText != null && content.isNotEmpty()) {
                    toWriteResultJson(
                        volume,
                        action,
                        MindVaultRepository.upsertSectionItem(
                            assistantId = assistantId,
                            volume = volume,
                            sectionTitle = section,
                            itemText = content,
                            replaceMatching = oldText,
                            expectedRevision = expectedRevision,
                        ),
                    )
                } else {
                    errorJson("INVALID_ARGUMENT", "replace 操作需要提供 start_line 或同时提供 old_text 与非空 content")
                }
            }

            "remove" -> {
                if (startLine > 0) {
                    toWriteResultJson(
                        volume,
                        action,
                        MindVaultRepository.deleteSectionItem(
                            assistantId = assistantId,
                            volume = volume,
                            startLine = startLine,
                            endLine = endLine,
                            expectedText = oldText,
                            expectedRevision = expectedRevision,
                        ),
                    )
                } else {
                    val needle = oldText ?: content.takeIf { it.isNotEmpty() }
                        ?: return errorJson("INVALID_ARGUMENT", "remove 操作需要提供 old_text、content 或 start_line")
                    val current = MindVaultRepository.snapshot(assistantId, volume)
                    if (expectedRevision != null && current.revision != expectedRevision) {
                        return conflictJson(volume, current.revision)
                    }
                    val removal = MindMarkdownStructuredCodec.removeMatchingItems(
                        current.content,
                        needle,
                    )
                    if (removal.removedItems.isEmpty()) {
                        return JSONObject()
                            .put("ok", true)
                            .put("volume", volume.wireName)
                            .put("action", action)
                            .put("changed", false)
                            .put("removed_count", 0)
                            .put("revision", current.revision)
                            .toString()
                    }
                    when (
                        val committed = MindVaultRepository.replaceVolumeIfRevision(
                            assistantId = assistantId,
                            volume = volume,
                            content = removal.content,
                            expectedRevision = current.revision,
                        )
                    ) {
                        is MindWriteResult.Conflict -> conflictJson(volume, committed.snapshot.revision)
                        is MindWriteResult.Success -> JSONObject()
                            .put("ok", true)
                            .put("volume", volume.wireName)
                            .put("action", action)
                            .put("changed", true)
                            .put("removed_count", removal.removedItems.size)
                            .put("revision", committed.snapshot.revision)
                            .toString()
                    }
                }
            }

            else -> errorJson("INVALID_ARGUMENT", "不支持的 action：$action（可选 upsert、add、replace、remove）")
        }
    }

    private fun executeWriteBrief(args: JSONObject): String {
        val rawSlug = args.optString("slug").trim().take(64)
        val rawTitle = args.optString("title").trim().take(120)
        val rawContent = args.optString("content").trim().take(48_000)
        if (rawContent.isEmpty()) {
            return errorJson("INVALID_ARGUMENT", "探索笔记 content 不能为空")
        }
        if (containsObviousSecret(rawContent)) {
            return errorJson("SECRET_REJECTED", "禁止向探索笔记写入密钥、令牌或一次性验证码")
        }
        val slug = MindVaultRepository.sanitizeBriefSlug(rawSlug.ifEmpty { rawTitle })
        val normalizedMarkdown = if (rawTitle.isNotEmpty() && !rawContent.startsWith("#")) {
            "# $rawTitle\n\n$rawContent"
        } else {
            rawContent
        }
        val doc = MindVaultRepository.writeBrief(
            assistantId = assistantId,
            slug = slug,
            content = normalizedMarkdown,
            topicKey = args.optString("topic_key").trim().take(128),
        )
        return JSONObject()
            .put("ok", true)
            .put("slug", doc.slug)
            .put("title", doc.title)
            .put("summary", doc.summary)
            .put("revision", doc.revision)
            .toString()
    }

    private fun executeForget(args: JSONObject): String {
        val query = args.optString("query").trim().take(300)
        val topicKey = args.optString("topic_key").trim().take(128).takeIf { it.isNotEmpty() }
        val briefSlug = args.optString("brief_slug").trim().take(64).takeIf { it.isNotEmpty() }
        val cleanRapport = args.optBoolean("clean_rapport", false)
        val result = MindVaultRepository.cascadeForget(
            assistantId = assistantId,
            query = query,
            topicKey = topicKey,
            briefSlug = briefSlug,
            cleanRapport = cleanRapport,
        )
        return JSONObject()
            .put("ok", true)
            .put("removed_entries", result.removedMemoryItems + result.removedFocusItems + result.removedRapportItems)
            .put("removed_memory_items", result.removedMemoryItems)
            .put("removed_focus_items", result.removedFocusItems)
            .put("removed_rapport_items", result.removedRapportItems)
            .put("deleted_briefs", result.deletedBriefs)
            .put("written_tombstones", result.writtenTombstones)
            .toString()
    }

    private fun toWriteResultJson(
        volume: MindVolume,
        action: String,
        result: MindWriteResult,
    ): String = when (result) {
        is MindWriteResult.Conflict -> conflictJson(volume, result.snapshot.revision)
        is MindWriteResult.Success -> {
            val added = result.addedItems.size
            val removed = result.removedItems.size
            val isReplace = added > 0 && removed > 0
            JSONObject()
                .put("ok", true)
                .put("volume", volume.wireName)
                .put("action", action)
                .put("changed", added > 0 || removed > 0)
                .put("added_count", if (isReplace) 0 else added)
                .put("updated_count", if (isReplace) added else 0)
                .put("removed_count", if (isReplace) 0 else removed)
                .put("revision", result.snapshot.revision)
                .toString()
        }
    }

    private fun conflictJson(volume: MindVolume, latestRevision: String): String =
        JSONObject()
            .put("ok", false)
            .put("code", "MIND_CONFLICT")
            .put("volume", volume.wireName)
            .put("revision", latestRevision)
            .put("message", "${volume.fileName} 已发生变化，请先调用 mind_read 获取最新内容后重试")
            .toString()

    private fun defaultSectionFor(volume: MindVolume): String = when (volume) {
        MindVolume.FOCUS -> MindMarkdownStructuredCodec.FOCUS_SECTION_ACTIVE
        MindVolume.RAPPORT -> MindMarkdownStructuredCodec.RAPPORT_SECTION_BOUNDARIES
        MindVolume.MEMORY -> MindMarkdownStructuredCodec.MEMORY_SECTION_CORE
    }

    private data class ProjectedContent(
        val text: String,
        val truncated: Boolean,
        val matchedCount: Int?,
    )

    private fun filterAndBoundContent(
        rawContent: String,
        query: String,
        maxChars: Int,
    ): ProjectedContent {
        if (query.isEmpty()) {
            val truncated = rawContent.length > maxChars
            return ProjectedContent(
                text = if (truncated) rawContent.take(maxChars) else rawContent,
                truncated = truncated,
                matchedCount = null,
            )
        }
        val doc = MindMarkdownStructuredCodec.parse(rawContent)
        val matchedSections = buildList {
            for (section in doc.sections) {
                val sectionMatches = section.title.contains(query, ignoreCase = true)
                val items = if (sectionMatches) {
                    section.items
                } else {
                    section.items.filter { it.text.contains(query, ignoreCase = true) }
                }
                if (items.isNotEmpty()) add(section to items)
            }
        }
        val matchedCount = matchedSections.sumOf { it.second.size }
        if (matchedCount == 0) {
            val rawLines = rawContent.lines().filter { it.contains(query, ignoreCase = true) }
            val joined = rawLines.joinToString("\n")
            val truncated = joined.length > maxChars
            return ProjectedContent(
                text = if (truncated) joined.take(maxChars) else joined,
                truncated = truncated,
                matchedCount = rawLines.size,
            )
        }
        val rendered = buildString {
            matchedSections.forEachIndexed { index, (section, items) ->
                if (index > 0) append("\n\n")
                if (section.title.isNotEmpty()) {
                    append("#".repeat(section.level.coerceIn(1, 2))).append(' ')
                        .appendLine(section.title)
                }
                items.forEach { item -> appendLine(item.rawLines.joinToString("\n")) }
            }
        }.trim()
        val truncated = rendered.length > maxChars
        return ProjectedContent(
            text = if (truncated) rendered.take(maxChars) else rendered,
            truncated = truncated,
            matchedCount = matchedCount,
        )
    }

    private fun containsObviousSecret(text: String): Boolean =
        text.isNotEmpty() && OBVIOUS_SECRET_REGEX.containsMatchIn(text)

    private fun errorJson(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("code", code)
            .put("message", message)
            .toString()

    private companion object {
        const val MIN_READ_MAX_CHARS = 1_000
        const val DEFAULT_READ_MAX_CHARS = 12_000
        const val MAX_READ_MAX_CHARS = 32_000
        val OBVIOUS_SECRET_REGEX =
            Regex("(?i)\\b(?:sk-[A-Za-z0-9_-]{16,}|ghp_[A-Za-z0-9]{20,}|AIza[0-9A-Za-z_-]{20,})\\b")
    }
}
