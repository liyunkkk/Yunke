package io.github.mangi.eta.ui.model

import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.McpToolDefinition
import org.junit.Assert.*
import org.junit.Test

class AtMentionTest {
    private fun file(path: String, directory: Boolean = false) = AtFileCandidate(
        relativePath = path,
        name = path.substringAfterLast('/'),
        directory = directory,
        size = 0L,
        absolutePath = "/workspace/$path",
    )

    @Test fun fullwidthAtTriggersAndEmailDoesNot() {
        assertEquals("价格", ConversationMention.queryAtCursor("结合＠价格看看", 5)?.query)
        assertEquals("", ConversationMention.queryAtCursor("＠", 1)?.query)
        assertNull(ConversationMention.queryAtCursor("user@example.com", 16))
        assertNull(ConversationMention.queryAtCursor("user＠example.com", 16))
        assertNull(ConversationMention.queryAtCursor("@旧\n消息", 5))
    }

    @Test fun sensitivePathsAreExcluded() {
        assertTrue(AtMention.isSensitivePath(".ssh/id_rsa"))
        assertTrue(AtMention.isSensitivePath("config/.env.local"))
        assertTrue(AtMention.isSensitivePath("certs/server.pem"))
        assertTrue(AtMention.isSensitivePath("my-secret-notes.txt"))
        assertTrue(AtMention.isSensitivePath("快照缓存/tools/a/snapshot.txt"))
        assertFalse(AtMention.isSensitivePath("docs/readme.md"))
        assertFalse(AtMention.isSensitivePath("src/Main.kt"))
    }

    @Test fun fileCandidatesFilterSensitiveAndRankFuzzy() {
        val all = listOf(
            file("docs/readme.md"),
            file("docs/report.txt"),
            file(".ssh/id_rsa"),
            file("src", directory = true),
        )
        // "rea" 是 readme 前缀，应排第一；敏感文件永不出现。
        val ranked = AtMention.fileCandidates(all, "rea")
        assertEquals("docs/readme.md", ranked.first().relativePath)
        assertTrue(ranked.none { it.relativePath.contains(".ssh") })
        // 空查询目录在前。
        assertEquals("src", AtMention.fileCandidates(all, "").first().relativePath)
        assertTrue(AtMention.fileCandidates(all, "zzzz").isEmpty())
    }

    private fun server(
        name: String,
        enabled: Boolean = true,
        tools: List<McpToolDefinition> = emptyList(),
        enabledTools: Set<String> = emptySet(),
    ) = McpServerSetting(
        id = name,
        name = name,
        url = "https://example.invalid/mcp",
        enabled = enabled,
        tools = tools,
        enabledToolNames = enabledTools,
    )

    @Test fun mcpCandidatesOnlyEnabledServersAndTools() {
        val search = McpToolDefinition(name = "web_search", title = "网页搜索", inputSchemaJson = "{}")
        val hidden = McpToolDefinition(name = "secret_tool", inputSchemaJson = "{}")
        val servers = listOf(
            server("搜索服务", tools = listOf(search, hidden), enabledTools = setOf("web_search")),
            server("已禁用", enabled = false),
        )
        // 空查询只列已启用服务器。
        assertEquals(listOf("搜索服务"), AtMention.mcpCandidates(servers, "").map { it.serverName })
        // 查询可命中工具级；未启用工具不出现。
        val toolHits = AtMention.mcpCandidates(servers, "web")
        assertEquals(listOf("web_search"), toolHits.mapNotNull { it.toolName })
        assertTrue(AtMention.mcpCandidates(servers, "secret").isEmpty())
        assertTrue(AtMention.mcpCandidates(servers, "禁用").isEmpty())
    }

    @Test fun mcpTokenRoundTrip() {
        assertEquals("@mcp:搜索服务 ", AtMention.mcpToken("搜索服务"))
        assertEquals("@mcp:搜索服务/web_search ", AtMention.mcpToken("搜索服务", "web_search"))
        // 名称含空白/斜杠时 token 边界不被破坏。
        assertEquals("@mcp:My_Server/a_b ", AtMention.mcpToken("My Server", "a/b"))
        assertEquals(
            listOf("搜索服务" to "web_search", "笔记" to null),
            AtMention.parseMcpTokens("用 @mcp:搜索服务/web_search 查，再 @mcp:笔记 记"),
        )
        assertTrue(AtMention.parseMcpTokens("普通 @会话 和邮箱 a@b.com").isEmpty())
    }
}
