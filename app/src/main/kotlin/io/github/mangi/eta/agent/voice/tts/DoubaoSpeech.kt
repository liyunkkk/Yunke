package io.github.mangi.eta.agent.voice.tts

import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.SpeechSynthesisModels
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/** 豆包语音 HTTP：音频生成 create，以及 seed-tts 单向流。不走 OpenAI /audio/speech。 */
internal object DoubaoSpeech {
    const val CREATE_URL = "https://openspeech.bytedance.com/api/v3/tts/create"
    const val UNIDIRECTIONAL_URL = "https://openspeech.bytedance.com/api/v3/tts/unidirectional"

    fun matchesModel(modelId: String): Boolean {
        val id = modelId.lowercase()
        return "seed-audio" in id || "seed-tts" in id
    }

    fun isOpenspeech(baseUrl: String): Boolean =
        baseUrl.trim().toHttpUrlOrNull()?.host.equals("openspeech.bytedance.com", ignoreCase = true)

    fun matchesEndpoint(baseUrl: String): Boolean {
        val host = baseUrl.trim().toHttpUrlOrNull()?.host.orEmpty().lowercase()
        return isOpenspeech(baseUrl) ||
            host.endsWith(".volces.com") ||
            host == "volces.com" ||
            host.endsWith(".volcengine.com") ||
            host == "volcengine.com"
    }

    fun extraModels(provider: ProviderSetting): List<Model> =
        SpeechSynthesisModels.catalogModels(provider)

    fun usesCreate(modelId: String): Boolean = "seed-audio" in modelId.lowercase()

    fun resourceId(modelId: String): String {
        val id = modelId.lowercase()
        return when {
            "seed-tts-1.0-concurr" in id -> "seed-tts-1.0-concurr"
            "seed-tts-1.0" in id -> "seed-tts-1.0"
            else -> "seed-tts-2.0"
        }
    }

    fun requestId(): String = UUID.randomUUID().toString()

    fun createBody(model: String, text: String, speaker: String): String =
        JSONObject()
            .put("model", model.ifBlank { "seed-audio-1.0" })
            .put("text_prompt", text)
            .put(
                "references",
                JSONArray().put(JSONObject().put("speaker", speaker)),
            )
            .put(
                "audio_config",
                JSONObject()
                    .put("format", "mp3")
                    .put("sample_rate", 24000),
            )
            .toString()

    fun unidirectionalBody(text: String, speaker: String): String =
        JSONObject()
            .put("user", JSONObject().put("uid", "daiyu"))
            .put(
                "req_params",
                JSONObject()
                    .put("text", text)
                    .put("speaker", speaker)
                    .put(
                        "audio_params",
                        JSONObject().put("format", "mp3").put("sample_rate", 24000),
                    ),
            )
            .toString()

    data class AudioPayload(val bytes: ByteArray, val extension: String)

    fun decodeAudio(bytes: ByteArray): AudioPayload {
        val stripped = stripId3(bytes)
        return when {
            looksLikeMp3(stripped) || looksLikeMp3(bytes) -> AudioPayload(bytes, "mp3")
            looksLikeWav(bytes) -> AudioPayload(bytes, "wav")
            looksLikeOgg(bytes) -> AudioPayload(bytes, "ogg")
            else -> AudioPayload(pcmToWav(bytes), "wav")
        }
    }

    private fun looksLikeMp3(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val id3 = bytes.size >= 10 && bytes[0] == 73.toByte() && bytes[1] == 68.toByte() && bytes[2] == 51.toByte()
        val frame = (bytes[0].toInt() and 0xff) == 0xff &&
            (bytes[1].toInt() and 0xe0) == 0xe0 && (bytes[1].toInt() and 0x06) != 0
        return id3 || frame
    }

    private fun looksLikeWav(bytes: ByteArray): Boolean =
        bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()

