package io.github.mangi.eta.agent.model

import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ProviderTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaxOutputTokensProtocolTest {
    private fun messages(text: String = "你好"): JSONArray =
        JSONArray().put(JSONObject().put("role", "user").put("content", text))

    private fun config(
        sourceType: String = ProviderSourceTypes.CUSTOM,
        baseUrl: String = "https://relay.example.test/v1",
        model: String = "custom-model",
    ) = AgentModelClient.ModelConfig(
        providerSourceType = sourceType,
        baseUrl = baseUrl,
        apiKey = "test-key",
        model = model,
        systemPrompt = "",
    )

    @Test
    fun resolverHandlesUnsetHalfWindowClampAndFloor() {
        assertNull(MaxOutputTokens.resolve(null, 128_000, 0))
        assertNull(MaxOutputTokens.resolve(0, 128_000, 0))
        assertEquals(32_768, MaxOutputTokens.resolve(32_768, 128_000, 0))
        assertTrue(MaxOutputTokens.resolve(10_000, 10_000, 24_000)!! in 1_024 until 5_000)
        assertEquals(
            16,
            MaxOutputTokens.resolve(
                8,
                null,
                0,
                minFloor = MaxOutputTokens.OPENAI_RESPONSES_MIN_OUTPUT_TOKENS,
            ),
        )
    }

    @Test
    fun chatCompletionsSelectsDialectFieldClampsAndRespectsExplicitBody() {
        val official = OpenAiChatCompletionsProvider.buildRequestJson(
            config = config(
                sourceType = ProviderSourceTypes.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-5.4",
            ).copy(contextWindow = 128_000, maxOutputTokens = 32_768),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(32_768, official.getInt("max_completion_tokens"))
        assertFalse(official.has("max_tokens"))

        val clamped = OpenAiChatCompletionsProvider.buildRequestJson(
            config = config(
                sourceType = ProviderSourceTypes.DEEPSEEK,
                baseUrl = "https://api.deepseek.com",
                model = "deepseek-chat",
            ).copy(contextWindow = 10_000, maxOutputTokens = 10_000),
            messages = messages("a".repeat(24_000)),
            tools = JSONArray(),
        )
        assertFalse(clamped.has("max_completion_tokens"))
        assertTrue(clamped.getInt("max_tokens") in 1_024 until 5_000)

        val explicit = OpenAiChatCompletionsProvider.buildRequestJson(
            config = config(
                sourceType = ProviderSourceTypes.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-5.4",
            ).copy(
                maxOutputTokens = 32_768,
                customBody = listOf(CustomBody("max_completion_tokens", JsonPrimitive(4_096))),
            ),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(4_096, explicit.getInt("max_completion_tokens"))

        val unset = OpenAiChatCompletionsProvider.buildRequestJson(
            config = config(),
            messages = messages(),
            tools = JSONArray(),
        )
        assertFalse(unset.has("max_tokens"))
        assertFalse(unset.has("max_completion_tokens"))
    }

    @Test
    fun responsesForwardsLimitSkipsCodexAndAppliesFloor() {
        val api = ResponsesRequestBuilder.build(
            config = config(
                sourceType = ProviderSourceTypes.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-5.4",
            ).copy(maxOutputTokens = 16_384),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(16_384, api.getInt("max_output_tokens"))

        val codex = ResponsesRequestBuilder.build(
            config = config(
                sourceType = ProviderSourceTypes.OPENAI,
                baseUrl = "https://chatgpt.com/backend-api/codex",
                model = "gpt-5.4",
            ).copy(maxOutputTokens = 16_384),
            messages = messages(),
            tools = JSONArray(),
        )
        assertFalse(codex.has("max_output_tokens"))

        val floor = ResponsesRequestBuilder.build(
            config = config(
                sourceType = ProviderSourceTypes.OPENAI,
                baseUrl = "https://api.openai.com/v1",
                model = "gpt-5.4",
            ).copy(maxOutputTokens = 8),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(16, floor.getInt("max_output_tokens"))
    }

    @Test
    fun anthropicUsesLimitAsCeilingAndRespectsExplicitCustomBody() {
        val base = config(
            sourceType = ProviderSourceTypes.ANTHROPIC,
            baseUrl = "https://api.anthropic.com",
            model = "claude-sonnet-5",
        ).copy(providerType = ProviderTypes.ANTHROPIC)

        val limited = AnthropicMessagesProvider.buildRequestJson(
            config = base.copy(
                maxOutputTokens = 8_192,
                reasoningEffort = ReasoningEffort.MAX,
                thinkingEnabled = true,
            ),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(8_192, limited.getInt("max_tokens"))

        val explicit = AnthropicMessagesProvider.buildRequestJson(
            config = base.copy(
                maxOutputTokens = 8_192,
                customBody = listOf(CustomBody("max_tokens", JsonPrimitive(2_048))),
            ),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(2_048, explicit.getInt("max_tokens"))

        val unset = AnthropicMessagesProvider.buildRequestJson(
            config = base,
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(4_096, unset.getInt("max_tokens"))
    }

    @Test
    fun geminiProtocolsForwardClampedLimitWithoutOverridingExplicitGenerationConfig() {
        val gemini = config(model = "gemini-4-argon").copy(
            providerType = ProviderTypes.GEMINI,
            reasoningEffort = ReasoningEffort.DEFAULT,
        )

        val vertex = VertexGenerateContentRequest.build(
            config = gemini.copy(contextWindow = 10_000, maxOutputTokens = 10_000),
            messages = messages("x".repeat(24_000)),
            tools = JSONArray(),
        )
        assertTrue(
            vertex.getJSONObject("generationConfig").getInt("maxOutputTokens") in 1_024 until 5_000,
        )

        val interactions = GeminiInteractionsRequest.build(
            config = gemini.copy(maxOutputTokens = 8_192),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(
            8_192,
            interactions.getJSONObject("generation_config").getInt("max_output_tokens"),
        )

        val explicitVertex = VertexGenerateContentRequest.build(
            config = gemini.copy(
                maxOutputTokens = 16_384,
                customBody = listOf(
                    CustomBody(
                        "generationConfig",
                        JsonObject(mapOf("maxOutputTokens" to JsonPrimitive(4_096))),
                    ),
                ),
            ),
            messages = messages(),
            tools = JSONArray(),
        )
        assertEquals(
            4_096,
            explicitVertex.getJSONObject("generationConfig").getInt("maxOutputTokens"),
        )

        val antigravity = AntigravityRequestBuilder.build(
            config = gemini.copy(maxOutputTokens = 12_288),
            messages = messages(),
            tools = JSONArray(),
            projectId = "project",
        )
        assertEquals(
            12_288,
            antigravity.getJSONObject("request")
                .getJSONObject("generationConfig")
                .getInt("maxOutputTokens"),
        )
    }
}
