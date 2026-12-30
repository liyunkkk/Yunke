package io.github.mangi.eta.ui.model

import io.github.mangi.eta.data.model.McpServerSetting

/**
 * @ 面板的文件与 MCP 补全（补缺口版，借鉴上游 64f0c309 的语义）。
 * 文件只来自 YuNke 工作区，选中后走现有 AgentFileReference 附件路径；
 * MCP 选中后插入 @mcp: 文本标记，模型侧由系统提示说明其含义。
 */
internal data class AtFileCandidate(
    val relativePath: String,
    val name: String,
    val directory: Boolean,
    val size: Long,
    val absolutePath: String,
)

internal data class AtMcpCandidate(
    val serverName: String,
    val toolName: String? = null,
    val toolTitle: String = "",
) {
    val token: String get() = AtMention.mcpToken(serverName, toolName)
}

internal object AtMention {
    const val MAX_FILE_RESULTS = 8
    const val MAX_MCP_RESULTS = 8

    private val sensitiveSegments = setOf(".ssh", ".gnupg", ".aws", "快照缓存")
    private val sensitiveNamePatterns = listOf(
        Regex("""^\.env($|\..*)"""),
        Regex("""^credentials.*"""),
        Regex(""".*secret.*"""),
        Regex(""".*\.(pem|key|p12|keystore)$"""),
        Regex("""^id_(rsa|ed25519|ecdsa|dsa)($|\..*)"""),
    )

    /** 工作区内仍排除凭据类路径与会话快照缓存，避免 @ 补全把敏感文件带进上下文。 */
    fun isSensitivePath(relativePath: String): Boolean {
        val segments = relativePath.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (segments.any { it.lowercase() in sensitiveSegments }) return true
        val name = segments.lastOrNull()?.lowercase() ?: return true
        return sensitiveNamePatterns.any { it.matches(name) }
    }

    fun fileCandidates(
        all: List<AtFileCandidate>,
        query: String,
        limit: Int = MAX_FILE_RESULTS,
    ): List<AtFileCandidate> {
        val visible = all.filter { !isSensitivePath(it.relativePath) }
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) {
            return visible
                .sortedWith(
                    compareByDescending<AtFileCandidate> { it.directory }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.relativePath },
                )
                .take(limit.coerceAtLeast(0))
        }
        return visible
            .mapNotNull { candidate ->
                val score = SlashFuzzy.score(normalized, listOf(candidate.name, candidate.relativePath))
                    ?: return@mapNotNull null
                candidate to score
            }
            .sortedWith(
                compareByDescending<Pair<AtFileCandidate, Int>> { it.second }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.relativePath },
            )
            .take(limit.coerceAtLeast(0))
            .map { it.first }
    }

    /**
     * 已启用远程 MCP 服务器的候选：空查询只列服务器；有查询时服务器与
     * 其已启用工具一起模糊匹配。只带名称，不带 URL 与任何凭据。
     */
    fun mcpCandidates(
        servers: List<McpServerSetting>,
        query: String,
        limit: Int = MAX_MCP_RESULTS,
    ): List<AtMcpCandidate> {
        val enabled = servers.filter { it.enabled }
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) {
            return enabled
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .take(limit.coerceAtLeast(0))
                .map { AtMcpCandidate(serverName = it.name) }
        }
        val candidates = mutableListOf<Pair<AtMcpCandidate, Int>>()
        enabled.forEach { server ->
            SlashFuzzy.score(normalized, listOf(server.name))?.let { score ->
                candidates += AtMcpCandidate(serverName = server.name) to score
            }
            server.activeTools.forEach { tool ->
                val score = SlashFuzzy.score(
                    normalized,
                    listOf(tool.name, tool.title, server.name),
                ) ?: return@forEach
                candidates += AtMcpCandidate(
                    serverName = server.name,
                    toolName = tool.name,
                    toolTitle = tool.title,
                ) to score
            }
        }
        return candidates
            .sortedWith(
                compareByDescending<Pair<AtMcpCandidate, Int>> { it.second }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.serverName }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.toolName.orEmpty() },
            )
            .take(limit.coerceAtLeast(0))
            .map { it.first }
    }

    /** 标记中的空白与斜杠会破坏 token 边界，统一替换为下划线；模型按名称模糊对应。 */
    fun mcpToken(serverName: String, toolName: String? = null): String {
        val server = sanitizeTokenPart(serverName)
        val tool = toolName?.let(::sanitizeTokenPart)?.takeIf { it.isNotEmpty() }
        return if (tool == null) "@mcp:$server " else "@mcp:$server/$tool "
    }

    private fun sanitizeTokenPart(value: String): String =
        value.trim().replace(Regex("""[\s/]+"""), "_")

    private val mcpTokenPattern = Regex("""@mcp:([^\s/]+)(?:/([^\s]+))?""")

    /** 解析文本中的 @mcp: 标记，返回 (服务器名, 工具名?) 列表。 */
    fun parseMcpTokens(text: String): List<Pair<String, String?>> =
        mcpTokenPattern.findAll(text).map { match ->
            match.groupValues[1] to match.groupValues[2].takeIf { it.isNotEmpty() }
        }.toList()
}
