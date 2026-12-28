package io.github.mangi.eta.ui.pages.providers

import androidx.compose.runtime.saveable.mapSaver
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.CustomBodyFilter
import io.github.mangi.eta.agent.model.CustomHeaderFilter
import io.github.mangi.eta.data.model.AnthropicProviderSetting
import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.model.GeminiEndpointMode
import io.github.mangi.eta.data.model.BalanceOption
import io.github.mangi.eta.data.model.CustomHeader
import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.data.model.CustomProviderSetting
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.ProviderAuthMode
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.SessionGatewayRule
import java.util.UUID

internal data class ProviderHeaderDraft(
    val id: String = UUID.randomUUID().toString(),
    val header: CustomHeader = CustomHeader("", ""),
)

internal data class ProviderConfigDraft(
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val authMode: String = ProviderAuthMode.DEFAULT,
    val isEnabled: Boolean,
    val endpointMode: String,
    val responsesStripReasoningStatus: Boolean = false,
    val hostedWebSearchEnabled: Boolean,
    val anthropicVersion: String,
    val vertexProject: String = "",
    val vertexLocation: String = GeminiProviderSetting.DEFAULT_VERTEX_LOCATION,
    val headers: List<ProviderHeaderDraft> = emptyList(),
    val customBodyJson: String = "",
    val balanceOption: BalanceOption = BalanceOption(),
    val sessionModelPattern: String = SessionGatewayRule.DEFAULT_MODEL,
    val sessionPathPattern: String = SessionGatewayRule.DEFAULT_PATH,
    val sessionRetention: String = SessionGatewayRule.DEFAULT_RETENTION,
    val sessionKeySource: String = SessionGatewayRule.DEFAULT_SOURCE,
    val sessionKeyField: String = SessionGatewayRule.DEFAULT_FIELD,
) {
    companion object {
        fun from(provider: ProviderSetting): ProviderConfigDraft = ProviderConfigDraft(
            headers = provider.customHeaders.map { ProviderHeaderDraft(header = it) },
            customBodyJson = CustomBodyFilter.formatJsonObject(provider.customBody),
            name = provider.name,
            baseUrl = provider.baseUrl,
            apiKey = provider.apiKey,
            authMode = ProviderAuthMode.parse(provider.authMode),
            isEnabled = provider.isEnabled,
            endpointMode = when (provider) {
                is OpenAiCompatibleProviderSetting -> provider.endpointMode
                is CustomProviderSetting -> provider.endpointMode
                is AnthropicProviderSetting -> ""
                is GeminiProviderSetting -> GeminiEndpointMode.normalize(provider.endpointMode)
            },
            responsesStripReasoningStatus = provider.responsesStripReasoningStatus,
            hostedWebSearchEnabled = provider.hostedWebSearchEnabled,
            anthropicVersion = (provider as? AnthropicProviderSetting)?.anthropicVersion
                ?: AnthropicProviderSetting.DEFAULT_ANTHROPIC_VERSION,
            vertexProject = (provider as? GeminiProviderSetting)?.vertexProject.orEmpty(),
            vertexLocation = (provider as? GeminiProviderSetting)?.vertexLocation ?: GeminiProviderSetting.DEFAULT_VERTEX_LOCATION,
            balanceOption = provider.balanceOption,
            sessionModelPattern = SessionGatewayRule.decode(provider.sessionGatewayJson).modelPattern,
            sessionPathPattern = SessionGatewayRule.decode(provider.sessionGatewayJson).pathPattern,
            sessionRetention = SessionGatewayRule.decode(provider.sessionGatewayJson).retention,
            sessionKeySource = SessionGatewayRule.decode(provider.sessionGatewayJson).keySource,
            sessionKeyField = SessionGatewayRule.decode(provider.sessionGatewayJson).keyField,
        )
    }
}

