package io.github.mangi.eta.agent.imagegen

import io.github.mangi.eta.agent.model.CustomHeaderFilter
import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.data.model.FetchedImageGenModel
import io.github.mangi.eta.data.model.ImageGenBackend
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * 从当前生图渠道的服务商端点拉取可用生图模型列表。
 *
 * - OpenAI 兼容/Magpie：优先请求 `GET /models?kind=image`（Magpie 网关原生支持，直接返回全部已勾选图像模型）；
 *   若服务端忽略 `kind=image` 或返回错误，则回退请求 `GET /models` 并按图像能力元数据或生图模型关键词筛选。
 * - Gemini：请求 `GET /v1beta/models` 并筛选生图模型。
 */
internal object ImageGenModelFetcher {
    private const val FETCH_TIMEOUT_MS = 20_000L
    private const val MAX_FALLBACK_MODELS = 100

    private val IMAGE_MODEL_KEYWORDS = listOf(
        "image",
        "imagen",
        "dall-e",
        "dalle",
        "flux",
        "sdxl",
        "stable-diffusion",
        "midjourney",
        "kolors",
        "seedream",
        "ideogram",
        "recraft",
        "hy-image",
        "hunyuan-image",
        "qwen-image",
        "wanx",
        "cogview",
        "grok-imagine",
        "nano-banana",
        "gpt-image",
        "playground",
    )

    private val fetchClient: OkHttpClient by lazy {
        ImageGenClient.authHttpClient.newBuilder()
            .readTimeout(FETCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .connectTimeout(FETCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    fun fetch(
        config: ImageGenRuntimeConfig,
        httpClient: OkHttpClient = fetchClient,
    ): List<FetchedImageGenModel> {
        val cleanBase = stripImageEndpointSuffix(config.baseUrl)
        if (cleanBase.isBlank()) {
            throw ImageGenException("IMAGE_GEN_FETCH_NO_URL", "接口地址不能为空")
        }
        return when (config.backend) {
            ImageGenBackend.GEMINI -> fetchGeminiModels(config, cleanBase, httpClient)
            ImageGenBackend.OPENAI_COMPATIBLE,
            ImageGenBackend.XAI,
            ImageGenBackend.DOUBAO,
            ImageGenBackend.QWEN,
            ImageGenBackend.SILICONFLOW,
            -> fetchOpenAiCompatibleModels(config, cleanBase, httpClient)
        }
    }

    private fun fetchOpenAiCompatibleModels(
        config: ImageGenRuntimeConfig,
        cleanBase: String,
        httpClient: OkHttpClient,
    ): List<FetchedImageGenModel> {
        val baseModelsUrl = ProviderUrls.openAiModelsUrl(cleanBase)
        val kindImageUrl = appendQueryParam(baseModelsUrl, "kind", "image")

        // 1. 优先尝试 ?kind=image（Magpie 等支持图像模型分类的网关会精确返回图像模型）
        val kindImageResult = runCatching {
            val raw = executeGet(kindImageUrl, config, useGeminiAuth = false, httpClient = httpClient)
            parseOpenAiModelsJson(raw)
        }.getOrNull()

        if (kindImageResult != null && kindImageResult.explicitImageModels.isNotEmpty()) {
            return kindImageResult.explicitImageModels
        }

        // 2. 若 ?kind=image 已成功返回普通列表，直接复用其解析结果；否则回退无参 /models
        val fallbackResult = kindImageResult ?: run {
            val raw = executeGet(baseModelsUrl, config, useGeminiAuth = false, httpClient = httpClient)
            parseOpenAiModelsJson(raw)
        }

        return when {
            fallbackResult.explicitImageModels.isNotEmpty() -> fallbackResult.explicitImageModels
            fallbackResult.keywordImageModels.isNotEmpty() -> fallbackResult.keywordImageModels
            else -> fallbackResult.allModels.take(MAX_FALLBACK_MODELS)
        }
    }

    private fun fetchGeminiModels(
        config: ImageGenRuntimeConfig,
        cleanBase: String,
        httpClient: OkHttpClient,
    ): List<FetchedImageGenModel> {
        val url = ProviderUrls.geminiModelsUrl(cleanBase)
        val raw = executeGet(url, config, useGeminiAuth = true, httpClient = httpClient)
        return parseGeminiModelsJson(raw)
    }

    private fun executeGet(
        url: String,
        config: ImageGenRuntimeConfig,
        useGeminiAuth: Boolean,
        httpClient: OkHttpClient,
    ): String {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
        CustomHeaderFilter.sanitize(config.customHeaders).forEach { (k, v) ->
            builder.header(k, v)
        }
        val key = config.apiKey.trim()
        if (key.isNotEmpty()) {
            if (useGeminiAuth) {
                builder.header("x-goog-api-key", key)
            } else {
                builder.header("Authorization", "Bearer $key")
            }
        }
        try {
            httpClient.newCall(builder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)
                    throw ImageGenException(
                        code = "IMAGE_GEN_FETCH_HTTP_${response.code}",
                        message = if (detail.isNotBlank()) {
                            "拉取生图模型失败（HTTP ${response.code}）：$detail"
                        } else {
                            "拉取生图模型失败（HTTP ${response.code}）"
                        },
                        httpCode = response.code,
                    )
                }
                return body
            }
        } catch (e: ImageGenException) {
            throw e
        } catch (e: IOException) {
            throw ImageGenException(
                code = "IMAGE_GEN_FETCH_IO",
                message = "拉取生图模型失败：${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    internal data class ParsedOpenAiModels(
        val explicitImageModels: List<FetchedImageGenModel>,
        val keywordImageModels: List<FetchedImageGenModel>,
        val allModels: List<FetchedImageGenModel>,
    )

    internal fun parseOpenAiModelsJson(rawJson: String): ParsedOpenAiModels {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return ParsedOpenAiModels(emptyList(), emptyList(), emptyList())
        val array: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull()
            else -> runCatching {
                val root = JSONObject(trimmed)
                root.optJSONArray("data") ?: root.optJSONArray("models")
            }.getOrNull()
        } ?: return ParsedOpenAiModels(emptyList(), emptyList(), emptyList())

        val explicit = LinkedHashMap<String, FetchedImageGenModel>()
        val keyword = LinkedHashMap<String, FetchedImageGenModel>()
        val all = LinkedHashMap<String, FetchedImageGenModel>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isEmpty()) continue
            val displayName = item.optString("display_name").trim()
                .ifEmpty { item.optString("name").trim() }
            val ownedBy = item.optString("owned_by").trim()
            val model = FetchedImageGenModel(
                id = id,
                displayName = displayName,
                ownedBy = ownedBy,
            )
            all.putIfAbsent(id, model)
            if (hasExplicitImageMetadata(item)) {
                explicit.putIfAbsent(id, model)
            }
            if (matchesImageKeyword(id, displayName)) {
                keyword.putIfAbsent(id, model)
            }
        }
        return ParsedOpenAiModels(
            explicitImageModels = explicit.values.toList(),
            keywordImageModels = keyword.values.toList(),
            allModels = all.values.toList(),
        )
    }

