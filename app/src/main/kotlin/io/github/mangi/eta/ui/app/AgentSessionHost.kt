package io.github.mangi.eta.ui.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Retains client-side run ownership across Activity destruction, not process death.
 * Runtime/Execution Service cancellation and foreground leases remain unchanged.
 */
internal class AgentSessionHost private constructor(
    application: Application,
    initialSelection: AgentConversationStore.InitialSelection,
) {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val state = AgentAppState(
        context = application.applicationContext,
        scope = scope,
        initialSelection = initialSelection,
    )

    companion object {
        @Volatile private var instance: AgentSessionHost? = null

        // initialSelection 只在进程内首次创建状态时生效；Activity 重建复用同一状态，
        // 不会因冷启动策略把进行中的对话切走。
        fun get(
            application: Application,
            initialSelection: AgentConversationStore.InitialSelection =
                AgentConversationStore.InitialSelection.Persisted,
        ): AgentSessionHost = instance ?: synchronized(this) {
            instance ?: AgentSessionHost(application, initialSelection).also { instance = it }
        }

        internal fun resetForTests() = synchronized(this) {
            instance?.scope?.cancel()
            instance = null
        }
    }
}
