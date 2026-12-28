package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Model(
    val id: String,
    val modelId: String,
    val displayName: String,
    val ownedBy: String? = null,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val sortOrder: Int = 0,
    val contextWindow: Int? = null,
    val contextWindowOverride: Int? = null,
    /** Catalog/remote metadata; null means the provider did not declare a limit. */
    val maxOutputTokens: Int? = null,
    /** User override; null follows [maxOutputTokens]. */
    val maxOutputTokensOverride: Int? = null,
    val inputModalities: List<String> = listOf(TEXT_MODALITY),
    val outputModalities: List<String> = listOf(TEXT_MODALITY),
    val attachment: Boolean? = null,
    /** User override, independent of provider metadata. */
    val visionOverride: Boolean? = null,
    val toolCall: Boolean? = null,
    val reasoning: Boolean? = null,
    val reasoningCapabilities: ModelReasoningCapabilities? = null,
    val reasoningOverride: Boolean? = null,
    val reasoningCapabilitiesOverride: ModelReasoningCapabilities? = null,
    val preferredReasoningEffort: ReasoningEffort? = null,
    val structuredOutput: Boolean? = null,
    val supportsTemperature: Boolean? = null,
    val customHeaders: List<CustomHeader> = emptyList(),
    val customBody: List<CustomBody> = emptyList(),
    val source: ModelSource = ModelSource.MANUAL,
    val createdAt: Long = System.currentTimeMillis()
) {
    val effectiveContextWindow: Int?
        get() = contextWindowOverride ?: contextWindow

    val effectiveMaxOutputTokens: Int?
        get() = maxOutputTokensOverride ?: maxOutputTokens

    val effectiveReasoning: Boolean?
        get() = reasoningOverride ?: reasoning

    val effectiveReasoningCapabilities: ModelReasoningCapabilities?
        get() = when (reasoningOverride) {
            false -> null
            true -> reasoningCapabilitiesOverride ?: ModelReasoningCapabilities()
            null -> reasoningCapabilities
        }

    val supportsVision: Boolean
        get() = visionOverride ?: attachment ?: VisionChatModels.matches(this)

    val supportsVideo: Boolean
        get() = inputModalities.any { it.equals(VIDEO_MODALITY, ignoreCase = true) }

    val supportsImageGeneration: Boolean
        get() = ImageGenerationModels.matches(this)

    val supportsVideoGeneration: Boolean
        get() = VideoGenerationModels.matches(this)

    val supportsSpeechSynthesis: Boolean
        get() = SpeechSynthesisModels.matches(this)

    val supportsTools: Boolean
        get() = toolCall == true

    val supportsReasoning: Boolean
        get() = effectiveReasoning == true

    companion object {
        const val TEXT_MODALITY = "text"
        const val IMAGE_MODALITY = "image"
        const val VIDEO_MODALITY = "video"
        const val AUDIO_MODALITY = "audio"
    }
}

@Serializable
enum class ModelSource {
    MANUAL,
    REMOTE,
    CATALOG,
}