    private fun looksLikeOgg(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'O'.code.toByte() && bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() && bytes[3] == 'S'.code.toByte()

    private fun stripId3(bytes: ByteArray): ByteArray {
        if (bytes.size < 10 || bytes[0] != 73.toByte() || bytes[1] != 68.toByte() || bytes[2] != 51.toByte()) return bytes
        val size = ((bytes[6].toInt() and 0x7f) shl 21) or
            ((bytes[7].toInt() and 0x7f) shl 14) or
            ((bytes[8].toInt() and 0x7f) shl 7) or
            (bytes[9].toInt() and 0x7f)
        val start = 10 + size
        return if (start in 1 until bytes.size) bytes.copyOfRange(start, bytes.size) else bytes
    }

    fun pcmToWav(pcm: ByteArray, sampleRate: Int = 24000, channels: Int = 1, bits: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * bits / 8
        val dataSize = pcm.size
        val out = java.io.ByteArrayOutputStream(44 + dataSize)
        fun writeString(value: String) = out.write(value.toByteArray(Charsets.US_ASCII))
        fun writeInt(value: Int) {
            out.write(value and 0xff)
            out.write(value shr 8 and 0xff)
            out.write(value shr 16 and 0xff)
            out.write(value shr 24 and 0xff)
        }
        fun writeShort(value: Int) {
            out.write(value and 0xff)
            out.write(value shr 8 and 0xff)
        }
        writeString("RIFF")
        writeInt(36 + dataSize)
        writeString("WAVE")
        writeString("fmt ")
        writeInt(16)
        writeShort(1)
        writeShort(channels)
        writeInt(sampleRate)
        writeInt(byteRate)
        writeShort(channels * bits / 8)
        writeShort(bits)
        writeString("data")
        writeInt(dataSize)
        out.write(pcm)
        return out.toByteArray()
    }

    // ---- 豆包语音合成 3.0 独立协议（移植自 Mangi-11/Eta 5b67d2d6，适配 YuNke 语音栈）----
    const val V3_MODEL_ID = "doubao-seed-tts-3.0"
    const val V3_LEGACY_MODEL_ID = "seed-tts-3.0"
    const val V3_DEFAULT_BASE_URL = "https://voice.cn-beijing.volces.com"
    private const val V3_SAMPLE_RATE = 24_000
    private val SAFE_ERROR_CODE = Regex("[a-zA-Z0-9_.-]{1,48}")

    /** 兼容旧版落盘的 seed-tts-3.0 标识，统一归一化为官方 3.0 模型 ID。 */
    fun normalizeModelId(modelId: String): String {
        val trimmed = modelId.trim()
        return if (trimmed.equals(V3_LEGACY_MODEL_ID, ignoreCase = true)) V3_MODEL_ID else trimmed
    }

    /** 是否走独立 3.0 协议（/api/v3/text-to-speech/{voice_id}/streaming，无 X-Api-Resource-Id）。 */
    fun isV3(modelId: String): Boolean {
        val normalized = normalizeModelId(modelId)
        return normalized.equals(V3_MODEL_ID, ignoreCase = true) ||
            normalized.startsWith("doubao-seed-tts-3", ignoreCase = true) ||
            normalized.startsWith("dola-seed-tts-3", ignoreCase = true)
    }

    /**
     * 3.0 实际服务地址：未改写或仍为 2.0 官方默认域名时切到 3.0 默认域名，
     * 用户自定义网关地址原样保留。
     */
    fun v3BaseUrl(configuredBaseUrl: String): String {
        val trimmed = configuredBaseUrl.trim().trimEnd('/')
        return if (trimmed.isEmpty() ||
            trimmed.equals("https://openspeech.bytedance.com", ignoreCase = true)
        ) {
            V3_DEFAULT_BASE_URL
        } else {
            trimmed
        }
    }

    fun v3Url(configuredBaseUrl: String, voiceId: String): String {
        val base = v3BaseUrl(configuredBaseUrl).toHttpUrlOrNull()
            ?: throw SpeechPlaybackFailure("豆包语音合成 3.0 服务地址无效")
        return base.newBuilder()
            .addPathSegments("api/v3/text-to-speech")
            .addPathSegment(voiceId)
            .addPathSegment("streaming")
            .build()
            .toString()
    }

    /** pcm 输出按规范省略 bit_rate；省略 language_code 走服务端默认 auto。 */
    fun v3Body(modelId: String, text: String): String =
        JSONObject()
            .put("text", text)
            .put("model_id", normalizeModelId(modelId).ifBlank { V3_MODEL_ID })
            .put(
                "output_format",
                JSONObject().put("format", "pcm").put("sample_rate", V3_SAMPLE_RATE),
            )
            .put("enable_subtitle", false)
            .toString()

    /**
     * 3.0 HTTP 单向流式 JSONL 解码：每行一个带 event 字段的 JSON 对象，
     * audio 为 base64 PCM 分片，拼齐后封装 WAV。error 事件映射为脱敏提示。
     */
    fun decodeV3Stream(bytes: ByteArray): ByteArray {
        val text = bytes.decodeToString().trim()
        speechCheck(text.isNotBlank()) { "朗读接口返回了空响应" }
        val pcm = java.io.ByteArrayOutputStream()
        var finished = false
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("data:").trim()
            if (line.isEmpty() || line == "[DONE]") return@forEach
            val message = runCatching { JSONObject(line) }.getOrNull()
                ?: throw SpeechPlaybackFailure("豆包语音合成 3.0 返回了无效数据")
            when (message.optString("event")) {
                "ready", "alignment" -> Unit
                "audio" -> {
                    val encoded = message.optString("audio")
                    if (encoded.isNotEmpty()) {
                        val decoded = runCatching {
                            java.util.Base64.getDecoder().decode(encoded.filterNot { it.isWhitespace() })
                        }.getOrNull() ?: throw SpeechPlaybackFailure("豆包语音合成 3.0 音频数据无效")
                        pcm.write(decoded)
                    }
                }
                "final" -> {
                    if (message.optBoolean("is_final", false) &&
                        message.optString("reason") == "TTS_STREAM_FINAL_REASON_CLOSED"
                    ) {
                        finished = true
                    }
                }
                "error" -> throw SpeechPlaybackFailure(v3ErrorMessage(message.optJSONObject("error")))
            }
        }
        speechCheck(pcm.size() > 0) { "朗读接口没有返回音频数据" }
        speechCheck(finished) { "豆包语音合成 3.0 连接提前结束，音频不完整，请重试" }
        return pcmToWav(pcm.toByteArray(), sampleRate = V3_SAMPLE_RATE)
    }

