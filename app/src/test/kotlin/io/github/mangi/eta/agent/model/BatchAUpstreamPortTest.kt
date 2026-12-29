package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.device.ScrollAxis
import io.github.mangi.eta.agent.device.ScrollAxisContract
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A 组上游移植（d5d90f32 / 20be6a88 / 6d293584 / df63c3f5 / 43df5196）纯逻辑回归。 */
class BatchAUpstreamPortTest {

    @Test
    fun shorthandUnionBranchesExpandToFullObjectSchemas() {
        val parameters = JSONObject(
            """{"type":"object","properties":{"url":{"type":"string"},"document_id":{"type":"string"}},""" +
                """"oneOf":[{"required":["url"]},{"required":["document_id"]}],"additionalProperties":false}""",
        )
        val normalized = OpenAiToolSchema.normalize(parameters)
        val branches = normalized.getJSONArray("oneOf")
        assertEquals(2, branches.length())
        for (index in 0 until branches.length()) {
            val branch = branches.getJSONObject(index)
            assertEquals("object", branch.getString("type"))
            assertTrue(branch.has("properties"))
            assertEquals(1, branch.getJSONArray("required").length())
        }
        // 原始定义不被改写。
        assertEquals(1, parameters.getJSONArray("oneOf").getJSONObject(0).length())
    }

    @Test
    fun plainSchemaAndReferencedSchemaPassThrough() {
        val plain = JSONObject("""{"type":"object","properties":{"q":{"type":"string"}},"required":["q"]}""")
        assertEquals(plain.toString(), OpenAiToolSchema.normalize(plain).toString())
        val referenced = JSONObject(
            """{"type":"object","properties":{},"oneOf":[{"required":["a"]}],""" +
                """"${'$'}defs":{"x":{"type":"object"}}}""",
        )
        assertEquals(referenced.toString(), OpenAiToolSchema.normalize(referenced).toString())
    }

    @Test
    fun transientStreamErrorsAreRetryableAndQuotaIsNot() {
        val overloaded = AgentModelFailure.stream(
            JSONObject("""{"code":"overloaded_error","message":"Overloaded"}"""),
            "stream error",
        )
        assertTrue(overloaded.retryable)
        val byMessage = AgentModelFailure.stream(
            JSONObject("""{"message":"stream disconnected before completion, please retry your request"}"""),
            "stream error",
        )
        assertTrue(byMessage.retryable)
        val quota = AgentModelFailure.stream(
            JSONObject("""{"code":"rate_limit_exceeded","message":"insufficient_quota: usage limit reached"}"""),
            "stream error",
        )
        assertFalse(quota.retryable)
    }

    @Test
    fun rateLimitWordingIsNotContextOverflow() {
        val failure = AgentModelFailure.http(
            400,
            """{"error":{"code":"rate_limit_exceeded","message":"rate limit: too many tokens per minute"}}""",
        )
        assertFalse(failure.code == "CONTEXT_WINDOW_EXCEEDED")
        val overflow = AgentModelFailure.http(
            400,
            """{"error":{"code":"context_length_exceeded","message":"maximum context length exceeded"}}""",
        )
        assertEquals("CONTEXT_WINDOW_EXCEEDED", overflow.code)
    }

    @Test
    fun runStartAnchorsBeforeNativeReplayAssistantAfterCompaction() {
        val messages = JSONArray()
            .put(JSONObject().put("role", "user").put("content", "old"))
            .put(JSONObject().put("role", "assistant").put("content", "old reply"))
            .put(JSONObject().put("role", "user").put("content", "current"))
            .put(JSONObject().put("role", "assistant").put("content", "").put("native", true))
            .put(JSONObject().put("role", "user").put("content", "steering"))
        val start = GeminiEphemeralState.findRunStartIndex(messages) { it.optBoolean("native") }
        assertEquals(2, start)
    }

    @Test
    fun mistralToolCallIdsNormalizeToNineAlnum() {
        val normalized = OpenAiChatCompletionsProvider.normalizeAlnum9ToolCallId("call_abc123XYZ_0")
        assertEquals(9, normalized.length)
        assertTrue(normalized.all { it.isLetterOrDigit() })
        assertEquals("Ab3dEf7Hi", OpenAiChatCompletionsProvider.normalizeAlnum9ToolCallId("Ab3dEf7Hi"))
    }

    @Test
    fun scrollCandidateSelectionPrefersDirectionalInnerContainer() {
        val candidates = listOf(
            // 略大的无方向外层壳
            ScrollAxisContract.CandidateMetric(area = 1_000_000, supportRank = 0, depth = 2),
            // 略小的明确纵向内层列表
            ScrollAxisContract.CandidateMetric(area = 900_000, supportRank = 4, depth = 5),
        )
        assertEquals(1, ScrollAxisContract.selectBestCandidateIndex(candidates))
        assertTrue(
            ScrollAxisContract.isOppositeAxisContainerClass(
                ScrollAxis.VERTICAL, "androidx.viewpager.widget.ViewPager", hasMatchingAxisActions = false,
            ),
        )
        assertFalse(
            ScrollAxisContract.isOppositeAxisContainerClass(
                ScrollAxis.VERTICAL, "androidx.viewpager2.widget.ViewPager2", hasMatchingAxisActions = false,
            ),
        )
    }
}
