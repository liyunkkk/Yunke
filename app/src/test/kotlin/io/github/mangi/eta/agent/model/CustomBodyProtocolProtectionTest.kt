package io.github.mangi.eta.agent.model

import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ProviderTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomBodyProtocolProtectionTest {
    private fun tool(): JSONArray = JSONArray().put(
        JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", "lookup").put("description", "查询")
                .put("parameters", JSONObject().put("type", "object")),
        ),
    )

    @Test
    fun chatCompletionsProtectsCoreFieldsWhileInjectingCustomThinkingOnDefaultEffort() {
        val request = OpenAiChatCompletionsProvider.buildRequestJson(
            config = AgentModelClient.ModelConfig(
                providerSourceType = ProviderSourceTypes.CUSTOM,
                baseUrl = "https://relay.example.test/v1",
                apiKey = "test-key",
                model = "deepseek-v4.1-flash",
                systemPrompt = "",
                thinkingEnabled = true,
                reasoningEffort = ReasoningEffort.DEFAULT,
                reasoningCapabilities = ModelReasoningCapabilities(
                    supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH),
                    canDisable = true,
                ),
                customBody = listOf(
                    CustomBody("model", JsonPrimitive("hijacked")),
                    CustomBody("stream", JsonPrimitive(false)),
                    CustomBody("messages", JsonPrimitive("broken")),
                    CustomBody("tools", JsonPrimitive("broken")),
                    CustomBody("tool_choice", JsonPrimitive("none")),
                    CustomBody("stream_options", JsonPrimitive("broken")),
                    CustomBody("temperature", JsonPrimitive(0.3)),
                    CustomBody("thinking", JsonObject(mapOf("type" to JsonPrimitive("enabled")))),
                ),
            ),
            messages = JSONArray().put(JSONObject().put("role", "user").put("content", "你好")),
            tools = tool(),
        )

        assertEquals("deepseek-v4.1-flash", request.getString("model"))
        assertTrue(request.getBoolean("stream"))
        assertEquals(1, request.getJSONArray("messages").length())
        assertEquals(1, request.getJSONArray("tools").length())
        assertEquals("auto", request.getString("tool_choice"))
        assertTrue(request.getJSONObject("stream_options").getBoolean("include_usage"))
        assertEquals(0.3, request.getDouble("temperature"), 0.0001)
        assertEquals("enabled", request.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun anthropicProtectsCoreProtocolFields() {
        val request = AnthropicMessagesProvider.buildRequestJson(
            config = AgentModelClient.ModelConfig(
                providerType = ProviderTypes.ANTHROPIC,
                providerSourceType = ProviderSourceTypes.ANTHROPIC,
                baseUrl = "https://api.anthropic.com",
                apiKey = "test-key",
                model = "claude-sonnet-5",
                systemPrompt = "系统提示",
                customBody = listOf(
                    CustomBody("model", JsonPrimitive("hijacked")),
                    CustomBody("stream", JsonPrimitive(false)),
                    CustomBody("messages", JsonPrimitive("broken")),
                    CustomBody("system", JsonPrimitive("broken")),
                    CustomBody("tools", JsonPrimitive("broken")),
                    CustomBody("temperature", JsonPrimitive(0.5)),
                    CustomBody("top_p", JsonPrimitive(0.9)),
                ),
            ),
            messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", "系统提示"))
                .put(JSONObject().put("role", "user").put("content", "你好")),
            tools = tool(),
        )

        assertEquals("claude-sonnet-5", request.getString("model"))
        assertTrue(request.getBoolean("stream"))
        assertEquals(1, request.getJSONArray("messages").length())
        assertEquals(1, request.getJSONArray("system").length())
        assertEquals(1, request.getJSONArray("tools").length())
        assertEquals(0.5, request.getDouble("temperature"), 0.0001)
        assertEquals(0.9, request.getDouble("top_p"), 0.0001)
    }
}