internal val ProviderConfigDraftSaver = mapSaver(
    save = { draft ->
        mapOf(
            "headers" to ArrayList(draft.headers.flatMap { listOf(it.id, it.header.name, it.header.value) }),
            "customBodyJson" to draft.customBodyJson,
            "name" to draft.name,
            "baseUrl" to draft.baseUrl,
            "apiKey" to draft.apiKey,
            "authMode" to draft.authMode,
            "isEnabled" to draft.isEnabled,
            "endpointMode" to draft.endpointMode,
            "responsesStripReasoningStatus" to draft.responsesStripReasoningStatus,
            "hostedWebSearchEnabled" to draft.hostedWebSearchEnabled,
            "anthropicVersion" to draft.anthropicVersion,
            "vertexProject" to draft.vertexProject,
            "vertexLocation" to draft.vertexLocation,
            "balanceOptionEnabled" to draft.balanceOption.enabled,
            "balanceOptionPreset" to draft.balanceOption.preset,
            "balanceOptionApiPath" to draft.balanceOption.apiPath,
            "balanceOptionResultPath" to draft.balanceOption.resultPath,
            "balanceOptionUserId" to draft.balanceOption.userId,
            "balanceOptionAccessToken" to draft.balanceOption.accessToken,
            "sessionModelPattern" to draft.sessionModelPattern,
            "sessionPathPattern" to draft.sessionPathPattern,
            "sessionRetention" to draft.sessionRetention,
            "sessionKeySource" to draft.sessionKeySource,
            "sessionKeyField" to draft.sessionKeyField,
        )
    },
    restore = { state ->
        ProviderConfigDraft(
            headers = (state["headers"] as? List<*>)?.chunked(3)?.map {
                ProviderHeaderDraft(it[0] as String, CustomHeader(it[1] as String, it[2] as String))
            }.orEmpty(),
            customBodyJson = state["customBodyJson"] as? String
                ?: legacyBodiesJson(state["bodies"]),
            name = state.getValue("name") as String,
            baseUrl = state.getValue("baseUrl") as String,
            apiKey = state.getValue("apiKey") as String,
            authMode = ProviderAuthMode.parse(state["authMode"] as? String),
            isEnabled = state.getValue("isEnabled") as Boolean,
            endpointMode = state.getValue("endpointMode") as String,
            responsesStripReasoningStatus = state["responsesStripReasoningStatus"] as? Boolean ?: false,
            hostedWebSearchEnabled = state.getValue("hostedWebSearchEnabled") as Boolean,
            anthropicVersion = state.getValue("anthropicVersion") as String,
            vertexProject = state["vertexProject"] as? String ?: "",
            vertexLocation = state["vertexLocation"] as? String ?: GeminiProviderSetting.DEFAULT_VERTEX_LOCATION,
            balanceOption = BalanceOption(
                enabled = state["balanceOptionEnabled"] as? Boolean ?: false,
                preset = state["balanceOptionPreset"] as? String ?: BalanceOption.PRESET_CUSTOM,
                apiPath = state["balanceOptionApiPath"] as? String ?: "",
                resultPath = state["balanceOptionResultPath"] as? String ?: "",
                userId = state["balanceOptionUserId"] as? String ?: "",
                accessToken = state["balanceOptionAccessToken"] as? String ?: "",
            ),
            sessionModelPattern = state["sessionModelPattern"] as? String ?: SessionGatewayRule.DEFAULT_MODEL,
            sessionPathPattern = state["sessionPathPattern"] as? String ?: SessionGatewayRule.DEFAULT_PATH,
            sessionRetention = state["sessionRetention"] as? String ?: SessionGatewayRule.DEFAULT_RETENTION,
            sessionKeySource = state["sessionKeySource"] as? String ?: SessionGatewayRule.DEFAULT_SOURCE,
            sessionKeyField = state["sessionKeyField"] as? String ?: SessionGatewayRule.DEFAULT_FIELD,
        )
    },
)

internal fun ProviderConfigDraft.customBodyEntries(): Result<List<CustomBody>> =
    when (val parsed = CustomBodyFilter.parseJsonObject(customBodyJson)) {
        is CustomBodyFilter.ParseResult.Valid -> Result.success(parsed.entries)
        is CustomBodyFilter.ParseResult.Invalid -> Result.failure(
            IllegalArgumentException("Invalid custom request body: ${parsed.error}"),
        )
    }

// 旧版本逐行草稿若在进程恢复时出现，只迁移能无损组成 JSON 对象的完整行。
private fun legacyBodiesJson(raw: Any?): String {
    val rows = (raw as? List<*>)?.chunked(3).orEmpty()
    val entries = rows.mapNotNull { fields ->
        if (fields.size != 3 || fields.any { it !is String }) return@mapNotNull null
        val key = (fields[1] as String).trim()
        val value = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(fields[2] as String)
        }.getOrNull() ?: return@mapNotNull null
        key.takeIf(String::isNotEmpty)?.let { CustomBody(it, value) }
    }
    return CustomBodyFilter.formatJsonObject(entries)
}

