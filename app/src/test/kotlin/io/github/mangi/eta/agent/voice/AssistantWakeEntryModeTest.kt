package io.github.mangi.eta.agent.voice

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 外部唤起通道（ENTRY_MODE 白名单）的纯函数契约。
 *
 * 覆盖「输入态唤不起来」的直接成因：任何不属于 voice / input 的值都必须被归一成 null，
 * 否则会残留在 pendingEntryMode 里，把下一次无关的唤起错误地拉到输入态。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AssistantWakeEntryModeTest {
    @Test
    fun entryModeWhitelistAcceptsVoiceAndInputOnly() {
        assertEquals("input", EtaAssistantOverlayService.normalizeEntryMode("input"))
        assertEquals("voice", EtaAssistantOverlayService.normalizeEntryMode("voice"))
        assertEquals("input", EtaAssistantOverlayService.normalizeEntryMode("  INPUT  "))
        assertEquals("voice", EtaAssistantOverlayService.normalizeEntryMode("Voice"))
    }

    @Test
    fun unknownOrMissingEntryModeFallsBackToDefaultSemantics() {
        listOf(null, "", "   ", "dictation", "inputx", "text", "0").forEach { raw ->
            assertNull("unexpected mode for <$raw>", EtaAssistantOverlayService.normalizeEntryMode(raw))
        }
    }

    @Test
    fun entryModeConstantsStayStableForExternalAutomation() {
        assertEquals("io.github.mangi.eta.agent.voice.extra.ENTRY_MODE", EtaAssistantOverlayService.EXTRA_ENTRY_MODE)
        assertEquals("io.github.mangi.eta.agent.voice.extra.SOFT_INPUT", EtaAssistantOverlayService.EXTRA_SOFT_INPUT)
        assertEquals("io.github.mangi.eta.agent.voice.WAKE", EtaAssistantWakeReceiver.ACTION_WAKE)
        assertEquals("input", EtaAssistantOverlayService.ENTRY_MODE_INPUT)
        assertEquals("voice", EtaAssistantOverlayService.ENTRY_MODE_VOICE)
    }
}
