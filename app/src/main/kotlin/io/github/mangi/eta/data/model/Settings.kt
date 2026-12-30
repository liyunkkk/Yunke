package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

/** 冷启动进入应用主界面时的初始会话策略（移植上游 c2c3a306）。 */
@Serializable
enum class StartupConversationMode(val persistedValue: String) {
    /** 每次冷启动进入空白新对话。 */
    NEW_CONVERSATION("new_conversation"),

    /** 恢复上次退出前的对话状态（包括退出前主动新建的空白对话）。 */
    RESUME_LAST("resume_last"),
    ;

    companion object {
        // YuNke 现有冷启动即恢复上次对话，未设置/未知值保持该行为，不改变老用户习惯。
        fun fromPersistedValue(value: String?): StartupConversationMode =
            entries.firstOrNull { it.persistedValue == value } ?: RESUME_LAST
    }
}

@Serializable
data class Settings(
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null,
    val selectedTranslationProviderId: String? = null,
    val selectedTranslationModelId: String? = null,
    val memoryEnabled: Boolean = true,
    val startupConversationMode: StartupConversationMode = StartupConversationMode.RESUME_LAST,
    val fileLoggingEnabled: Boolean = true,
    /** 浮窗胶囊三态（拖拽/磁吸/贴边半隐）；关闭后退回顶部固定胶囊。 */
    val overlayDockEnabled: Boolean = true,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val errorReconnectPolicy: ErrorReconnectPolicy = ErrorReconnectPolicy.DEFAULT,
)