    /**
     * 解析 3.0 非 2xx 响应中的结构化错误码。脱敏红线：仅读取标识符形式的
     * code 与 type，不透传服务端原始 message。
     */
    fun v3HttpErrorMessage(status: Int, body: String): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json != null) {
            val errorObj = json.optJSONObject("error")
            if (errorObj != null || json.optString("event") == "error") {
                return v3ErrorMessage(errorObj, httpStatus = status)
            }
            val legacyCode = json.optJSONObject("header")?.optInt("code", 0)?.takeIf { it != 0 }
                ?: json.optInt("code", 0)
            if (legacyCode != 0) return v2CodeMessage(legacyCode)
        }
        return when (status) {
            402 -> "豆包语音服务余额不足，请检查账号额度"
            401, 403 -> "语音服务认证失败，请检查凭据和服务权限"
            429 -> "豆包语音服务请求过于频繁或并发已达上限，请稍后重试"
            else -> "朗读接口 HTTP $status，请核对 Speech 协议、模型与音色"
        }
    }

    fun v3ErrorMessage(errorObj: JSONObject?, httpStatus: Int? = null): String {
        val rawCode = errorObj?.optString("code").orEmpty().trim()
        val rawType = errorObj?.optString("type").orEmpty().trim()
        val safeCode = rawCode.takeIf { SAFE_ERROR_CODE.matches(it) }
        return when (safeCode) {
            "invalid_api_key", "missing_api_key", "invalid_authorization_header", "unauthorized" ->
                "豆包 API Key 无效或格式错误，请检查凭据"
            "voice_access_denied" -> "当前账号无权使用该豆包音色（voice_access_denied）"
            "model_access_denied" -> "当前账号未开通该豆包模型权限（model_access_denied）"
            "forbidden", "insufficient_permissions" -> "当前账号无该豆包服务权限（$safeCode）"
            "insufficient_credits" -> "豆包语音服务余额不足，请检查账号额度"
            "voice_not_found", "invalid_voice_id" -> "未找到该豆包音色，请检查音色 ID 是否匹配 3.0"
            "model_not_found", "unsupported_model" -> "当前豆包模型不可用，请检查模型 ID 配置"
            "rate_limit_exceeded", "concurrent_limit_exceeded" ->
                "豆包语音服务请求过于频繁或并发已达上限，请稍后重试"
            "invalid_parameters", "missing_required_field", "invalid_voice_settings",
            "invalid_output_format", "text_too_long", "empty_text", "invalid_text",
            "bad_request", "malformed_json", "invalid_content_type", "request_too_large",
            -> "豆包语音合成参数无效（$safeCode）"
            else -> when {
                rawType == "authentication_error" || rawType == "authorization_error" ||
                    httpStatus == 401 || httpStatus == 403 ->
                    if (safeCode != null) "当前账号无该豆包服务权限（$safeCode）"
                    else "语音服务认证失败，请检查凭据和服务权限"
                rawType == "payment_required" || httpStatus == 402 ->
                    "豆包语音服务余额不足，请检查账号额度"
                rawType == "rate_limit_error" || httpStatus == 429 ->
                    "豆包语音服务请求过于频繁或并发已达上限，请稍后重试"
                safeCode != null -> "豆包语音合成失败（$safeCode）"
                else -> "豆包语音合成失败，请检查音色和服务配置"
            }
        }
    }

    /** 豆包 2.0 数字业务码映射，不透传原始 message。 */
    fun v2CodeMessage(code: Int): String = when (code) {
        45000030 -> "豆包资源未授权或资源 ID 无效（45000030），请检查服务开通状态与模型版本"
        45000000 -> "豆包音色或资源鉴权失败（45000000），请检查音色权限与模型版本"
        55000000 -> "豆包语音合成失败（55000000），请检查音色与模型版本是否匹配"
        else -> "豆包语音合成失败（$code）"
    }
}