    internal fun parseGeminiModelsJson(rawJson: String): List<FetchedImageGenModel> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("models") ?: return emptyList()
        val explicit = LinkedHashMap<String, FetchedImageGenModel>()
        val all = LinkedHashMap<String, FetchedImageGenModel>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("name").trim().removePrefix("models/").trim()
            if (id.isEmpty()) continue
            val displayName = item.optString("displayName").trim()
            val methods = item.optJSONArray("supportedGenerationMethods")
            var hasPredict = false
            if (methods != null) {
                for (j in 0 until methods.length()) {
                    val m = methods.optString(j).lowercase()
                    if (m.contains("predict") || m.contains("image")) {
                        hasPredict = true
                        break
                    }
                }
            }
            val model = FetchedImageGenModel(id = id, displayName = displayName, ownedBy = "google")
            all.putIfAbsent(id, model)
            if (hasPredict || matchesImageKeyword(id, displayName)) {
                explicit.putIfAbsent(id, model)
            }
        }
        return if (explicit.isNotEmpty()) explicit.values.toList() else all.values.take(MAX_FALLBACK_MODELS)
    }

    internal fun stripImageEndpointSuffix(rawBaseUrl: String): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        return when {
            trimmed.endsWith("/images/generations", ignoreCase = true) ->
                trimmed.dropLast("/images/generations".length).trimEnd('/')
            trimmed.endsWith("/images/edits", ignoreCase = true) ->
                trimmed.dropLast("/images/edits".length).trimEnd('/')
            else -> trimmed
        }
    }

    private fun hasExplicitImageMetadata(item: JSONObject): Boolean {
        val kind = item.optString("kind").trim().lowercase()
        val type = item.optString("type").trim().lowercase()
        if (kind == "image" || type == "image") return true

        val modalities = item.optJSONObject("modalities")
        val outputs = modalities?.optJSONArray("output")
        if (outputs != null) {
            for (i in 0 until outputs.length()) {
                if (outputs.optString(i).trim().equals("image", ignoreCase = true)) {
                    return true
                }
            }
        }

        val endpoints = item.optJSONArray("supported_endpoint_types")
        if (endpoints != null) {
            for (i in 0 until endpoints.length()) {
                val ep = endpoints.optString(i).trim().lowercase()
                if (ep.contains("image-generation") || ep.contains("image-edit") || ep == "images") {
                    return true
                }
            }
        }
        return false
    }

    private fun matchesImageKeyword(id: String, displayName: String): Boolean {
        val lowerId = id.lowercase()
        val lowerName = displayName.lowercase()
        return IMAGE_MODEL_KEYWORDS.any { kw -> lowerId.contains(kw) || lowerName.contains(kw) }
    }

    private fun appendQueryParam(url: String, key: String, value: String): String {
        val sep = if (url.contains('?')) '&' else '?'
        return "$url$sep$key=$value"
    }

    private fun extractErrorMessage(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return ""
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return trimmed.take(120)
        val err = obj.optJSONObject("error")
        return err?.optString("message")?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.optString("message").trim().takeIf { it.isNotEmpty() }
            ?: trimmed.take(120)
    }
}
