package io.github.mangi.eta.agent.voice.tts

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import java.util.Base64
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubaoSpeechTest {
    private val mp3 = byteArrayOf(73, 68, 51, 4, 0, 0, 0, 0, 0, 0, 0)
    private val config = AgentModelClient.ModelConfig(
        baseUrl = "https://openspeech.bytedance.com",
        apiKey = "volc-key",
        model = "seed-audio-1.0",
        providerSourceType = "doubao-speech",
        systemPrompt = "never send",
    )

    private fun client(code: Int = 200, type: String, bytes: ByteArray, inspect: (okhttp3.Request) -> Unit = {}): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            inspect(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .header("Content-Type", type).body(bytes.toResponseBody(type.toMediaType())).build()
        }.build()

    @Test
    fun extraModelsStayOnDoubaoSpeechProvider() {
        val ark = OpenAiCompatibleProviderSetting(
            id = "p", name = "火山", baseUrl = "https://ark.cn-beijing.volces.com/api/coding/v3", apiKey = "k",
        )
        assertTrue(DoubaoSpeech.extraModels(ark).isEmpty())
        val speech = ark.copy(baseUrl = "https://openspeech.bytedance.com")
        val ids = DoubaoSpeech.extraModels(speech).map { it.modelId }
        assertTrue(ids.contains("seed-tts-2.0"))
        assertTrue(ids.contains("seed-audio-1.0"))
    }

    @Test
    fun createUsesOfficialUrlAndVoiceKey() = runBlocking {
        val json = JSONObject().put("audio", Base64.getEncoder().encodeToString(mp3)).toString()
        val http = client(type = "application/json", bytes = json.toByteArray()) { request ->
            assertEquals(DoubaoSpeech.CREATE_URL, request.url.toString())
            assertEquals("volc-key", request.header("X-Api-Key"))
            assertEquals(null, request.header("Authorization"))
            assertFalse(request.header("X-Api-Request-Id").isNullOrBlank())
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val payload = JSONObject(body)
            assertEquals("seed-audio-1.0", payload.getString("model"))
            assertEquals("你好", payload.getString("text_prompt"))
            assertEquals("zh_female_vv_uranus_bigtts", payload.getJSONArray("references").getJSONObject(0).getString("speaker"))
            assertEquals("mp3", payload.getJSONObject("audio_config").getString("format"))
            assertFalse(body.contains("never send"))
        }
        assertArrayEquals(mp3, CloudSpeechSynthesizer(http).synthesize(config, "你好", "zh_female_vv_uranus_bigtts"))
    }

    @Test
    fun seedTtsUsesUnidirectionalResource() = runBlocking {
        val http = client(type = "audio/mpeg", bytes = mp3) { request ->
            assertEquals(DoubaoSpeech.UNIDIRECTIONAL_URL, request.url.toString())
            assertEquals("seed-tts-2.0", request.header("X-Api-Resource-Id"))
            assertEquals(null, request.header("X-Api-App-Key"))
            assertEquals("volc-key", request.header("X-Api-Key"))
            val body = JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            assertEquals("你好", body.getJSONObject("req_params").getString("text"))
            assertEquals("zh_male_yunzhou_jupiter_bigtts", body.getJSONObject("req_params").getString("speaker"))
        }
        val tts = config.copy(model = "seed-tts-2.0")
        assertArrayEquals(mp3, CloudSpeechSynthesizer(http).synthesize(tts, "你好", "zh_male_yunzhou_jupiter_bigtts"))
    }

    @Test
    fun createErrorJsonDoesNotLeakSecret() = runBlocking {
        val http = client(401, "application/json", "{\"error\":\"volc-key/private\"}".toByteArray())
        val message = try {
            CloudSpeechSynthesizer(http).synthesize(config, "你好", "a")
            throw AssertionError("expected failure")
        } catch (e: SpeechPlaybackFailure) {
            e.message.orEmpty()
        }
        assertTrue(message.contains("401"))
        assertFalse(message.contains("volc-key"))
        assertFalse(message.contains("private"))
    }

    @Test
    fun seedTtsConcatenatesJsonStream() = runBlocking {
        val chunk = Base64.getEncoder().encodeToString(mp3)
        val body = """
            {"code":0,"data":"$chunk"}
            {"code":20000000,"message":"OK","data":""}
        """.trimIndent()
        val http = client(type = "application/json", bytes = body.toByteArray())
        val tts = config.copy(model = "seed-tts-2.0")
        assertArrayEquals(mp3, CloudSpeechSynthesizer(http).synthesize(tts, "你好", "zh_female_vv_uranus_bigtts"))
    }


    @Test
    fun pcmIsWrappedAsWav() {
        val pcm = ByteArray(4800) { (it % 256).toByte() }
        val wav = DoubaoSpeech.decodeAudio(pcm)
        assertEquals("wav", wav.extension)
        assertEquals('R'.code.toByte(), wav.bytes[0])
        assertTrue(wav.bytes.size > pcm.size)
    }

    @Test
    fun concatenatedJsonObjectsAreAllConsumed() {
        val a = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))
        val b = Base64.getEncoder().encodeToString(byteArrayOf(4, 5, 6))
        val text = """{"code":0,"data":"$a"}{"code":0,"data":"$b"}{"code":20000000,"data":""}"""
        val payloads = CloudSpeechSynthesizer.extractJsonPayloads(text)
        assertEquals(3, payloads.size)
        val joined = payloads.joinToString("") { it.optString("data") }
        assertEquals(a + b, joined)
    }

    @Test
    fun v3UsesIndependentProtocolAndMapsVoice() = runBlocking {
        val pcm = ByteArray(4800) { (it % 256).toByte() }
        val chunk = Base64.getEncoder().encodeToString(pcm)
        val body = listOf(
            """{"event":"ready"}""",
            """{"event":"audio","audio":"$chunk"}""",
            """{"event":"final","is_final":true,"reason":"TTS_STREAM_FINAL_REASON_CLOSED"}""",
        ).joinToString("\n")
        val http = client(type = "application/json", bytes = body.toByteArray()) { request ->
            assertEquals(
                "https://voice.cn-beijing.volces.com/api/v3/text-to-speech/" +
                    "multi_female_xiaohe_taiwan_v3_uranus_bigtts/streaming",
                request.url.toString(),
            )
            assertEquals("volc-key", request.header("X-Api-Key"))
            assertEquals(null, request.header("X-Api-Resource-Id"))
            assertFalse(request.header("X-Request-Id").isNullOrBlank())
            val payload = JSONObject(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
            assertEquals("doubao-seed-tts-3.0", payload.getString("model_id"))
            assertEquals("你好", payload.getString("text"))
            assertEquals("pcm", payload.getJSONObject("output_format").getString("format"))
            assertEquals(24000, payload.getJSONObject("output_format").getInt("sample_rate"))
            assertFalse(payload.has("language_code"))
        }
        // 旧落盘标识 seed-tts-3.0 + 2.0 音色，应归一化模型并映射音色。
        val tts = config.copy(model = "seed-tts-3.0")
        val wav = CloudSpeechSynthesizer(http).synthesize(tts, "你好", "zh_female_xiaohe_uranus_bigtts")
        assertEquals('R'.code.toByte(), wav[0])
        assertEquals(44 + pcm.size, wav.size)
    }

    @Test
    fun v3CatalogVoicesAndLegacyMigration() {
        assertTrue(DoubaoSpeech.isV3("doubao-seed-tts-3.0"))
        assertTrue(DoubaoSpeech.isV3("seed-tts-3.0"))
        assertFalse(DoubaoSpeech.isV3("seed-tts-2.0"))
        assertEquals("multi_female_tuanzi_v3_uranus_bigtts",
            DoubaoVoices.normalizeForV3("multi_female_vv_v3_uranus_bigtts"))
        assertEquals("multi_male_jamie_v3_uranus_bigtts",
            DoubaoVoices.normalizeForV3("multi_male_alex_v3_uranus_bigtts"))
        assertEquals(DoubaoVoices.v3DefaultId,
            DoubaoVoices.normalizeForV3("zh_female_vv_uranus_bigtts"))
        assertEquals("custom_voice_id", DoubaoVoices.normalizeForV3("custom_voice_id"))
        val ids = DoubaoSpeech.extraModels(
            OpenAiCompatibleProviderSetting(
                id = "p", name = "豆包", baseUrl = "https://openspeech.bytedance.com", apiKey = "k",
            ),
        ).map { it.modelId }
        assertTrue(ids.contains("doubao-seed-tts-3.0"))
        assertEquals(DoubaoVoices.v3Catalog,
            SpeechVoices.catalog(SpeechEngine.DOUBAO, "doubao-seed-tts-3.0"))
    }

    @Test
    fun v3ErrorMappingDoesNotLeakRawMessage() {
        val message = DoubaoSpeech.v3HttpErrorMessage(
            403,
            """{"error":{"code":"voice_access_denied","type":"authorization_error","message":"secret detail"}}""",
        )
        assertTrue(message.contains("voice_access_denied"))
        assertFalse(message.contains("secret"))
        assertTrue(DoubaoSpeech.v3HttpErrorMessage(402, "{}").contains("余额不足"))
        assertTrue(DoubaoSpeech.v3HttpErrorMessage(200, """{"header":{"code":45000030}}""")
            .contains("45000030"))
    }
}
