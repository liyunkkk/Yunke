package io.github.mangi.eta.data.mind

import io.github.mangi.eta.data.repository.AgentMemoryRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MindVaultRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        AgentMemoryRepository.init(context)
        MindVaultRepository.init(context)
        listOf("mind-a", "mind-b").forEach { id ->
            File(context.filesDir, "memory/$id").deleteRecursively()
            File(context.filesDir, "memory/.memory-locks/$id.deleted").delete()
        }
    }

    @Test
    fun volumesAreIsolatedPerAssistant() {
        val focusA = MindVaultRepository.snapshot("mind-a", MindVolume.FOCUS)
        assertTrue(focusA.isDefaultSkeleton)
        val written = MindVaultRepository.upsertSectionItem(
            assistantId = "mind-a",
            volume = MindVolume.FOCUS,
            sectionTitle = "正在跟进",
            itemText = "跟进甲的项目",
            expectedRevision = focusA.revision,
        )
        assertTrue(written is MindWriteResult.Success)
        assertTrue(
            MindVaultRepository.snapshot("mind-a", MindVolume.FOCUS)
                .content.contains("跟进甲的项目"),
        )
        assertFalse(
            MindVaultRepository.snapshot("mind-b", MindVolume.FOCUS)
                .content.contains("跟进甲的项目"),
        )
    }

    @Test
    fun staleRevisionConflictsInsteadOfOverwriting() {
        val before = MindVaultRepository.snapshot("mind-a", MindVolume.FOCUS)
        MindVaultRepository.upsertSectionItem(
            "mind-a", MindVolume.FOCUS, "正在跟进", "第一条",
            expectedRevision = before.revision,
        )
        val stale = MindVaultRepository.upsertSectionItem(
            "mind-a", MindVolume.FOCUS, "正在跟进", "过期写入",
            expectedRevision = before.revision,
        )
        assertTrue(stale is MindWriteResult.Conflict)
        val content = MindVaultRepository.snapshot("mind-a", MindVolume.FOCUS).content
        assertTrue(content.contains("第一条"))
        assertFalse(content.contains("过期写入"))
    }

    @Test
    fun memoryVolumeSharesRevisionContractWithMemoryWrite() {
        AgentMemoryRepository.replaceAll("# 核心记忆\n- 旧事实", "mind-a")
        val mindView = MindVaultRepository.snapshot("mind-a", MindVolume.MEMORY)
        // 主会话 memory_write 先改了 MEMORY.md，Mind 侧拿旧 revision 写必须冲突。
        val memoryRevision = AgentMemoryRepository.snapshot("mind-a").revision
        AgentMemoryRepository.replaceAll("# 核心记忆\n- 主会话新事实", "mind-a", memoryRevision)
        val conflict = MindVaultRepository.replaceVolumeIfRevision(
            "mind-a", MindVolume.MEMORY, "# 核心记忆\n- Mind 覆盖", mindView.revision,
        )
        assertTrue(conflict is MindWriteResult.Conflict)
        assertTrue(AgentMemoryRepository.snapshot("mind-a").content.contains("主会话新事实"))
    }

    @Test
    fun briefSlugTraversalIsRejected() {
        assertFalse(MindVaultRepository.isValidBriefSlug("../escape"))
        assertFalse(MindVaultRepository.isValidBriefSlug("a/b"))
        assertEquals("escape", MindVaultRepository.sanitizeBriefSlug("../escape"))
        try {
            MindVaultRepository.writeBrief("mind-a", "../escape", "# 标题\n正文")
            fail("路径穿越 slug 应被拒绝")
        } catch (expected: IllegalArgumentException) {
            // require 校验
        }
        assertNull(MindVaultRepository.readBrief("mind-a", "../escape"))
    }

    @Test
    fun briefRoundTripAndForgetCascade() {
        MindVaultRepository.upsertSectionItem(
            "mind-a", MindVolume.FOCUS, "正在跟进", "东京机票比价中",
        )
        AgentMemoryRepository.replaceAll("# 核心记忆\n- 计划去东京旅行", "mind-a")
        MindVaultRepository.writeBrief(
            "mind-a", "tokyo-flight", "# 东京机票\n直飞方案对比",
            topicKey = "tokyo",
        )
        assertEquals(1, MindVaultRepository.listBriefs("mind-a").size)

        val result = MindVaultRepository.cascadeForget(
            assistantId = "mind-a",
            query = "东京",
            topicKey = "tokyo",
        )
        assertEquals(1, result.removedMemoryItems)
        assertEquals(1, result.removedFocusItems)
        assertEquals(1, result.deletedBriefs)
        assertTrue(result.writtenTombstones > 0)
        assertFalse(AgentMemoryRepository.snapshot("mind-a").content.contains("东京"))
        assertFalse(
            MindVaultRepository.snapshot("mind-a", MindVolume.FOCUS).content.contains("东京"),
        )
        assertTrue(MindVaultRepository.listBriefs("mind-a").isEmpty())
        assertTrue(MindVaultRepository.isSuppressed("mind-a", queryOrTopic = "东京"))
        assertFalse(MindVaultRepository.isSuppressed("mind-b", queryOrTopic = "东京"))
    }

    @Test
    fun forgetWithEmptyTargetIsRejected() {
        try {
            MindVaultRepository.cascadeForget("mind-a", query = "  ")
            fail("空遗忘目标应被拒绝")
        } catch (expected: MindVaultException) {
            assertEquals("MIND_FORGET_EMPTY_TARGET", expected.code)
        }
    }

    @Test
    fun exportImportRoundTripKeepsAssistantScope() {
        MindVaultRepository.upsertSectionItem(
            "mind-a", MindVolume.RAPPORT, "回复风格", "结论前置",
        )
        MindVaultRepository.writeBrief("mind-a", "note-one", "# 笔记\n内容")
        val exported = MindVaultRepository.exportAll()
        assertTrue(exported.getValue("mind-a").containsKey("rapport"))
        assertTrue(exported.getValue("mind-a").containsKey("briefs/note-one"))
        assertFalse(exported.getValue("mind-a").containsKey("memory"))

        MindVaultRepository.importAll(mapOf("mind-b" to exported.getValue("mind-a")))
        // 全量替换：mind-a 的卷被清，mind-b 拿到副本。
        assertTrue(MindVaultRepository.listBriefs("mind-a").isEmpty())
        assertEquals(1, MindVaultRepository.listBriefs("mind-b").size)
        assertTrue(
            MindVaultRepository.snapshot("mind-b", MindVolume.RAPPORT)
                .content.contains("结论前置"),
        )
    }

    @Test
    fun promptIndexIsBounded() {
        repeat(50) { index ->
            MindVaultRepository.upsertSectionItem(
                "mind-a", MindVolume.FOCUS, "正在跟进",
                "事项 $index " + "长".repeat(200),
            )
        }
        val index = MindVaultRepository.promptIndex("mind-a", maxChars = 500)
        assertTrue(index.length <= 500)
        assertTrue(index.contains("FOCUS.md"))
    }
}
