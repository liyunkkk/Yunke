package io.github.mangi.eta.agent.mind

import io.github.mangi.eta.agent.delegation.SubAgentTools
import io.github.mangi.eta.agent.model.AgentMindToolCatalog
import io.github.mangi.eta.agent.model.AgentSensitiveToolPolicy
import io.github.mangi.eta.agent.model.AgentToolCatalog
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MindToolsGateTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        AgentMemoryRepository.init(context)
        MindVaultRepository.init(context)
        File(context.filesDir, "memory/mind-tools").deleteRecursively()
        File(context.filesDir, "memory/.memory-locks/mind-tools.deleted").delete()
    }

    private fun catalogNames(memoryTools: Boolean, mindTools: Boolean): Set<String> {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            memoryTools = memoryTools,
            mindTools = mindTools,
        )
        return (0 until tools.length()).map {
            tools.getJSONObject(it).getJSONObject("function").getString("name")
        }.toSet()
    }

    @Test
    fun mindToolsHiddenWhenSwitchOff() {
        assertTrue(catalogNames(memoryTools = true, mindTools = false)
            .intersect(AgentMindToolCatalog.names).isEmpty())
        assertTrue(catalogNames(memoryTools = false, mindTools = true)
            .intersect(AgentMindToolCatalog.names).isEmpty())
        assertEquals(
            AgentMindToolCatalog.names,
            catalogNames(memoryTools = true, mindTools = true)
                .intersect(AgentMindToolCatalog.names),
        )
    }

    @Test
    fun executorFailsClosedWhenDisabled() {
        val executor = MindToolsExecutor(assistantId = "mind-tools", enabled = { false })
        val result = JSONObject(
            executor.execute("mind_read", JSONObject().put("volume", "focus")),
        )
        assertFalse(result.getBoolean("ok"))
        assertEquals("MIND_DISABLED", result.getString("code"))
    }

    @Test
    fun executorRoundTripWhenEnabled() {
        val executor = MindToolsExecutor(assistantId = "mind-tools", enabled = { true })
        val update = JSONObject(
            executor.execute(
                "mind_update",
                JSONObject()
                    .put("volume", "focus")
                    .put("action", "add")
                    .put("section", "正在跟进")
                    .put("content", "跟进工具测试"),
            ),
        )
        assertTrue(update.getBoolean("ok"))
        val read = JSONObject(
            executor.execute("mind_read", JSONObject().put("volume", "focus")),
        )
        assertTrue(read.getBoolean("ok"))
        assertTrue(read.getString("content").contains("跟进工具测试"))
        assertEquals(64, read.getString("revision").length)
    }

    @Test
    fun subAgentsGetReadOnlyMindAccess() {
        assertTrue(SubAgentTools.allows("mind_read"))
        AgentMindToolCatalog.writeNames.forEach { assertFalse(SubAgentTools.allows(it)) }
    }

    @Test
    fun mindToolsAreSensitive() {
        AgentMindToolCatalog.names.forEach {
            assertTrue(it, AgentSensitiveToolPolicy.isSensitive(it))
        }
    }
}
