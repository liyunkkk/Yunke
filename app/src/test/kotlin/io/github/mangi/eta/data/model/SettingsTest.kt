package io.github.mangi.eta.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    @Test
    fun memoryIsEnabledByDefault() {
        assertTrue(Settings().memoryEnabled)
    }

    @Test
    fun fileLoggingIsEnabledByDefault() {
        assertEquals(true, Settings().fileLoggingEnabled)
    }

    @Test
    fun overlayDockIsEnabledByDefault() {
        assertEquals(true, Settings().overlayDockEnabled)
    }

    @Test
    fun errorReconnectStaysOffByDefault() {
        assertEquals(ErrorReconnectPolicy.NONE, Settings().errorReconnectPolicy)
    }

    @Test
    fun startupConversationModeDefaultsToResumeLastAndParsesPersistedValues() {
        // YuNke 原冷启动即恢复上次对话，默认值保持该行为。
        assertEquals(StartupConversationMode.RESUME_LAST, Settings().startupConversationMode)
        assertEquals(
            StartupConversationMode.RESUME_LAST,
            StartupConversationMode.fromPersistedValue(null),
        )
        assertEquals(
            StartupConversationMode.RESUME_LAST,
            StartupConversationMode.fromPersistedValue("unknown_future_mode"),
        )
        assertEquals(
            StartupConversationMode.NEW_CONVERSATION,
            StartupConversationMode.fromPersistedValue(
                StartupConversationMode.NEW_CONVERSATION.persistedValue,
            ),
        )
    }

    @Test
    fun appearanceUsesBackwardCompatibleDefaults() {
        assertEquals(AppearanceSettings(), Settings().appearance)
    }
}
