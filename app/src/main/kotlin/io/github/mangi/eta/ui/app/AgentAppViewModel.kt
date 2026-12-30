package io.github.mangi.eta.ui.app

import android.app.Application
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Activity borrows process-owned Agent and general terminal state.
 *
 * 初始会话区分两类场景（移植上游 c2c3a306）：
 * - 真冷启动（`SavedStateHandle` 无会话快照）：遵循用户的 [StartupConversationMode] 选项，
 *   默认恢复上次对话（YuNke 原行为）；
 * - 后台进程回收重建（系统带回 `SavedStateHandle`）：优先还原回收前的会话或空白新对话，
 *   避免中途丢现场。进程未死时状态由 [AgentSessionHost] 持有，策略不重复生效。
 */
internal class AgentAppViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : AndroidViewModel(application) {
    val state = AgentSessionHost.get(
        application,
        resolveStartupConversationSelection(
            savedSession = savedStateHandle.get<Bundle>(KEY_SESSION_STATE),
            // 回收重建不依赖设置值，避免无谓阻塞主线程读 DataStore。
            startupMode = if (savedStateHandle.get<Bundle>(KEY_SESSION_STATE) == null) {
                resolveStartupConversationMode()
            } else {
                StartupConversationMode.RESUME_LAST
            },
        ),
    ).state
    private val terminalHost = TerminalSessionHost.get(application)
    val terminalStore = terminalHost.terminal
    val consoleStore = terminalHost.console

    init {
        savedStateHandle.setSavedStateProvider(KEY_SESSION_STATE) {
            Bundle().apply {
                putString(
                    KEY_SELECTED_CONVERSATION_ID,
                    state.conversationPaneState.selectedConversationId,
                )
            }
        }
    }

    companion object {
        internal const val KEY_SESSION_STATE = "eta_conversation_session_state"
        internal const val KEY_SELECTED_CONVERSATION_ID = "selected_conversation_id"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = checkNotNull(this[APPLICATION_KEY])
                AgentAppViewModel(
                    application = application,
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}

private fun resolveStartupConversationMode(): StartupConversationMode =
    // 读取失败时回退 YuNke 原冷启动行为（恢复上次），不因设置存储异常挡住进入应用。
    runCatching {
        runBlocking(Dispatchers.IO) { RuntimeConfigRepository.startupConversationMode() }
    }.getOrDefault(StartupConversationMode.RESUME_LAST)

internal fun resolveStartupConversationSelection(
    savedSession: Bundle?,
    startupMode: StartupConversationMode,
): AgentConversationStore.InitialSelection {
    if (savedSession != null) {
        val restoredId = savedSession
            .getString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID)
            ?.takeIf(String::isNotBlank)
        return if (restoredId != null) {
            AgentConversationStore.InitialSelection.Specific(restoredId)
        } else {
            AgentConversationStore.InitialSelection.Blank
        }
    }
    return when (startupMode) {
        StartupConversationMode.NEW_CONVERSATION -> AgentConversationStore.InitialSelection.Blank
        StartupConversationMode.RESUME_LAST -> AgentConversationStore.InitialSelection.Persisted
    }
}
