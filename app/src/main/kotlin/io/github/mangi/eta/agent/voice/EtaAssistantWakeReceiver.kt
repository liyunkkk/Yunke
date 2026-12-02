package io.github.mangi.eta.agent.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mangi.eta.core.AndroidAgentLogger

/**
 * 外部自动化唤起云科浮窗的公开入口。
 *
 * 浮窗服务 [EtaAssistantOverlayService] 保持 `android:exported="false"`（任意应用都不该直接拉起覆盖层），
 * 由这个已导出的 receiver 作为唯一对外出口：只做参数白名单校验后转发，不持有任何界面状态。
 *
 * 唤起输入态：
 * ```
 * am broadcast -a io.github.mangi.eta.agent.voice.WAKE \
 *   --es io.github.mangi.eta.agent.voice.extra.ENTRY_MODE input
 * ```
 *
 * 唤起语音态：
 * ```
 * am broadcast -a io.github.mangi.eta.agent.voice.WAKE \
 *   --es io.github.mangi.eta.agent.voice.extra.ENTRY_MODE voice
 * ```
 *
 * 不带 `ENTRY_MODE` 时沿用原有语义（有录音权限即语音态，否则提示 + 键盘）。
 */
class EtaAssistantWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_WAKE) return
        val entryMode = EtaAssistantOverlayService.normalizeEntryMode(
            intent.getStringExtra(EtaAssistantOverlayService.EXTRA_ENTRY_MODE),
        )
        val softInput = intent.getBooleanExtra(EtaAssistantOverlayService.EXTRA_SOFT_INPUT, false)
        val conversationKey = intent.getStringExtra(EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY)
        AndroidAgentLogger.info(
            "Eta assistant wake via receiver: mode=${entryMode ?: "default"}, softInput=$softInput",
        )
        EtaAssistantOverlayService.requestWake(
            context = context,
            entryMode = entryMode,
            softInput = softInput,
            conversationKey = conversationKey,
        )
    }

    companion object {
        const val ACTION_WAKE = "io.github.mangi.eta.agent.voice.WAKE"
    }
}
