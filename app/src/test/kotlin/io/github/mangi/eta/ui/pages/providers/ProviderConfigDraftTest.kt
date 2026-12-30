package io.github.mangi.eta.ui.pages.providers

import androidx.compose.runtime.saveable.SaverScope
import io.github.mangi.eta.agent.model.CustomBodyFilter
import io.github.mangi.eta.data.model.AnthropicProviderSetting
import io.github.mangi.eta.data.model.CustomBody
import io.github.mangi.eta.data.model.CustomProviderSetting
import io.github.mangi.eta.data.model.OpenAiCompatibleProviderSetting
import io.github.mangi.eta.data.model.ProviderSetting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class ProviderConfigDraftTest {
    private fun body(key: String, value: String) = CustomBody(key, Json.parseToJsonElement(value))
    private fun provider(bodies: List<CustomBody> = emptyList()) = AnthropicProviderSetting(
        id = "provider-test", name = "Claude", baseUrl = "https://example.invalid", customBody = bodies,
    )

    @Test fun emptyCustomBodyDraftIsValid() {
        val draft = ProviderConfigDraft.from(provider()).copy(customBodyJson = "   ")
        assertEquals(emptyList<CustomBody>(), draft.customBodyEntries().getOrThrow())
    }

    @Test fun parsesAllJsonTypesAndPreservesOrdering() {
        val draft = ProviderConfigDraft.from(provider()).copy(
            customBodyJson = """{"eta_prompt_cache":"1h","enabled":true,"count":123,"empty":null,"options":{"nested":[1,false]},"items":[1,"two"],"quoted_bool":"true","quoted_number":"123"}""",
        )
        val parsed = draft.customBodyEntries().getOrThrow()
        assertEquals(
            listOf("eta_prompt_cache", "enabled", "count", "empty", "options", "items", "quoted_bool", "quoted_number"),
            parsed.map { it.key },
        )
        assertTrue((parsed[0].value as JsonPrimitive).isString)
        assertFalse((parsed[1].value as JsonPrimitive).isString)
        assertFalse((parsed[2].value as JsonPrimitive).isString)
        assertEquals(JsonNull, parsed[3].value)
        assertTrue((parsed[6].value as JsonPrimitive).isString)
        assertTrue((parsed[7].value as JsonPrimitive).isString)
    }

    @Test fun rejectsProtectedBlankAndNonObjectCustomBody() {
        for (raw in listOf("""{"  ":1}""", """{"stream":false}""", "[1,2,3]")) {
            val draft = ProviderConfigDraft.from(provider()).copy(customBodyJson = raw)
            assertTrue(raw, draft.customBodyEntries().isFailure)
        }
    }

    @Test fun rejectsIncompleteAndNonJsonLiteralsIncludingNestedValues() {
        for (value in listOf("", "1h", "undefined", "NaN", "Infinity", "01", "+1", "[NaN]", """{"x":undefined}""", "{", "true false")) {
            val draft = ProviderConfigDraft.from(provider()).copy(customBodyJson = """{"field":$value}""")
            assertTrue("Must reject invalid JSON: $value", draft.customBodyEntries().isFailure)
        }
    }

    @Test fun parseErrorsDoNotExposeEnteredSecrets() {
        val draft = ProviderConfigDraft.from(provider()).copy(
            customBodyJson = """{"private_field":"SECRET_SENTINEL}""",
        )
        val error = draft.customBodyEntries().exceptionOrNull()
        assertNotNull(error)
        assertFalse(error!!.message.orEmpty().contains("SECRET_SENTINEL"))
        assertNull(error.cause)
    }

    @Test fun fromProviderKeepsJsonRepresentationsAndOrdering() {
        val bodies = listOf(body("eta_prompt_cache", "\"5m\""), body("options", "{\"enabled\":true}"))
        val draft = ProviderConfigDraft.from(provider(bodies))
        assertEquals(bodies, draft.customBodyEntries().getOrThrow())
        assertEquals(CustomBodyFilter.formatJsonObject(bodies), draft.customBodyJson)
    }

    @Test fun saverPreservesIncompleteCustomBodyDraft() {
        val draft = ProviderConfigDraft.from(provider()).copy(customBodyJson = "{")
        val saved = with(ProviderConfigDraftSaver) { SaverScope { true }.save(draft) }
        assertEquals(draft, ProviderConfigDraftSaver.restore(requireNotNull(saved)))
    }

    @Test fun updatedBodiesArePersistedForAllProviderTypesAndCanBeDeleted() {
        val providers: List<ProviderSetting> = listOf(
            provider(),
            OpenAiCompatibleProviderSetting(id = "openai", name = "OpenAI", baseUrl = "https://example.invalid"),
            CustomProviderSetting(id = "custom", name = "Custom", baseUrl = "https://example.invalid"),
        )
        val bodies = listOf(body("eta_prompt_cache", "\"1h\""))
        for (source in providers) {
            val updated = update(source, bodies)
            assertEquals(source::class, updated::class)
            assertEquals(bodies, updated.customBody)
            assertEquals(bodies, ProviderConfigDraft.from(updated).customBodyEntries().getOrThrow())
            assertTrue(update(updated, emptyList()).customBody.isEmpty())
        }
    }

    @Test fun omittedCustomBodyArgumentPreservesExistingProviderFields() {
        val source = provider(listOf(body("existing", "true")))
        val draft = ProviderConfigDraft.from(source)
        val updated = buildUpdatedProvider(
            source = source, name = draft.name, baseUrl = draft.baseUrl, apiKey = draft.apiKey,
            isEnabled = draft.isEnabled, endpointMode = draft.endpointMode,
            hostedWebSearchEnabled = draft.hostedWebSearchEnabled, anthropicVersion = draft.anthropicVersion,
            customHeaders = source.customHeaders, balanceOption = draft.balanceOption,
        )
        assertEquals(source.customBody, updated.customBody)
    }

    private fun update(source: ProviderSetting, bodies: List<CustomBody>): ProviderSetting {
        val draft = ProviderConfigDraft.from(source)
        return buildUpdatedProvider(
            source = source, name = draft.name, baseUrl = draft.baseUrl, apiKey = draft.apiKey,
            isEnabled = draft.isEnabled, endpointMode = draft.endpointMode,
            hostedWebSearchEnabled = draft.hostedWebSearchEnabled, anthropicVersion = draft.anthropicVersion,
            customHeaders = source.customHeaders, customBody = bodies, balanceOption = draft.balanceOption,
        )
    }
}
