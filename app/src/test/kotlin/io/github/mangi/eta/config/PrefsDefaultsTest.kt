package io.github.mangi.eta.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PrefsDefaultsTest {
    @Test
    fun defaultsMatchRecommendedInitialSettings() {
        assertEquals(
            mapOf(
                Prefs.Keys.POWER_KEY_TAKEOVER to false,
                Prefs.Keys.ASSISTANT_AUTO_CONFIG to false,
                Prefs.Keys.HOTWORD_SELF_HEAL to false,
                Prefs.Keys.GESTURE_BAR_CIRCLE_TO_SEARCH to true,
                Prefs.Keys.DOUBLE_FINGER_CIRCLE_TO_SEARCH to false,
                Prefs.Keys.LOCKSCREEN_VOICE_COMMAND to false,
                Prefs.Keys.SCREEN_ON_VOICE_COMMAND to false,
                Prefs.Keys.AGENT_CUSTOM_MODEL to true,
                Prefs.Keys.AGENT_REQUIRE_PREFIX to false,
                Prefs.Keys.AGENT_TERMINAL_TOOLS to true,
                Prefs.Keys.AGENT_BROWSER_TOOLS to true,
                Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS to true,
                Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS to true,
                Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS to true,
                Prefs.Keys.AGENT_THINKING_ENABLED to true,
                Prefs.Keys.AGENT_AUTO_COMPRESS_ENABLED to false,
                Prefs.Keys.SUBAGENT_POLL_GUARD to false,
                Prefs.Keys.AGENT_MIND_ENABLED to false,
                Prefs.Keys.AGENT_MIND_PULSE_ENABLED to false,
                Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE to false,
                Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE_ACK to false,
                Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE to false,
                Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE_ACK to false,
                Prefs.Keys.AGENT_MIND_DEEP_RESEARCH to false,
                Prefs.Keys.AGENT_MIND_DEEP_RESEARCH_ACK to false,
                Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH to false,
                Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH_ACK to false,
                Prefs.Keys.MODEL_RETRY_JITTER to false,
                Prefs.Keys.AGENT_COMPRESS_CUSTOM_MODEL_ENABLED to false,
                Prefs.Keys.HAPTIC_TOUCH_FEEDBACK to true,
                Prefs.Keys.HAPTIC_MESSAGE_GENERATION to true,
                Prefs.Keys.HAPTIC_BACKGROUND to true,
                Prefs.Keys.HAPTIC_BACKGROUND_REASONING to true,
            ),
            Prefs.Keys.BOOLEAN_DEFAULTS,
        )
        assertFalse(
            Prefs.Keys.BOOLEAN_DEFAULTS.containsKey(Prefs.Keys.POWER_KEY_ASSISTANT_TARGET),
        )
    }

    @Test
    fun localAgentKeysMatchRuntimeOwnedSettings() {
        assertEquals(
            setOf(
                Prefs.Keys.AGENT_TERMINAL_TOOLS,
                Prefs.Keys.AGENT_BROWSER_TOOLS,
                Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS,
                Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS,
                Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
                Prefs.Keys.AGENT_THINKING_ENABLED,
                Prefs.Keys.AGENT_AUTO_COMPRESS_ENABLED,
                Prefs.Keys.SUBAGENT_POLL_GUARD,
                Prefs.Keys.AGENT_MIND_ENABLED,
                Prefs.Keys.AGENT_MIND_PULSE_ENABLED,
                Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE,
                Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE_ACK,
                Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE,
                Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE_ACK,
                Prefs.Keys.AGENT_MIND_DEEP_RESEARCH,
                Prefs.Keys.AGENT_MIND_DEEP_RESEARCH_ACK,
                Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH,
                Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH_ACK,
                Prefs.Keys.MODEL_RETRY_JITTER,
                Prefs.Keys.AGENT_COMPRESS_CUSTOM_MODEL_ENABLED,
                Prefs.Keys.HAPTIC_TOUCH_FEEDBACK,
                Prefs.Keys.HAPTIC_MESSAGE_GENERATION,
                Prefs.Keys.HAPTIC_BACKGROUND,
                Prefs.Keys.HAPTIC_BACKGROUND_REASONING,
            ),
            Prefs.Keys.LOCAL_AGENT_KEYS,
        )
    }
}
