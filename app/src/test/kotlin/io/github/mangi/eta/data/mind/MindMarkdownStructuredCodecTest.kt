package io.github.mangi.eta.data.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMarkdownStructuredCodecTest {
    @Test
    fun skeletonParsesCanonicalSections() {
        val doc = MindMarkdownStructuredCodec.parse(
            MindMarkdownStructuredCodec.defaultFocusSkeleton(),
        )
        assertEquals(
            MindMarkdownStructuredCodec.FOCUS_CANONICAL_SECTIONS,
            doc.sections.filter { it.level == 2 }.map { it.title },
        )
    }

    @Test
    fun upsertThenRemoveRoundTrips() {
        val added = MindMarkdownStructuredCodec.upsertSectionItem(
            markdown = MindMarkdownStructuredCodec.defaultFocusSkeleton(),
            sectionTitle = "正在跟进",
            newItemText = "跟进发布",
            replaceMatching = null,
            headingLevel = 2,
            createSectionIfMissing = true,
        )
        assertTrue(added.changed)
        assertTrue(added.content.contains("- 跟进发布"))
        val removed = MindMarkdownStructuredCodec.removeMatchingItems(added.content, "跟进发布")
        assertEquals(1, removed.removedItems.size)
        assertFalse(removed.content.contains("跟进发布"))
    }

    @Test
    fun upsertReplacesMatchingItemInPlace() {
        val base = MindMarkdownStructuredCodec.upsertSectionItem(
            markdown = MindMarkdownStructuredCodec.defaultFocusSkeleton(),
            sectionTitle = "正在跟进",
            newItemText = "机票比价中",
            replaceMatching = null,
            headingLevel = 2,
            createSectionIfMissing = true,
        ).content
        val evolved = MindMarkdownStructuredCodec.upsertSectionItem(
            markdown = base,
            sectionTitle = "正在跟进",
            newItemText = "机票已订",
            replaceMatching = "机票",
            headingLevel = 2,
            createSectionIfMissing = true,
        )
        assertTrue(evolved.content.contains("机票已订"))
        assertFalse(evolved.content.contains("机票比价中"))
    }

    @Test
    fun fencedCodeIsNotParsedAsItems() {
        val markdown = "# 主动跟进\n\n## 正在跟进\n- 真条目\n\n```\n- 假条目\n## 假章节\n```\n"
        val doc = MindMarkdownStructuredCodec.parse(markdown)
        assertEquals(listOf("真条目"), doc.allItems().map { it.text })
    }
}
