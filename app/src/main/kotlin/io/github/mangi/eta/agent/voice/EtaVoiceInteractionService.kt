package io.github.mangi.eta.agent.voice

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession

class EtaVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        activeService = this
        if (Build.VERSION.SDK_INT >= 37) {
            setInvocationEffectEnabled(true)
        }
    }

    override fun onShutdown() {
        if (activeService === this) activeService = null
        super.onShutdown()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        startActivity(
            Intent(this, EtaVoiceAssistActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun showEtaSession() {
        showSession(Bundle(), VoiceInteractionSession.SHOW_WITH_ASSIST)
    }

    companion object {
        @Volatile
        private var activeService: EtaVoiceInteractionService? = null

        internal fun requestSession(): Boolean {
            val service = activeService ?: return false
            service.showEtaSession()
            return true
        }
    }
}

class EtaVoiceAssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 外部显式带 ENTRY_MODE（voice / input）时直接落到浮窗对应入口态；
        // 不带参数时保持原有语义：走系统语音交互 session。
        val entryMode = EtaAssistantOverlayService.normalizeEntryMode(
            intent?.getStringExtra(EtaAssistantOverlayService.EXTRA_ENTRY_MODE),
        )
        if (entryMode != null) {
            EtaAssistantOverlayService.requestWake(
                context = this,
                entryMode = entryMode,
                softInput = intent?.getBooleanExtra(EtaAssistantOverlayService.EXTRA_SOFT_INPUT, false) == true,
                conversationKey = intent?.getStringExtra(EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY),
            )
        } else {
            EtaVoiceInteractionService.requestSession()
        }
        finish()
    }
}
