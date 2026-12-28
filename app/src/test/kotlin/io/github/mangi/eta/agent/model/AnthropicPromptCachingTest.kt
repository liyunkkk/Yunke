package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.memory.AgentMemoryContext
import io.github.mangi.eta.agent.skill.SkillContext
import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.data.model.ProviderTypes
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AnthropicPromptCachingTest {
    private val config = AgentModelClient.ModelConfig(
        providerType = ProviderTypes.ANTHROPIC,
        baseUrl = "https://example.invalid", apiKey = "test", model = "claude-test", systemPrompt = "",
    )
    private fun msg(role: String, text: String) = JSONObject().put("role", role).put("content", text)
    private fun tool(name: String) = JSONObject().put("type", "function").put("function",
        JSONObject().put("name", name).put("description", name)
            .put("parameters", JSONObject().put("type", "object")))
    private fun custom(key: String, value: String) = CustomBody(key, Json.parseToJsonElement(value))
    private fun build(messages: JSONArray, tools: JSONArray = JSONArray(), body: List<CustomBody> = emptyList()) =
        AnthropicMessagesProvider.buildRequestJson(config.copy(customBody = body), messages, tools)
    private fun control(block: JSONObject) = block.getJSONObject("cache_control")
    private fun markerCount(body: JSONObject): Int {
        var count = if (body.has("cache_control")) 1 else 0
        for (key in listOf("system", "tools")) {
            val blocks = body.optJSONArray(key) ?: continue
            for (index in 0 until blocks.length()) {
                if (blocks.optJSONObject(index)?.has("cache_control") == true) count++
            }
        }
        val messages = body.optJSONArray("messages") ?: return count
        for (index in 0 until messages.length()) {
            val blocks = messages.optJSONObject(index)?.optJSONArray("content") ?: continue
            for (blockIndex in 0 until blocks.length()) {
                if (blocks.optJSONObject(blockIndex)?.has("cache_control") == true) count++
            }
        }
        return count
    }

    @Test fun defaultsMarkToolsSystemAndFinalUserWithoutMutatingInput() {
        val messages = JSONArray().put(msg("system", "instructions")).put(msg("user", "hello"))
        val tools = JSONArray().put(tool("first")).put(tool("last"))
        val beforeMessages = messages.toString()
        val beforeTools = tools.toString()
        val body = build(messages, tools)
        assertEquals(3, markerCount(body))
        assertEquals("ephemeral", control(body.getJSONArray("tools").getJSONObject(1)).getString("type"))
        assertFalse(body.getJSONArray("tools").getJSONObject(0).has("cache_control"))
        assertEquals("1h", control(body.getJSONArray("system").getJSONObject(0)).getString("ttl"))
        assertEquals("1h", control(body.getJSONArray("tools").getJSONObject(1)).getString("ttl"))
        assertEquals("1h", control(body.getJSONArray("messages").getJSONObject(0)
            .getJSONArray("content").getJSONObject(0)).getString("ttl"))
        assertTrue(body.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
            .getJSONObject(0).has("cache_control"))
        assertEquals(beforeMessages, messages.toString())
        assertEquals(beforeTools, tools.toString())
        assertFalse(body.toString().contains(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY))
    }

    @Test fun stableInstructionBoundarySurvivesChangingMemoryAndStaysWithinFourBreakpoints() {
        fun messages(memory: String) = JSONArray()
            .put(msg("system", "stable instructions").put(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY, true))
            .put(msg("system", memory)).put(msg("user", "hello"))
        val first = build(messages("memory revision 1"), JSONArray().put(tool("tool")))
        val second = build(messages("memory revision 2"), JSONArray().put(tool("tool")))
        assertEquals(4, markerCount(first))
        assertEquals(4, markerCount(second))
        assertEquals(first.getJSONArray("system").getJSONObject(0).toString(),
            second.getJSONArray("system").getJSONObject(0).toString())
        assertNotEquals(first.getJSONArray("system").getJSONObject(1).getString("text"),
            second.getJSONArray("system").getJSONObject(1).getString("text"))
        assertTrue(first.getJSONArray("system").getJSONObject(1).has("cache_control"))
        assertFalse(first.toString().contains(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY))
    }

    @Test fun realPromptBuilderMarksInstructionsBeforeMemoryAndOnlyForAnthropic() {
        val memory = AgentMemoryContext.DISABLED.copy(enabled = true, revision = "revision-1")
        val model = config.copy(systemPrompt = "persona", terminalTools = false, browserTools = false)
        val messages = AgentPromptBuilder.buildSystemMessages(
            config = model, skillContext = SkillContext.EMPTY, memoryContext = memory, rootAvailable = false,
        )
        val marked = (0 until messages.length()).filter {
            messages.getJSONObject(it).optBoolean(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY)
        }
        assertEquals(1, marked.size)
        val boundary = marked.single()
        assertTrue(messages.getJSONObject(boundary + 1).getString("content").contains("revision=revision-1"))
        messages.put(msg("user", "hello"))
        val body = AnthropicMessagesProvider.buildRequestJson(model, messages, JSONArray().put(tool("tool")))
        assertEquals(4, markerCount(body))
        assertTrue(body.getJSONArray("system").getJSONObject(boundary).has("cache_control"))
        assertFalse(body.toString().contains(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY))
        val otherProvider = AgentPromptBuilder.buildSystemMessages(
            config = model.copy(providerType = ProviderTypes.OPENAI_COMPATIBLE),
            skillContext = SkillContext.EMPTY, memoryContext = memory, rootAvailable = false,
        )
        assertFalse(otherProvider.toString().contains(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY))
    }

    @Test fun identicalStableAndFullSystemBoundaryIsNotCountedTwice() {
        val body = build(JSONArray().put(msg("system", "stable")
            .put(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY, true)).put(msg("user", "hello")),
            JSONArray().put(tool("tool")))
        assertEquals(3, markerCount(body))
    }

    @Test fun normalizedToolResultsCacheOnlyTheEndOfTheBatch() {
        val assistant = msg("assistant", "").put("tool_calls", JSONArray()
            .put(JSONObject().put("id", "call_1").put("type", "function")
                .put("function", JSONObject().put("name", "first").put("arguments", "{}")))
            .put(JSONObject().put("id", "call_2").put("type", "function")
                .put("function", JSONObject().put("name", "last").put("arguments", "{}"))))
        val messages = JSONArray().put(msg("user", "lookup")).put(assistant)
            .put(msg("tool", "one").put("tool_call_id", "call_1"))
            .put(msg("tool", "two").put("tool_call_id", "call_2"))
        val body = build(messages, JSONArray().put(tool("first")).put(tool("last")))
        val batch = body.getJSONArray("messages").getJSONObject(2).getJSONArray("content")
        assertEquals(2, batch.length())
        assertFalse(batch.getJSONObject(0).has("cache_control"))
        assertEquals("tool_result", batch.getJSONObject(1).getString("type"))
        assertTrue(batch.getJSONObject(1).has("cache_control"))
        AnthropicMessageSequence.validateFinalRequest(body)
    }

    @Test fun retentionNoneRemovesLocalSettingAndDoesNotAddControls() {
        val body = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom(AnthropicPromptCaching.CONFIG_KEY, "\"none\"")))
        assertEquals(0, markerCount(body))
        assertFalse(body.has(AnthropicPromptCaching.CONFIG_KEY))
    }

    @Test fun explicitOneHourAppliesToAllDefaultBoundaries() {
        val body = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom(AnthropicPromptCaching.CONFIG_KEY, "\"1h\"")))
        assertEquals("1h", control(body.getJSONArray("tools").getJSONObject(0)).getString("ttl"))
        assertEquals("1h", control(body.getJSONArray("system").getJSONObject(0)).getString("ttl"))
        assertEquals("1h", control(body.getJSONArray("messages").getJSONObject(0)
            .getJSONArray("content").getJSONObject(0)).getString("ttl"))
        assertFalse(body.has(AnthropicPromptCaching.CONFIG_KEY))
    }

    @Test fun explicitFiveMinutesOverridesOneHourDefault() {
        val body = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom(AnthropicPromptCaching.CONFIG_KEY, "\"5m\"")))
        assertEquals(3, markerCount(body))
        for (block in listOf(
            body.getJSONArray("tools").getJSONObject(0),
            body.getJSONArray("system").getJSONObject(0),
            body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0),
        )) {
            assertEquals("ephemeral", control(block).getString("type"))
            assertFalse(control(block).has("ttl"))
        }
        assertFalse(body.has(AnthropicPromptCaching.CONFIG_KEY))
    }

    @Test fun explicitTopLevelAutomaticCachePolicyIsNotCombinedWithDefaults() {
        val body = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom("cache_control", """{"type":"ephemeral","ttl":"1h"}""")))
        assertEquals(1, markerCount(body))
        assertEquals("1h", control(body).getString("ttl"))
    }

    // system/messages 是自定义请求体保留字段（上游 b8f209f9）：旧配置里的覆盖在请求边界被过滤，
    // 生成内容与默认缓存标记不受影响；显式块级策略只能来自最终请求体本身，见下方直测。
    @Test fun protectedSystemOverrideIsIgnoredAndDefaultsStillApply() {
        val customSystem = """[{"type":"text","text":"caller system","cache_control":{"type":"ephemeral","ttl":"1h"}}]"""
        val body = build(JSONArray().put(msg("system", "generated")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom("system", customSystem)))
        assertEquals(3, markerCount(body))
        assertEquals("generated", body.getJSONArray("system").getJSONObject(0).getString("text"))
        assertEquals("1h", control(body.getJSONArray("system").getJSONObject(0)).getString("ttl"))
    }

    @Test fun explicitBlockPolicyInFinalBodyIsPreservedAndDoesNotMixTtls() {
        val body = JSONObject()
            .put("system", JSONArray().put(JSONObject().put("type", "text").put("text", "caller system")
                .put("cache_control", JSONObject().put("type", "ephemeral").put("ttl", "1h"))))
            .put("tools", JSONArray().put(JSONObject().put("name", "tool")))
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content",
                JSONArray().put(JSONObject().put("type", "text").put("text", "hello")))))
        AnthropicPromptCaching.applyDefaults(body)
        assertEquals(1, markerCount(body))
        assertEquals("1h", control(body.getJSONArray("system").getJSONObject(0)).getString("ttl"))
    }

    @Test fun protectedMessagesOverrideIsIgnoredAndGeneratedFinalBlockIsMarked() {
        val customMessages = """[{"role":"user","content":"override"}]"""
        val body = build(JSONArray().put(msg("user", "generated")),
            body = listOf(custom("messages", customMessages)))
        val block = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0)
        assertEquals("generated", block.getString("text"))
        assertEquals("ephemeral", control(block).getString("type"))
    }

    @Test fun explicitMessagePolicyInFinalBodyAndNullTopLevelPreferenceRemainCallerOwned() {
        val messagePolicy = JSONObject()
            .put("system", JSONArray().put(JSONObject().put("type", "text").put("text", "generated")))
            .put("tools", JSONArray().put(JSONObject().put("name", "tool")))
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content",
                JSONArray().put(JSONObject().put("type", "text").put("text", "override")
                    .put("cache_control", JSONObject().put("type", "ephemeral").put("ttl", "1h"))))))
        AnthropicPromptCaching.applyDefaults(messagePolicy)
        assertEquals(1, markerCount(messagePolicy))
        assertEquals("1h", control(messagePolicy.getJSONArray("messages").getJSONObject(0)
            .getJSONArray("content").getJSONObject(0)).getString("ttl"))
        val disabled = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")), listOf(custom("cache_control", "null")))
        assertEquals(1, markerCount(disabled))
        assertTrue(disabled.isNull("cache_control"))
        assertFalse(disabled.getJSONArray("tools").getJSONObject(0).has("cache_control"))
    }

    @Test fun protectedSystemOverrideDoesNotReplaceGeneratedStableBoundary() {
        val original = JSONArray().put(msg("system", "stable")
            .put(AnthropicPromptCaching.SYSTEM_BOUNDARY_KEY, true)).put(msg("user", "hello"))
        val override = """[{"type":"text","text":"custom first"},{"type":"text","text":"custom last"}]"""
        val body = build(original, body = listOf(custom("system", override)))
        val system = body.getJSONArray("system")
        assertEquals(1, system.length())
        assertEquals("stable", system.getJSONObject(0).getString("text"))
        assertTrue(system.getJSONObject(0).has("cache_control"))
    }

    @Test fun schemaPropertyNamedCacheControlIsNotTreatedAsAnExplicitBreakpoint() {
        val t = tool("tool")
        t.getJSONObject("function").getJSONObject("parameters").put("properties",
            JSONObject().put("cache_control", JSONObject().put("type", "string")))
        val body = build(JSONArray().put(msg("user", "hello")), JSONArray().put(t))
        assertEquals(2, markerCount(body))
    }

    @Test fun assistantAndThinkingOrEmptyFinalBlocksAreNotMarked() {
        val body = JSONObject().put("messages", JSONArray().put(JSONObject().put("role", "user")
            .put("content", JSONArray().put(JSONObject().put("type", "thinking").put("thinking", "private")))))
        AnthropicPromptCaching.applyDefaults(body)
        assertEquals(0, markerCount(body))
        val assistant = build(JSONArray().put(msg("user", "hello")).put(msg("assistant", "prefill")))
        assertEquals(0, markerCount(assistant))
        val empty = build(JSONArray().put(msg("user", "")))
        assertEquals(0, markerCount(empty))
    }

    @Test fun applyingDefaultsTwiceIsIdempotent() {
        val body = build(JSONArray().put(msg("system", "stable")).put(msg("user", "hello")),
            JSONArray().put(tool("tool")))
        val before = body.toString()
        AnthropicPromptCaching.applyDefaults(body)
        assertEquals(before, body.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidRetentionDoesNotBecomeAnUnsupportedWireValue() {
        build(JSONArray().put(msg("user", "hello")),
            body = listOf(custom(AnthropicPromptCaching.CONFIG_KEY, "\"forever\"")))
    }
}
