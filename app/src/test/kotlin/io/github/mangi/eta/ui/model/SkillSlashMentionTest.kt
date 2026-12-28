package io.github.mangi.eta.ui.model

import io.github.mangi.eta.agent.skill.SkillIndexEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillSlashMentionTest {
    private fun skill(id: String, name: String = id, description: String = "description") = SkillIndexEntry(
        id = id,
        name = name,
        description = description,
        rootPath = "/var/minis/skills/$id",
        skillFilePath = "/var/minis/skills/$id/SKILL.md",
        hasScripts = false,
        hasReferences = false,
        hasAssets = false,
        hasEvals = false,
    )

    @Test fun queryOnlyStartsAtWhitespaceBoundary() {
        assertEquals(SkillSlashQuery(0, ""), SkillSlashMention.queryAtCursor("/", 1))
        assertEquals(SkillSlashQuery(4, "plan"), SkillSlashMention.queryAtCursor("run /plan", 9))
        assertNull(SkillSlashMention.queryAtCursor("https://example.com", 19))
        assertNull(SkillSlashMention.queryAtCursor("/two words", 10))
    }

    @Test fun candidatesFilterAndSelectedIdsAreStable() {
        val skills = listOf(skill("z", "Zed"), skill("a", "Alpha", "planning"), skill("b", "Beta"))
        assertEquals(listOf("a", "z"), SkillSlashMention.candidates(skills, "", setOf("b")).map { it.id })
        assertEquals(listOf("a"), SkillSlashMention.candidates(skills, "plan", emptySet()).map { it.id })
        assertEquals(setOf("a", "b"), SkillSlashMention.selectedIds("/skill:a do /skill:b"))
    }

    @Test fun fullWidthSlashTriggersAndGuardsHold() {
        assertEquals(SkillSlashQuery(0, ""), SkillSlashMention.queryAtCursor("／", 1))
        assertEquals(SkillSlashQuery(2, "压缩"), SkillSlashMention.queryAtCursor("请 ／压缩", 5))
        assertEquals(SkillSlashQuery(0, "browser"), SkillSlashMention.queryAtCursor("／skill:browser", 14))
        // 路径、URL、邮箱与句中斜杠不触发。
        assertNull(SkillSlashMention.queryAtCursor("open /usr/bin", 13))
        assertNull(SkillSlashMention.queryAtCursor("see https://example.com/path", 28))
        assertNull(SkillSlashMention.queryAtCursor("mail a/b@example.com", 20))
        assertNull(SkillSlashMention.queryAtCursor("and/or", 6))
        assertNull(SkillSlashMention.queryAtCursor("/foo:bar", 8))
    }

    @Test fun candidatesRankByFuzzyScore() {
        val skills = listOf(
            skill("web-search", "Web Search"),
            skill("browser", "Browser"),
            skill("notes", "Notes", "browse the web"),
        )
        // 前缀命中排最前，描述包含次之。
        assertEquals(listOf("browser", "notes"), SkillSlashMention.candidates(skills, "brow", emptySet()).map { it.id })
        // 子序列命中。
        assertEquals(listOf("web-search"), SkillSlashMention.candidates(skills, "wsrh", emptySet()).map { it.id })
        assertTrue(SkillSlashMention.candidates(skills, "zzzz", emptySet()).isEmpty())
    }

    @Test fun tokenIsExplicitAndCanBeAppended() {
        assertEquals("/skill:browser ", SkillSlashMention.token("browser"))
        assertTrue(SkillSlashMention.queryAtCursor("use /skill:browser ", 20) == null)
    }
}
