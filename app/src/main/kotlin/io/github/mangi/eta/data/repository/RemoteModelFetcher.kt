package io.github.mangi.eta.data.repository

import io.github.mangi.eta.agent.model.AgentHttpClient
import io.github.mangi.eta.agent.model.ProviderRequestHeaders
import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.agent.model.oauth.GoogleAntigravityOAuth
import io.github.mangi.eta.data.model.ProviderAuthMode
import io.github.mangi.eta.data.model.AnthropicProviderSetting
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ModelSource
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.provider.OfficialModelCatalog
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Request

internal object RemoteModelFetcher {
    private const val MAX_ERROR_CHARS = 600
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(provider: ProviderSetting): Result<List<Model>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (provider) {
                    is AnthropicProviderSetting -> fetchAnthropic(provider)
                    is GeminiProviderSetting -> fetchGemini(provider)
                    else -> fetchOpenAiCompatible(provider)
                }
            }
        }

    suspend fun testVertexConnection(
        provider: GeminiProviderSetting,
        client: OkHttpClient = AgentHttpClient.client,
        preferredModelId: String? = null,
    ): Result<String> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->
            val controller = AgentRunController()
            continuation.invokeOnCancellation { controller.cancel() }
            try {
                val model = GeminiModelCatalog.testVertexConnection(provider, client, controller, preferredModelId)
                controller.throwIfCancelled()
                continuation.resume(Result.success(model))
            } catch (failure: AgentRunCancelledException) {
                continuation.cancel(CancellationException("连接测试已取消", failure))
            } catch (failure: Exception) {
                continuation.resume(Result.failure(failure))
            }
        }
    }

    private suspend fun fetchGemini(provider: GeminiProviderSetting): List<Model> =
        suspendCancellableCoroutine { continuation ->
            val controller = AgentRunController()
            continuation.invokeOnCancellation { controller.cancel() }
            try {
                val models = GeminiModelCatalog.fetch(provider, controller, 8L * 1024 * 1024) { request, maxBytes ->
                    val call = AgentHttpClient.vertexClient(AgentHttpClient.client).newCall(request)
                    val binding = controller.register(interruptible = true, cancel = call::cancel)
                    try {
                        call.execute().use { response ->
                            val bytes = response.peekBody(maxBytes + 1).bytes()
                            require(bytes.size.toLong() <= maxBytes) { "服务商模型目录超过大小限制" }
                            val body = bytes.toString(Charsets.UTF_8)
                            if (!response.isSuccessful) error("拉取 Gemini 模型失败 HTTP ${response.code}: ${body.compactError()}")
                            body
                        }
                    } finally { binding.close() }
                }
                controller.throwIfCancelled()
                continuation.resume(models)
            } catch (failure: AgentRunCancelledException) {
                continuation.cancel(CancellationException("模型目录拉取已取消", failure))
            } catch (failure: Exception) {
                continuation.resumeWith(Result.failure(failure))
            }
        }

    internal fun parseOpenAiModels(body: String): List<Model> {
        val root = json.parseToJsonElement(body).jsonObjectOrNull() ?: return emptyList()
        val data = root["data"]?.jsonArrayOrNull()
            ?: root["models"]?.jsonArrayOrNull()
            ?: return emptyList()
        return data.mapNotNull { element ->
            element.jsonObjectOrNull()?.toModel(defaultOwnedBy = null)
        }
    }

    internal fun parseAnthropicModels(body: String): List<Model> {
        val data = json.parseToJsonElement(body)
            .jsonObjectOrNull()
            ?.get("data")
            ?.jsonArrayOrNull()
            ?: return emptyList()
        return data.mapNotNull { element ->
            element.jsonObjectOrNull()?.toAnthropicModel()
        }
    }

    private fun fetchOpenAiCompatible(provider: ProviderSetting): List<Model> {
        if (GoogleAntigravityOAuth.isAntigravityEndpoint(provider.baseUrl) ||
            ProviderAuthMode.isAntigravity(provider.authMode)
        ) {
            return GoogleAntigravityOAuth.fetchModels(ProviderRepository.context(), provider)
        }
        val request = Request.Builder()
            .url(ProviderUrls.openAiModelsUrl(provider.baseUrl))
            .headers(
                okhttp3.Headers.Builder()
                    .add("Accept", "application/json")
                    .apply {
                        if (provider.apiKey.isNotBlank()) {
                            add("Authorization", "Bearer ${provider.apiKey}")
                        }
                        ProviderRequestHeaders.mergeInto(this, provider.baseUrl, provider.customHeaders)
                    }
                    .build()
            )
            .get()
            .build()
        return OfficialModelCatalog.enrich(provider, executeJson(request, "拉取模型失败").let(::parseOpenAiModels))
    }

    private fun fetchAnthropic(provider: AnthropicProviderSetting): List<Model> {
        val request = Request.Builder()
            .url(ProviderUrls.anthropicModelsUrl(provider.baseUrl))
            .headers(
                okhttp3.Headers.Builder()
                    .add("Accept", "application/json")
                    .add("anthropic-version", provider.anthropicVersion)
                    .apply {
                        if (provider.apiKey.isNotBlank()) {
                            add("x-api-key", provider.apiKey)
                        }
                        ProviderRequestHeaders.mergeInto(this, provider.baseUrl, provider.customHeaders)
                    }
                    .build()
            )
            .get()
            .build()
        return OfficialModelCatalog.enrich(provider, executeJson(request, "拉取 Anthropic 模型失败").let(::parseAnthropicModels))
    }

    private fun executeJson(request: Request, errorPrefix: String): String =
        AgentHttpClient.client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                error("$errorPrefix HTTP ${response.code}: ${body.compactError()}")
            }
            body
        }

    /**
     * 判断远端目录中的模型是否应进入本地模型列表。
     *
     * 远端 /models 返回的条目全部保留，由用户在列表里自行选择。
     */
    internal fun isCatalogModel(model: Model): Boolean = true

    /**
     * 判断远端目录中的模型是否可用于 Agent 对话。
     *
     * OpenAI 兼容平台的 /models 会混入语音识别、语音合成、图像/视频生成、
     * embedding、rerank 等非对话模型（例如阿里百炼一次返回数百个）。这些模型
     * 无法参与 Agent 的文本工具调用循环，拉取时按 id 命名特征与输出模态过滤掉。
     * 生图、生视频模型不进入对话循环，由发送路径单独处理。
     */
    internal fun isChatCapableModel(model: Model): Boolean {
        if (model.supportsImageGeneration || model.supportsVideoGeneration) return false
        if (model.outputModalities.isNotEmpty() &&
            model.outputModalities.none { it.equals(Model.TEXT_MODALITY, ignoreCase = true) }
        ) {
            return false
        }
        val id = model.modelId.lowercase()
        return NON_CHAT_MODEL_ID_MARKERS.none { it in id }
    }

    private val NON_CHAT_MODEL_ID_MARKERS = listOf(
        // 语音识别
        "asr", "whisper", "paraformer", "sensevoice", "gummy",
        // 语音合成与声音模型
        "tts", "speech", "voice", "cosyvoice", "sambert",
        // 向量与排序
        "embedding", "rerank",
        // 图像生成与理解外的图像专用模型
        "image", "dall-e", "flux", "stable-diffusion", "wanx", "hidream",
        // 视频生成
        "video", "veo-",
        // 其他非对话专用模型
        "ocr", "music", "moderation",
    )

    private fun JsonObject.toModel(defaultOwnedBy: String?): Model? {
        val modelId = string("id", "slug")?.trim().orEmpty()
        if (modelId.isBlank()) return null
        val architecture = this["architecture"]?.jsonObjectOrNull()
        val capabilities = this["capabilities"]?.jsonObjectOrNull()
        val capabilityReasoningObject = capabilities?.get("reasoning")?.jsonObjectOrNull()
        val capabilityReasoningSupported = capabilities?.boolean("reasoning")
            ?: capabilityReasoningObject?.boolean("supported", "enabled")
        val capabilityReasoningMetadata = capabilityReasoningObject?.takeIf {
            // 顶层显式声明不支持推理时，不再用 capabilities 对象复活推理能力。
            boolean("reasoning", "thinking", "supports_reasoning") != false &&
                capabilityReasoningSupported != false &&
                (capabilityReasoningSupported == true || it.isNotEmpty())
        }
        val supportedParameters = stringList("supported_parameters", "supportedParameters").orEmpty()
        val reasoningMetadata = this["reasoning"]?.jsonObjectOrNull() ?: capabilityReasoningMetadata
        return Model(
            id = UUID.randomUUID().toString(),
            modelId = modelId,
            // 展示名默认取 Model ID：自建聚合网关下同一模型可能来自不同上游，
            // 只有 ID 能区分，远端给的友好名反而会重名。
            displayName = modelId,
            source = ModelSource.REMOTE,
            ownedBy = string("owned_by", "ownedBy")?.trim().takeUnless { it.isNullOrBlank() } ?: defaultOwnedBy,
            contextWindow = positiveInt(
                "context_window",
                "contextWindow",
                "context_length",
                "contextLength",
                "context_limit",
                "contextLimit",
                "max_context_tokens",
                "max_input_tokens",
                "maxInputTokens",
            ),
            maxOutputTokens = positiveInt(
                "max_output_tokens",
                "maxOutputTokens",
                "max_completion_tokens",
                "maxCompletionTokens",
                "output_token_limit",
                "outputTokenLimit",
            ),
            inputModalities = inputModalities(architecture),
            outputModalities = stringList("output_modalities", "outputModalities")
                ?: architecture?.stringList("output_modalities", "outputModalities")
                ?: emptyList(),
            attachment = boolean("attachment", "vision", "supports_image_in"),
            toolCall = boolean("tool_call", "toolCall", "tools")
                ?: supportedParameters.supportsAny("tools"),
            reasoning = boolean("reasoning", "thinking", "supports_reasoning")
                ?: capabilityReasoningSupported
                ?: supportedParameters.supportsAny(
                    "reasoning",
                    "reasoning_effort",
                    "include_reasoning",
                    "enable_thinking",
                    "thinking_budget",
                )
                ?: reasoningMetadata?.let { true },
            reasoningCapabilities = parseReasoningCapabilities(
                modelObject = this,
                metadata = reasoningMetadata,
                supportedParameters = supportedParameters,
            ),
            structuredOutput = boolean("structured_output", "structuredOutput")
                ?: supportedParameters.supportsAny("structured_outputs", "response_format"),
            supportsTemperature = boolean("supports_temperature", "supportsTemperature")
                ?: supportedParameters.supportsAny("temperature"),
        )
    }

    private fun JsonObject.toAnthropicModel(): Model? {
        val base = toModel(defaultOwnedBy = "anthropic") ?: return null
        val capabilities = this["capabilities"]?.jsonObjectOrNull()
        val effort = capabilities?.get("effort")?.jsonObjectOrNull()
        val thinking = capabilities?.get("thinking")?.jsonObjectOrNull()
        val supportedEfforts = listOf(
            "low" to ReasoningEffort.LOW,
            "medium" to ReasoningEffort.MEDIUM,
            "high" to ReasoningEffort.HIGH,
            "xhigh" to ReasoningEffort.XHIGH,
            "max" to ReasoningEffort.MAX,
        ).mapNotNull { (field, value) ->
            value.takeIf { effort?.capabilitySupported(field) == true }
        }
        val hasAnthropicReasoningCapabilities = effort != null || thinking != null
        val effortSupported = effort?.boolean("supported") == true || supportedEfforts.isNotEmpty()
        val thinkingSupported = thinking?.boolean("supported") == true
        val reasoningSupported = effortSupported || thinkingSupported
        return base.copy(
            contextWindow = positiveInt("max_input_tokens") ?: base.contextWindow,
            maxOutputTokens = positiveInt("max_tokens") ?: base.maxOutputTokens,
            attachment = capabilities?.capabilitySupported("image_input") ?: base.attachment,
            reasoning = reasoningSupported.takeIf { hasAnthropicReasoningCapabilities } ?: base.reasoning,
            reasoningCapabilities = if (hasAnthropicReasoningCapabilities) {
                if (reasoningSupported) {
                    ModelReasoningCapabilities(
                        supportedEfforts = supportedEfforts,
                        defaultEffort = ReasoningEffort.HIGH.takeIf {
                            ReasoningEffort.HIGH in supportedEfforts
                        },
                        defaultEnabled = true,
                        canDisable = thinkingSupported,
                    )
                } else {
                    null
                }
            } else {
                base.reasoningCapabilities
            },
            structuredOutput = capabilities?.capabilitySupported("structured_outputs")
                ?: base.structuredOutput,
        )
    }

    private fun parseReasoningCapabilities(
        modelObject: JsonObject,
        metadata: JsonObject?,
        supportedParameters: List<String>,
    ): ModelReasoningCapabilities? {
        val supportsBudget = supportedParameters.any {
            it == "thinking_budget" || it == "reasoning_budget"
        }
        val supportsToggle = "enable_thinking" in supportedParameters
        val optionEfforts = modelObject.reasoningOptionEffortValues()
        val declaresNoEffortTiers = modelObject.containsKey("reasoning_options") &&
            optionEfforts.isNullOrEmpty()
        if (
            metadata == null &&
            !supportsBudget &&
            !supportsToggle &&
            optionEfforts.isNullOrEmpty() &&
            !declaresNoEffortTiers
        ) {
            return null
        }
        val declaredEfforts = buildList {
            metadata
                ?.stringList("supported_efforts", "supportedEfforts", "effort", "efforts", "levels")
                .orEmpty()
                .mapNotNull(ReasoningEffort::fromWireValue)
                .forEach(::add)
            optionEfforts
                .orEmpty()
                .mapNotNull(ReasoningEffort::fromWireValue)
                .forEach(::add)
        }
            .filter { it != ReasoningEffort.DEFAULT && it != ReasoningEffort.OFF }
            .distinct()
        val supportedEfforts = declaredEfforts.ifEmpty {
            if (supportsBudget && !declaresNoEffortTiers) {
                listOf(
                    ReasoningEffort.LOW,
                    ReasoningEffort.MEDIUM,
                    ReasoningEffort.HIGH,
                    ReasoningEffort.XHIGH,
                    ReasoningEffort.MAX,
                )
            } else {
                emptyList()
            }
        }
        val mandatory = metadata?.boolean("mandatory") == true
        val explicitCanDisable = metadata?.boolean("can_disable", "canDisable")
        return ModelReasoningCapabilities(
            supportedEfforts = supportedEfforts.filter { it != ReasoningEffort.OFF },
            defaultEffort = ReasoningEffort.fromWireValue(
                metadata?.string("default_effort", "defaultEffort", "default")
            ),
            defaultEnabled = metadata?.boolean("default_enabled", "defaultEnabled"),
            mandatory = mandatory,
            canDisable = !mandatory && (
                explicitCanDisable ?: (
                    metadata != null ||
                        supportsToggle ||
                        declaresNoEffortTiers ||
                        optionEfforts != null ||
                        supportedEfforts.contains(ReasoningEffort.OFF)
                    )
                ),
            supportsBudget = supportsBudget,
            maxBudgetTokens = metadata?.positiveInt(
                "max_budget_tokens",
                "maxBudgetTokens",
                "max_reasoning_tokens",
            ),
            supportsMaxTokens = metadata?.boolean("supports_max_tokens", "supportsMaxTokens"),
        )
    }


    private fun JsonObject.reasoningOptionEffortValues(): List<String>? {
        val options = this["reasoning_options"]?.jsonArrayOrNull() ?: return null
        options.forEach { element ->
            val option = element.jsonObjectOrNull() ?: return@forEach
            if (option.string("type") != "effort") return@forEach
            option.stringList("values")?.let { return it }
        }
        return emptyList()
    }

    private fun JsonObject.string(vararg names: String): String? =
        names.firstNotNullOfOrNull { name -> (this[name] as? JsonPrimitive)?.contentOrNull }

    private fun JsonObject.int(vararg names: String): Int? =
        names.firstNotNullOfOrNull { name -> (this[name] as? JsonPrimitive)?.intOrNull }

    private fun JsonObject.positiveInt(vararg names: String): Int? =
        int(*names)?.takeIf { it > 0 }

    private fun JsonObject.boolean(vararg names: String): Boolean? =
        names.firstNotNullOfOrNull { name -> (this[name] as? JsonPrimitive)?.booleanOrNull }

    private fun JsonObject.stringList(vararg names: String): List<String>? =
        names.firstNotNullOfOrNull { name ->
            this[name]
                ?.jsonArrayOrNull()
                ?.mapNotNull { item -> (item as? JsonPrimitive)?.contentOrNull?.trim() }
                ?.filter { it.isNotBlank() }
                ?.takeIf { it.isNotEmpty() }
        }

    private fun JsonObject.capabilitySupported(name: String): Boolean? =
        this[name]
            ?.jsonObjectOrNull()
            ?.boolean("supported")

    private fun List<String>.supportsAny(vararg names: String): Boolean? =
        takeIf { supported -> names.any(supported::contains) }?.let { true }

    /**
     * 空列表表示远端没有提供输入模态元数据，后续才允许官方目录补齐。
     *
     * 不能把缺失字段直接折叠成 text：否则无法区分“远端明确声明仅文本”和
     * “标准 /models 根本未返回能力字段”，官方目录会错误覆盖前一种情况。
     */
    private fun JsonObject.inputModalities(architecture: JsonObject?): List<String> {
        stringList("input_modalities", "inputModalities")?.let { return it }
        architecture?.stringList("input_modalities", "inputModalities")?.let { return it }
        val capabilityNames = listOf(
            "attachment",
            "vision",
            "supports_image_in",
            "supports_video_in",
        )
        if (capabilityNames.none(::containsKey)) return emptyList()
        return buildList {
            add(Model.TEXT_MODALITY)
            if (boolean("attachment", "vision", "supports_image_in") == true) {
                add(Model.IMAGE_MODALITY)
            }
            if (boolean("supports_video_in") == true) {
                add("video")
            }
        }
    }

    private fun JsonElement.jsonObjectOrNull(): JsonObject? =
        runCatching { jsonObject }.getOrNull()

    private fun JsonElement.jsonArrayOrNull(): JsonArray? =
        runCatching { jsonArray }.getOrNull()

    private fun String.compactError(): String =
        replace('\n', ' ')
            .replace('\r', ' ')
            .let { if (it.length > MAX_ERROR_CHARS) it.take(MAX_ERROR_CHARS) + "..." else it }
}
