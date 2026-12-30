package io.github.mangi.eta.agent.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerDirectivesTest {
    @Test
    fun parseExtractsSkillsAndMcpHintsWithCapsAndDedupe() {
        val directives = ComposerDirectiveParser.parse(
            "/skill:web-research /skill:web-research @mcp:github/search_issues @mcp:notes 做事",
        )
        assertEquals(listOf("web-research"), directives.skills.map { it.id })
        assertEquals(
            listOf(McpHint("github", "search_issues"), McpHint("notes", null)),
            directives.mcpHints,
        )
        // URL/邮箱中的斜杠与 @ 不误触发（标记前须为空白或行首）。
        val none = ComposerDirectiveParser.parse("看 https://x.com/skill:foo 和 a@mcp:bar")
        assertTrue(none.isEmpty)
    }

    @Test
    fun formatExpandsStructuredSectionsAndParseRoundTrips() {
        val request = "/skill:web-research @mcp:github/search_issues 查一下"
        val formatted = AgentFileReferencePromptCodec.format(request, emptyList())
        assertTrue(formatted.startsWith("# Skills invoked by the user:"))
        assertTrue(formatted.contains("\"id\":\"web-research\""))
        assertTrue(formatted.contains("\"server\":\"github\""))
        assertTrue(formatted.contains("\"tool\":\"search_issues\""))
        val parsed = AgentFileReferencePromptCodec.parse(formatted)
        assertEquals(request, parsed.request)
        assertEquals(listOf("web-research"), parsed.skills.map { it.id })
        assertEquals(listOf(McpHint("github", "search_issues")), parsed.mcpHints)
        assertEquals(request, AgentFileReferencePromptCodec.visibleRequest(formatted))
        assertTrue(AgentFileReferencePromptCodec.isModelEnvelope(formatted))
    }

    @Test
    fun formatWithFilesAndConversationsKeepsAllSections() {
        val request = "/skill:writer 写一篇"
        val formatted = AgentFileReferencePromptCodec.format(
            request,
            listOf(AgentFileReference("a.txt", "/tmp/a.txt", AgentFileReferenceKind.File)),
            listOf(MentionedConversation("c1", "旧会话", snapshotPath = "/tmp/c1.md")),
        )
        val parsed = AgentFileReferencePromptCodec.parse(formatted)
        assertEquals(request, parsed.request)
        assertEquals(listOf("writer"), parsed.skills.map { it.id })
        assertEquals(listOf("/tmp/a.txt"), parsed.references.map { it.absolutePath })
        assertEquals(listOf("c1"), parsed.conversations.map { it.id })
    }

    @Test
    fun noDirectivesKeepsLegacyFormatByteIdentical() {
        assertEquals("普通消息", AgentFileReferencePromptCodec.format("普通消息", emptyList()))
        val filesOnly = AgentFileReferencePromptCodec.format(
            "看文件",
            listOf(AgentFileReference("a.txt", "/tmp/a.txt", AgentFileReferenceKind.File)),
        )
        assertTrue(filesOnly.startsWith("# Files mentioned by the user:"))
        assertEquals("看文件", AgentFileReferencePromptCodec.parse(filesOnly).request)
    }

    @Test
    fun tokensLocateCapsulesForRemoval() {
        val text = "/skill:writer @mcp:github/search_issues 写"
        val tokens = ComposerDirectiveParser.tokens(text)
        assertEquals(2, tokens.size)
        assertEquals("/skill:writer", tokens[0].raw)
        assertEquals(ComposerTokenKind.SKILL, tokens[0].kind)
        assertEquals("@mcp:github/search_issues", tokens[1].raw)
        assertEquals("github/search_issues", tokens[1].label)
    }
}
