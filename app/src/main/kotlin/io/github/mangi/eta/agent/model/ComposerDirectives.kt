package io.github.mangi.eta.agent.model

/**
 * 结构化技能/MCP 展开（移植自 Mangi-11/Eta 64f0c309 的指令语义，适配 YuNke
 * 现有斜杠补缺口版）：草稿里仍是 /skill:<id> 与 @mcp:<server>[/<tool>] 文本
 * 标记（与现有面板共存），提交时由 AgentFileReferencePromptCodec 把它们展开
 * 成结构化段落，模型不再靠猜标记含义；跨会话引用沿用既有
 * pendingConversationMentions 通道，不在此重复实现。
 */
internal data class ExplicitSkillInvocation(val id: String)

internal data class McpHint(val server: String, val tool: String? = null)

internal data class ComposerDirectives(
    val skills: List<ExplicitSkillInvocation> = emptyList(),
    val mcpHints: List<McpHint> = emptyList(),
) {
    val isEmpty: Boolean get() = skills.isEmpty() && mcpHints.isEmpty()
}

internal object ComposerDirectiveParser {
    const val MAX_EXPLICIT_SKILLS = 4
    const val MAX_MCP_HINTS = 8
    private const val MAX_ID_CHARS = 128

    private val skillPattern = Regex("""(?<!\S)/skill:([A-Za-z0-9._-]+)""")
    private val mcpPattern = Regex("""(?<!\S)@mcp:([^\s/]+)(?:/([^\s]+))?""")
    private val trailingPunctuation = charArrayOf(
        ',', '.', ';', ':', '!', '?', '，', '。', '；', '：', '！', '？', '、',
        ')', '）', ']', '】', '》', '"', '\'', '’', '”',
    )

    fun parse(text: String): ComposerDirectives {
        if (text.isEmpty()) return ComposerDirectives()
        val skills = skillPattern.findAll(text)
            .map { it.groupValues[1].trimEnd('.') }
            .filter { it.isNotEmpty() && it.length <= MAX_ID_CHARS }
            .distinct()
            .take(MAX_EXPLICIT_SKILLS)
            .map(::ExplicitSkillInvocation)
            .toList()
        val mcpHints = mcpPattern.findAll(text)
            .mapNotNull { match ->
                val server = match.groupValues[1].trimEnd(*trailingPunctuation)
                val tool = match.groupValues[2].trimEnd(*trailingPunctuation)
                    .takeIf { it.isNotEmpty() }
                if (server.isEmpty() || server.length > MAX_ID_CHARS ||
                    (tool != null && tool.length > MAX_ID_CHARS)
                ) {
                    null
                } else {
                    McpHint(server, tool)
                }
            }
            .distinct()
            .take(MAX_MCP_HINTS)
            .toList()
        return ComposerDirectives(skills, mcpHints)
    }

    /** 草稿胶囊展示与删除共用的标记定位：返回 (起始下标, 标记原文, 展示名)。 */
    fun tokens(text: String): List<ComposerToken> {
        val out = mutableListOf<ComposerToken>()
        skillPattern.findAll(text).forEach { match ->
            val id = match.groupValues[1].trimEnd('.')
            if (id.isNotEmpty()) {
                out += ComposerToken(
                    start = match.range.first,
                    raw = match.value.trimEnd('.'),
                    label = id,
                    kind = ComposerTokenKind.SKILL,
                )
            }
        }
        mcpPattern.findAll(text).forEach { match ->
            val server = match.groupValues[1].trimEnd(*trailingPunctuation)
            val tool = match.groupValues[2].trimEnd(*trailingPunctuation).takeIf { it.isNotEmpty() }
            if (server.isNotEmpty()) {
                out += ComposerToken(
                    start = match.range.first,
                    raw = if (tool == null) "@mcp:$server" else "@mcp:$server/$tool",
                    label = if (tool == null) server else "$server/$tool",
                    kind = ComposerTokenKind.MCP,
                )
            }
        }
        return out.sortedBy { it.start }
    }
}

internal enum class ComposerTokenKind { SKILL, MCP }

internal data class ComposerToken(
    val start: Int,
    val raw: String,
    val label: String,
    val kind: ComposerTokenKind,
)
