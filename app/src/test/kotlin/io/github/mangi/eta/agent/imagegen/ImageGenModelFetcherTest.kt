package io.github.mangi.eta.agent.imagegen

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageGenModelFetcherTest {
    @Test
    fun parsesMagpieKindImageResponse() {
        val raw = """
            {
              "object": "list",
              "data": [
                {
                  "id": "workbuddy/hunyuan-image-alpha",
                  "display_name": "Hunyuan Image Alpha",
                  "kind": "image",
                  "owned_by": "workbuddy",
                  "modalities": { "input": ["text", "image"], "output": ["image"] },
                  "supported_endpoint_types": ["image-generation", "image-edit"]
                },
                {
                  "id": "workbuddy-ai/hy-image-3.5",
                  "display_name": "HY-Image-3.5",
                  "kind": "image",
                  "owned_by": "workbuddy-ai",
                  "modalities": { "input": ["text", "image"], "output": ["image"] },
                  "supported_endpoint_types": ["image-generation", "image-edit"]
                }
              ]
            }
        """.trimIndent()

        val parsed = ImageGenModelFetcher.parseOpenAiModelsJson(raw)
        assertEquals(2, parsed.explicitImageModels.size)
        assertEquals("workbuddy/hunyuan-image-alpha", parsed.explicitImageModels[0].id)
        assertEquals("Hunyuan Image Alpha", parsed.explicitImageModels[0].displayName)
        assertEquals("workbuddy", parsed.explicitImageModels[0].ownedBy)
        assertEquals("workbuddy-ai/hy-image-3.5", parsed.explicitImageModels[1].id)
        assertEquals("HY-Image-3.5", parsed.explicitImageModels[1].displayName)
    }

    @Test
    fun filtersMixedOpenAiModelsByImageKeywords() {
        val raw = """
            {
              "data": [
                { "id": "gpt-4o", "owned_by": "openai" },
                { "id": "deepseek-v4.1-flash", "owned_by": "deepseek" },
                { "id": "gpt-image-1.5", "owned_by": "openai" },
                { "id": "black-forest-labs/FLUX.1-schnell", "owned_by": "siliconflow" }
              ]
            }
        """.trimIndent()

        val parsed = ImageGenModelFetcher.parseOpenAiModelsJson(raw)
        assertEquals(0, parsed.explicitImageModels.size)
        assertEquals(
            listOf("gpt-image-1.5", "black-forest-labs/FLUX.1-schnell"),
            parsed.keywordImageModels.map { it.id },
        )
    }

    @Test
    fun stripsAccidentalImageEndpointSuffixFromBaseUrl() {
        assertEquals(
            "http://127.0.0.1:3425/v1",
            ImageGenModelFetcher.stripImageEndpointSuffix("http://127.0.0.1:3425/v1/images/generations"),
        )
        assertEquals(
            "http://127.0.0.1:3425/v1",
            ImageGenModelFetcher.stripImageEndpointSuffix("http://127.0.0.1:3425/v1/images/edits/"),
        )
        assertEquals(
            "http://127.0.0.1:3425/v1",
            ImageGenModelFetcher.stripImageEndpointSuffix("http://127.0.0.1:3425/v1/"),
        )
    }
}
