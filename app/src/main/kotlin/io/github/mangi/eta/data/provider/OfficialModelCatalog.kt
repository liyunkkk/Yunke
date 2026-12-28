package io.github.mangi.eta.data.provider

import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelSource
import io.github.mangi.eta.data.model.CustomProviderSetting
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ProviderSourceTypes

internal object OfficialModelCatalog {
    private val modelsByCatalogId: Map<String, List<Model>> = mapOf(
        ProviderSourceTypes.OPENAI to listOf(
            officialModel(
                id = "builtin-openai-gpt-5-6-sol",
                modelId = "gpt-5.6-sol",
                displayName = "GPT-5.6 Sol",
                ownedBy = "openai",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_050_000,
            ),
            officialModel(
                id = "builtin-openai-gpt-5-6-terra",
                modelId = "gpt-5.6-terra",
                displayName = "GPT-5.6 Terra",
                ownedBy = "openai",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_050_000,
            ),
            officialModel(
                id = "builtin-openai-gpt-5-6-luna",
                modelId = "gpt-5.6-luna",
                displayName = "GPT-5.6 Luna",
                ownedBy = "openai",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_050_000,
            ),
            officialModel(
                id = "builtin-openai-gpt-5-5",
                modelId = "gpt-5.5",
                displayName = "GPT-5.5",
                ownedBy = "openai",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
            )
        ),
        ProviderSourceTypes.GEMINI to listOf(
            officialModel(
                id = "builtin-gemini-4-neon",
                modelId = "gemini-4-neon",
                displayName = "Gemini 4 Neon",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-gemini-4-hydrogen",
                modelId = "gemini-4-hydrogen",
                displayName = "Gemini 4 Hydrogen",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-gemini-4-carbon",
                modelId = "gemini-4-carbon",
                displayName = "Gemini 4 Carbon",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-gemini-3-8-flash",
                modelId = "gemini-3.8-flash",
                displayName = "Gemini 3.8 Flash",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-gemini-4-argon",
                modelId = "gemini-4-argon",
                displayName = "Gemini 4 Argon",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-gemini-3-5-flash-lite",
                modelId = "gemini-3.5-flash-lite",
                displayName = "Gemini 3.5 Flash-Lite",
                ownedBy = "google",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
        ).map { it.copy(contextWindowOverride = it.contextWindow) },
        ProviderSourceTypes.ANTHROPIC to listOf(
            officialModel(
                id = "builtin-anthropic-claude-fable-5",
                modelId = "claude-fable-5",
                displayName = "Claude Fable 5",
                ownedBy = "anthropic",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
            officialModel(
                id = "builtin-anthropic-claude-opus-4-8",
                modelId = "claude-opus-4-8",
                displayName = "Claude Opus 4.8",
                ownedBy = "anthropic",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
            officialModel(
                id = "builtin-anthropic-claude-sonnet-5",
                modelId = "claude-sonnet-5",
                displayName = "Claude Sonnet 5",
                ownedBy = "anthropic",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
        ),
        ProviderSourceTypes.BAILIAN to listOf(
            officialModel(
                id = "builtin-bailian-qwen3-7-plus",
                modelId = "qwen3.7-plus",
                displayName = "Qwen3.7 Plus",
                ownedBy = "qwen",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_000_000,
            ),
            officialModel(
                id = "builtin-bailian-kimi-k2-7-code",
                modelId = "kimi-k2.7-code",
                displayName = "Kimi K2.7 Code",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                contextWindow = 256_000,
            ),
            officialModel(
                id = "builtin-bailian-kimi-k2-6",
                modelId = "kimi-k2.6",
                displayName = "Kimi K2.6",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                contextWindow = 256_000,
            ),
        ),
        ProviderSourceTypes.DEEPSEEK to listOf(
            officialModel(
                id = "builtin-deepseek-v4-pro",
                modelId = "deepseek-v4-pro",
                displayName = "DeepSeek V4 Pro",
                ownedBy = "deepseek",
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
            officialModel(
                id = "builtin-deepseek-v4-flash",
                modelId = "deepseek-v4-flash",
                displayName = "DeepSeek V4 Flash",
                ownedBy = "deepseek",
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
        ),
        ProviderSourceTypes.MOONSHOT to listOf(
            officialModel(
                id = "builtin-kimi-k3",
                modelId = "kimi-k3",
                displayName = "Kimi K3",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_048_576,
            ),
            officialModel(
                id = "builtin-kimi-k2-7-code",
                modelId = "kimi-k2.7-code",
                displayName = "Kimi K2.7 Code",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 256_000,
            ),
            officialModel(
                id = "builtin-kimi-k2-7-code-highspeed",
                modelId = "kimi-k2.7-code-highspeed",
                displayName = "Kimi K2.7 Code HighSpeed",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 256_000,
            ),
            officialModel(
                id = "builtin-kimi-k2-6",
                modelId = "kimi-k2.6",
                displayName = "Kimi K2.6",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 256_000,
            ),
            officialModel(
                id = "builtin-kimi-k2-5",
                modelId = "kimi-k2.5",
                displayName = "Kimi K2.5",
                ownedBy = "moonshot",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 256_000,
            ),
        ),
        ProviderSourceTypes.MIMO to listOf(
            officialModel(
                id = "builtin-mimo-v2-5-pro",
                modelId = "mimo-v2.5-pro",
                displayName = "MiMo V2.5 Pro",
                ownedBy = "xiaomi",
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_000_000,
            ),
            officialModel(
                id = "builtin-mimo-v2-5",
                modelId = "mimo-v2.5",
                displayName = "MiMo V2.5",
                ownedBy = "xiaomi",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video", "audio"),
                toolCall = true,
                reasoning = true,
                structuredOutput = true,
                contextWindow = 1_000_000,
            ),
        ),
        ProviderSourceTypes.MINIMAX to listOf(
            officialModel(
                id = "builtin-minimax-m3",
                modelId = "MiniMax-M3",
                displayName = "MiniMax M3",
                ownedBy = "minimax",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY),
                toolCall = true,
                reasoning = true,
                contextWindow = 1_000_000,
            ),
        ),
        ProviderSourceTypes.STEPFUN to listOf(
            officialModel(
                id = "builtin-stepfun-step-3-7-flash",
                modelId = "step-3.7-flash",
                displayName = "Step 3.7 Flash",
                ownedBy = "stepfun",
                inputModalities = listOf(Model.TEXT_MODALITY, Model.IMAGE_MODALITY, "video"),
                toolCall = true,
                reasoning = true,
                contextWindow = 256_000,
            ),
        ),
    )

    fun modelsForProvider(provider: ProviderSetting): List<Model> =
        modelsForCatalogId(catalogIdFor(provider))
            .let { models ->
                if (provider is GeminiProviderSetting && provider.isVertexAi) {
                    val location = ProviderUrls.vertexConfiguredLocation(provider.baseUrl, provider.vertexLocation)
                    val official = ProviderUrls.isOfficialVertexBaseUrl(provider.baseUrl)
                    models.filter { model ->
                        GeminiModelCapabilities.isGemini4(model.modelId) && when {
                            !official || location in setOf("global", "us", "eu") -> true
                            location in setOf("europe-west2", "asia-southeast1") -> model.modelId == "gemini-4-argon"
                            else -> false
                        }
                    }
                } else models
            }
            .map { it.withCatalogReasoningCapabilities(catalogIdFor(provider)) }
            .withStableSortOrder()

    fun enrich(provider: ProviderSetting, models: List<Model>): List<Model> =
        enrich(catalogId = catalogIdFor(provider), models = models)

    internal fun enrich(catalogId: String?, models: List<Model>): List<Model> {
        if (catalogId == null) return models
        val officialById = modelsByCatalogId[catalogId]
            ?.associateBy { it.modelId.lowercase() }
            .orEmpty()
        if (officialById.isEmpty()) return models
        return models.map { model ->
            val official = findOfficialModel(officialById, model.modelId) ?: return@map model
            model.copy(
                // 展示名沿用拉取结果（默认即 Model ID）：自建聚合网关下同名模型
                // 来自不同上游，官方目录的友好名会掩盖区分度，故不再改写。
                ownedBy = model.ownedBy ?: official.ownedBy,
                contextWindow = model.contextWindow ?: official.contextWindow,
                maxOutputTokens = model.maxOutputTokens ?: official.maxOutputTokens,
                inputModalities = model.inputModalities.ifEmpty { official.inputModalities },
                outputModalities = model.outputModalities.ifEmpty { official.outputModalities },
                attachment = model.attachment ?: official.attachment,
                toolCall = model.toolCall ?: official.toolCall,
                reasoning = model.reasoning ?: official.reasoning,
                reasoningCapabilities = if (model.reasoning == false) {
                    null
                } else {
                    model.reasoningCapabilities
                        ?: official.withCatalogReasoningCapabilities(catalogId).reasoningCapabilities
                },
                structuredOutput = model.structuredOutput ?: official.structuredOutput,
                supportsTemperature = model.supportsTemperature ?: official.supportsTemperature,
            )
        }
    }


    private fun findOfficialModel(
        officialById: Map<String, Model>,
        modelId: String,
    ): Model? {
        val key = modelId.trim().lowercase()
        officialById[key]?.let { return it }
        officialById[key.substringAfterLast('/')]?.let { return it }
        val normalized = key.substringAfterLast('/').replace('.', '-')
        return officialById.entries.firstOrNull { (id, _) ->
            id.replace('.', '-') == normalized
        }?.value
    }

    private fun modelsForCatalogId(catalogId: String?): List<Model> =
        modelsByCatalogId[catalogId].orEmpty()

    private fun Model.withCatalogReasoningCapabilities(catalogId: String?): Model =
        copy(
            reasoningCapabilities = reasoningCapabilities
                ?: if (catalogId == ProviderSourceTypes.GEMINI) GeminiModelCapabilities.reasoningCapabilities(modelId)
                else catalogId?.let { ReasoningCapabilityResolver.catalogCapabilities(it, modelId) }
        )

    private fun List<Model>.withStableSortOrder(): List<Model> =
        mapIndexed { index, model -> model.copy(sortOrder = index) }

    private fun catalogIdFor(provider: ProviderSetting): String? {
        if (provider is GeminiProviderSetting) return ProviderSourceTypes.GEMINI
        val resolved = ProviderSourceRegistry.resolve(provider)
        if (resolved != ProviderSourceTypes.CUSTOM) return resolved
        val endpointMode = when (provider) {
            is OpenAiCompatibleProviderSetting -> provider.endpointMode
            is CustomProviderSetting -> provider.endpointMode
            else -> null
        }
        return ProviderSourceTypes.OPENAI.takeIf { endpointMode == OpenAiEndpointMode.RESPONSES }
    }

    private fun officialModel(
        id: String,
        modelId: String,
        displayName: String,
        ownedBy: String,
        inputModalities: List<String> = listOf(Model.TEXT_MODALITY),
        outputModalities: List<String> = listOf(Model.TEXT_MODALITY),
        contextWindow: Int? = null,
        attachment: Boolean? = null,
        toolCall: Boolean? = null,
        reasoning: Boolean? = null,
        structuredOutput: Boolean? = null,
        supportsTemperature: Boolean? = null,
    ): Model =
        Model(
            id = id,
            modelId = modelId,
            displayName = displayName,
            ownedBy = ownedBy,
            isBuiltIn = true,
            source = ModelSource.CATALOG,
            contextWindow = contextWindow,
            inputModalities = inputModalities,
            outputModalities = outputModalities,
            attachment = attachment,
            toolCall = toolCall,
            reasoning = reasoning,
            structuredOutput = structuredOutput,
            supportsTemperature = supportsTemperature,
        )
}