internal fun buildUpdatedProvider(
    source: ProviderSetting,
    name: String,
    baseUrl: String,
    apiKey: String,
    authMode: String = ProviderAuthMode.DEFAULT,
    isEnabled: Boolean,
    endpointMode: String,
    responsesStripReasoningStatus: Boolean = source.responsesStripReasoningStatus,
    hostedWebSearchEnabled: Boolean,
    anthropicVersion: String,
    vertexProject: String = (source as? GeminiProviderSetting)?.vertexProject.orEmpty(),
    vertexLocation: String = (source as? GeminiProviderSetting)?.vertexLocation ?: GeminiProviderSetting.DEFAULT_VERTEX_LOCATION,
    customHeaders: List<CustomHeader>,
    customBody: List<CustomBody> = source.customBody,
    balanceOption: BalanceOption,
    sessionGatewayJson: String = "",
): ProviderSetting {
    return when (source) {
        is OpenAiCompatibleProviderSetting -> source.copy(
            customHeaders = customHeaders.map { it.copy(name = it.name.trim()) },
            customBody = customBody,
            balanceOption = balanceOption,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            authMode = ProviderAuthMode.parse(authMode),
            isEnabled = isEnabled,
            endpointMode = endpointMode,
            responsesStripReasoningStatus = responsesStripReasoningStatus,
            hostedWebSearchEnabled = hostedWebSearchEnabled,
            sessionGatewayJson = sessionGatewayJson,
        )
        is CustomProviderSetting -> source.copy(
            customHeaders = customHeaders.map { it.copy(name = it.name.trim()) },
            customBody = customBody,
            balanceOption = balanceOption,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            authMode = ProviderAuthMode.parse(authMode),
            isEnabled = isEnabled,
            endpointMode = endpointMode,
            responsesStripReasoningStatus = responsesStripReasoningStatus,
            hostedWebSearchEnabled = hostedWebSearchEnabled,
            sessionGatewayJson = sessionGatewayJson,
        )
        is AnthropicProviderSetting -> source.copy(
            customHeaders = customHeaders.map { it.copy(name = it.name.trim()) },
            customBody = customBody,
            balanceOption = balanceOption,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            authMode = ProviderAuthMode.parse(authMode),
            isEnabled = isEnabled,
            anthropicVersion = anthropicVersion.trim().ifBlank { AnthropicProviderSetting.DEFAULT_ANTHROPIC_VERSION },
            sessionGatewayJson = sessionGatewayJson,
        )
        is GeminiProviderSetting -> source.copy(
            customHeaders = customHeaders.map { it.copy(name = it.name.trim()) },
            customBody = customBody,
            balanceOption = balanceOption,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            authMode = ProviderAuthMode.parse(authMode),
            isEnabled = isEnabled,
            endpointMode = GeminiEndpointMode.normalize(endpointMode),
            vertexProject = vertexProject.trim(),
            vertexLocation = vertexLocation.trim().lowercase().ifBlank { GeminiProviderSetting.DEFAULT_VERTEX_LOCATION },
            hostedWebSearchEnabled = hostedWebSearchEnabled && GeminiEndpointMode.normalize(endpointMode) != GeminiEndpointMode.VERTEX_AI,
            sessionGatewayJson = sessionGatewayJson,
        )
    }
}

internal fun ProviderConfigDraft.encodedSessionGateway(): String = SessionGatewayRule.encode(
    SessionGatewayRule(
        modelPattern = sessionModelPattern.ifBlank { SessionGatewayRule.DEFAULT_MODEL },
        pathPattern = sessionPathPattern.ifBlank { SessionGatewayRule.DEFAULT_PATH },
        retention = sessionRetention.ifBlank { SessionGatewayRule.DEFAULT_RETENTION },
        keySource = sessionKeySource.ifBlank { SessionGatewayRule.DEFAULT_SOURCE },
        keyField = sessionKeyField.ifBlank { SessionGatewayRule.DEFAULT_FIELD },
    )
)

internal fun validateProviderDraft(context: android.content.Context, draft: ProviderConfigDraft): String? {
    if (draft.name.isBlank()) return context.getString(R.string.page_name_cannot_be_empty_ca8984)
    val uri = runCatching { java.net.URI(draft.baseUrl.trim()) }.getOrNull()
    if (uri == null || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
        return context.getString(R.string.page_base_url_must_be_a_valid_http_s_address_0e7d58)
    }
    if (GeminiEndpointMode.normalize(draft.endpointMode) == GeminiEndpointMode.VERTEX_AI) {
        runCatching { ProviderUrls.validateVertexChatEndpoint(draft.baseUrl, draft.vertexProject, draft.vertexLocation) }
            .exceptionOrNull()?.let { return it.message ?: "Vertex AI 接口配置无效" }
    }
    CustomHeaderFilter.validationError(draft.headers.map { it.header })?.let { return it }
    return customBodyValidationMessage(context, draft.customBodyJson)
}

internal fun ProviderConfigDraft.withGeminiEndpointMode(mode: String): ProviderConfigDraft {
    val normalized = GeminiEndpointMode.normalize(mode)
    val oldDefault = if (GeminiEndpointMode.normalize(endpointMode) == GeminiEndpointMode.VERTEX_AI)
        GeminiProviderSetting.DEFAULT_VERTEX_BASE_URL else GeminiProviderSetting.DEFAULT_BASE_URL
    val nextDefault = if (normalized == GeminiEndpointMode.VERTEX_AI)
        GeminiProviderSetting.DEFAULT_VERTEX_BASE_URL else GeminiProviderSetting.DEFAULT_BASE_URL
    return copy(endpointMode = normalized,
        baseUrl = if (baseUrl.isBlank() || baseUrl.trim().trimEnd('/') == oldDefault) nextDefault else baseUrl,
        hostedWebSearchEnabled = hostedWebSearchEnabled && normalized != GeminiEndpointMode.VERTEX_AI)
}
