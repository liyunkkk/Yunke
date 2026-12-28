package io.github.mangi.eta.ui.model

/**
 * 斜杠面板内置命令（补缺口版，借鉴上游 64f0c309 的命令语义）。
 * 均为本地动作、不发给模型；动作本体复用现有入口，这里只定义命令表与候选规则。
 */
internal enum class SlashCommandId {
    STOP,
    COMPACT,
    TERMINAL,
    BROWSER,
    EXPORT,
}

internal data class SlashCommandSpec(
    val id: SlashCommandId,
    val name: String,
    val aliases: List<String>,
)

internal data class SlashCommandCandidate(
    val spec: SlashCommandSpec,
    val enabled: Boolean,
)

/** 子序列模糊匹配：精确 > 前缀 > 包含 > 子序列，同档按位置/跨度扣分。 */
internal object SlashFuzzy {
    fun score(query: String, fields: List<String>): Int? {
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) return 0
        return fields.mapNotNull { scoreField(normalized, it.lowercase()) }.maxOrNull()
    }

    private fun scoreField(query: String, field: String): Int? {
        if (field.isEmpty()) return null
        if (field == query) return 1000
        if (field.startsWith(query)) return 800 - (field.length - query.length).coerceAtMost(99)
        val containsAt = field.indexOf(query)
        if (containsAt >= 0) return 600 - containsAt.coerceAtMost(99)
        var searchFrom = 0
        var firstMatch = -1
        var lastMatch = -1
        for (char in query) {
            val index = field.indexOf(char, searchFrom)
            if (index < 0) return null
            if (firstMatch < 0) firstMatch = index
            lastMatch = index
            searchFrom = index + 1
        }
        val span = lastMatch - firstMatch + 1
        return 400 - (span - query.length).coerceAtMost(99) - firstMatch.coerceAtMost(99)
    }
}

internal object SlashCommands {
    val specs: List<SlashCommandSpec> = listOf(
        SlashCommandSpec(SlashCommandId.STOP, "stop", listOf("停止")),
        SlashCommandSpec(SlashCommandId.COMPACT, "compact", listOf("压缩")),
        SlashCommandSpec(SlashCommandId.TERMINAL, "terminal", listOf("终端")),
        SlashCommandSpec(SlashCommandId.BROWSER, "browser", listOf("浏览器")),
        SlashCommandSpec(SlashCommandId.EXPORT, "export", listOf("导出")),
    )

    /**
     * 候选规则与上游一致：/stop 仅运行中出现；/compact 无可压缩历史时置灰；
     * /export 无对话内容时置灰。置灰项仍展示并由面板说明原因。
     */
    fun candidates(
        query: String,
        isStreaming: Boolean,
        canCompact: Boolean,
        canExport: Boolean,
    ): List<SlashCommandCandidate> {
        val normalized = query.trim().lowercase()
        return specs
            .filter { it.id != SlashCommandId.STOP || isStreaming }
            .mapNotNull { spec ->
                val score = SlashFuzzy.score(normalized, listOf(spec.name) + spec.aliases)
                    ?: return@mapNotNull null
                val enabled = when (spec.id) {
                    SlashCommandId.COMPACT -> canCompact
                    SlashCommandId.EXPORT -> canExport
                    else -> true
                }
                Triple(spec, enabled, score)
            }
            .sortedWith(
                compareByDescending<Triple<SlashCommandSpec, Boolean, Int>> { it.third }
                    .thenBy { specs.indexOf(it.first) },
            )
            .map { SlashCommandCandidate(it.first, it.second) }
    }

    /** 精确命令名/别名解析（供测试与后续提交时解析复用）。 */
    fun resolve(text: String): SlashCommandId? {
        val normalized = text.trim().trimStart('/', '／').lowercase()
        if (normalized.isBlank()) return null
        return specs.firstOrNull { spec ->
            spec.name == normalized || spec.aliases.any { it == normalized }
        }?.id
    }
}
