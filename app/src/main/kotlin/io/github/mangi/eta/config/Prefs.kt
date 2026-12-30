package io.github.mangi.eta.config

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.XposedService
import io.github.mangi.eta.agent.device.AgentTaskSurface
import io.github.mangi.eta.agent.model.AgentToolCatalog
import org.json.JSONArray

/**
 * 模块配置中枢。
 *
 * - Hook 进程（system_server / SystemUI / Google / 系统助手等）在模块加载时调用
 *   [attachRemote]，缓存框架提供的只读 [SharedPreferences]；之后所有拦截回调用 [isEnabled]
 *   读取当前进程持有的 remote preferences。
 * - Eta Runtime 自己消费的开关保存在 App 私有配置中，不依赖 Xposed Service。
 * - Hook 消费的开关通过 [remotePreferencesForUi] 写入 RemotePreferences；
 *   XposedService 未就绪时不提供本地假 fallback。
 *
 * 基于 libxposed API 102 的 [io.github.libxposed.api.XposedInterface.getRemotePreferences]
 * 与 service 102 的 [XposedService.getRemotePreferences]，两端共用同一 group。
 */
internal object Prefs {

    /** 远程配置组名，UI 写入与 Hook 读取必须一致。 */
    const val GROUP = "eta_prefs"

    private const val LOCAL_AGENT_GROUP = "eta_agent_preferences"

    /** 所有功能开关 key。默认值按功能风险独立定义。 */
    object Keys {
        const val POWER_KEY_ASSISTANT_TARGET = "power_key_assistant_target"
        // 兼容旧版布尔协议；新 UI 不再写入，缺少三态配置时 true 仍表示 Gemini。
        const val POWER_KEY_TAKEOVER = "power_key_takeover"
        const val ASSISTANT_AUTO_CONFIG = "assistant_auto_config"
        const val HOTWORD_SELF_HEAL = "hotword_self_heal"
        const val GESTURE_BAR_CIRCLE_TO_SEARCH = "gesture_bar_circle_to_search"
        const val DOUBLE_FINGER_CIRCLE_TO_SEARCH = "double_finger_circle_to_search"
        const val LOCKSCREEN_VOICE_COMMAND = "lockscreen_voice_command"
        const val SCREEN_ON_VOICE_COMMAND = "screen_on_voice_command"
        const val AGENT_CUSTOM_MODEL = "agent_custom_model"
        const val AGENT_REQUIRE_PREFIX = "agent_require_prefix"
        const val AGENT_DISABLED_TOOLS_JSON = "agent_disabled_tools_json"
        const val AGENT_TERMINAL_TOOLS = "agent_terminal_tools"
        const val AGENT_BROWSER_TOOLS = "agent_browser_tools"
        const val AGENT_DEVICE_DIRECT_TOOLS = "agent_device_direct_tools"
        const val AGENT_DEVICE_SENSITIVE_READ_TOOLS = "agent_device_sensitive_read_tools"
        const val AGENT_DEVICE_SENSITIVE_ACTION_TOOLS = "agent_device_sensitive_action_tools"
        const val AGENT_THINKING_ENABLED = "agent_thinking_enabled"
        const val AGENT_RUNTIME_CONFIG_JSON = "agent_runtime_config_json"
        const val AGENT_AUTO_COMPRESS_ENABLED = "agent_auto_compress_enabled"
        /** 子代理轮询退避门禁；默认关闭，需在子代理设置页显式开启。 */
        const val SUBAGENT_POLL_GUARD = "agent_subagent_poll_guard"
        /** Mind 主动记忆总开关；默认关闭，开启后记忆卷才会被模型读写。 */
        const val AGENT_MIND_ENABLED = "agent_mind_enabled"
        /** Mind 后台脉搏子开关；默认关闭，总开关关时一律不跑。 */
        const val AGENT_MIND_PULSE_ENABLED = "agent_mind_pulse_enabled"
        /** Mind 脉搏日预算（输入 token）；默认 40000，设置页可调。 */
        const val AGENT_MIND_PULSE_DAILY_BUDGET = "agent_mind_pulse_daily_budget"
        /** Mind 日历源开关（阶段 2b）；默认关，首次开启明示确认后才采集。 */
        const val AGENT_MIND_CALENDAR_SOURCE = "agent_mind_calendar_source"
        const val AGENT_MIND_CALENDAR_SOURCE_ACK = "agent_mind_calendar_source_ack"
        /** Mind 通知源开关（阶段 2b）；默认关，首次开启明示确认后才采集。 */
        const val AGENT_MIND_NOTIFICATION_SOURCE = "agent_mind_notification_source"
        const val AGENT_MIND_NOTIFICATION_SOURCE_ACK = "agent_mind_notification_source_ack"
        /** Mind 通知排除包名名单（换行分隔）；未设置时用预置金融类名单。 */
        const val AGENT_MIND_NOTIFICATION_EXCLUDED = "agent_mind_notification_excluded"
        /** Mind 深研开关（阶段 3）；默认关，首次开启明示确认后才运行。 */
        const val AGENT_MIND_DEEP_RESEARCH = "agent_mind_deep_research"
        const val AGENT_MIND_DEEP_RESEARCH_ACK = "agent_mind_deep_research_ack"
        /** Mind 主动推送开关（阶段 3）；默认关，首次开启明示确认后才推送。 */
        const val AGENT_MIND_PROACTIVE_PUSH = "agent_mind_proactive_push"
        const val AGENT_MIND_PROACTIVE_PUSH_ACK = "agent_mind_proactive_push_ack"
        /** 模型请求重试次数；仅支持 0/3/5/8，默认 3。 */
        const val MODEL_RETRY_COUNT = "model_retry_count"
        /** 模型请求重试退避是否叠加 ±20% 抖动；默认开启。 */
        const val MODEL_RETRY_JITTER = "model_retry_jitter"
        const val AGENT_COMPRESS_MODEL_PROVIDER_ID = "agent_compress_model_provider_id"
        const val AGENT_COMPRESS_MODEL_ID = "agent_compress_model_id"
        const val AGENT_COMPRESS_CUSTOM_MODEL_ENABLED = "agent_compress_custom_model_enabled"
        const val AGENT_MANUAL_COMPRESS_MODEL_PROVIDER_ID = "agent_manual_compress_model_provider_id"
        const val AGENT_MANUAL_COMPRESS_MODEL_ID = "agent_manual_compress_model_id"
        const val AGENT_COMPRESS_ENDPOINT_MODE = "agent_compress_endpoint_mode"
        const val AGENT_MANUAL_COMPRESS_ENDPOINT_MODE = "agent_manual_compress_endpoint_mode"
        const val AGENT_TTS_MODE = "agent_tts_mode"
        const val AGENT_TTS_MODEL_PROVIDER_ID = "agent_tts_model_provider_id"
        const val AGENT_TTS_MODEL_ID = "agent_tts_model_id"
        const val AGENT_TTS_VOICE = "agent_tts_voice"
        const val AGENT_VOICE_CONVERSATION_MODE = "agent_voice_conversation_mode"
        const val AGENT_VOICE_CONVERSATION_PROVIDER_ID = "agent_voice_conversation_provider_id"
        const val AGENT_VOICE_CONVERSATION_MODEL_ID = "agent_voice_conversation_model_id"
        const val AGENT_VOICE_CONVERSATION_VOICE = "agent_voice_conversation_voice"
        const val AGENT_VOICE_LAST_ENTRY = "agent_voice_last_entry"
        const val AGENT_VOICE_DOUBAO_PROVIDER_ID = "agent_voice_doubao_provider_id"
        const val AGENT_VOICE_DOUBAO_VOICE = "agent_voice_doubao_voice"
        const val AGENT_VOICE_DOUBAO_INSTRUCTIONS = "agent_voice_doubao_instructions"
        const val HAPTIC_TOUCH_FEEDBACK = "haptic_touch_feedback"
        const val HAPTIC_MESSAGE_GENERATION = "haptic_message_generation"
        const val HAPTIC_BACKGROUND = "haptic_background"
        const val HAPTIC_BACKGROUND_REASONING = "haptic_background_reasoning"
        const val HAPTIC_INTENSITY = "haptic_intensity"

        /** 全部布尔开关及其默认值。 */
        val BOOLEAN_DEFAULTS: Map<String, Boolean> = mapOf(
            POWER_KEY_TAKEOVER to false,
            ASSISTANT_AUTO_CONFIG to false,
            HOTWORD_SELF_HEAL to false,
            GESTURE_BAR_CIRCLE_TO_SEARCH to true,
            DOUBLE_FINGER_CIRCLE_TO_SEARCH to false,
            LOCKSCREEN_VOICE_COMMAND to false,
            SCREEN_ON_VOICE_COMMAND to false,
            AGENT_CUSTOM_MODEL to true,
            AGENT_REQUIRE_PREFIX to false,
            AGENT_TERMINAL_TOOLS to true,
            AGENT_BROWSER_TOOLS to true,
            AGENT_DEVICE_DIRECT_TOOLS to true,
            AGENT_DEVICE_SENSITIVE_READ_TOOLS to true,
            AGENT_DEVICE_SENSITIVE_ACTION_TOOLS to true,
            AGENT_THINKING_ENABLED to true,
            AGENT_AUTO_COMPRESS_ENABLED to false,
            SUBAGENT_POLL_GUARD to false,
            AGENT_MIND_ENABLED to false,
            AGENT_MIND_PULSE_ENABLED to false,
            AGENT_MIND_CALENDAR_SOURCE to false,
            AGENT_MIND_CALENDAR_SOURCE_ACK to false,
            AGENT_MIND_NOTIFICATION_SOURCE to false,
            AGENT_MIND_NOTIFICATION_SOURCE_ACK to false,
            AGENT_MIND_DEEP_RESEARCH to false,
            AGENT_MIND_DEEP_RESEARCH_ACK to false,
            AGENT_MIND_PROACTIVE_PUSH to false,
            AGENT_MIND_PROACTIVE_PUSH_ACK to false,
            MODEL_RETRY_JITTER to false,
            AGENT_COMPRESS_CUSTOM_MODEL_ENABLED to false,
            HAPTIC_TOUCH_FEEDBACK to true,
            HAPTIC_MESSAGE_GENERATION to true,
            HAPTIC_BACKGROUND to true,
            HAPTIC_BACKGROUND_REASONING to true,
        )

        /** 由 Eta Runtime 最终裁决、不要求 Xposed 框架在线的开关。 */
        val LOCAL_AGENT_KEYS: Set<String> = setOf(
            AGENT_TERMINAL_TOOLS,
            AGENT_BROWSER_TOOLS,
            AGENT_DEVICE_DIRECT_TOOLS,
            AGENT_DEVICE_SENSITIVE_READ_TOOLS,
            AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
            AGENT_THINKING_ENABLED,
            AGENT_AUTO_COMPRESS_ENABLED,
            SUBAGENT_POLL_GUARD,
            AGENT_MIND_ENABLED,
            AGENT_MIND_PULSE_ENABLED,
            AGENT_MIND_CALENDAR_SOURCE,
            AGENT_MIND_CALENDAR_SOURCE_ACK,
            AGENT_MIND_NOTIFICATION_SOURCE,
            AGENT_MIND_NOTIFICATION_SOURCE_ACK,
            AGENT_MIND_DEEP_RESEARCH,
            AGENT_MIND_DEEP_RESEARCH_ACK,
            AGENT_MIND_PROACTIVE_PUSH,
            AGENT_MIND_PROACTIVE_PUSH_ACK,
            MODEL_RETRY_JITTER,
            AGENT_COMPRESS_CUSTOM_MODEL_ENABLED,
            HAPTIC_TOUCH_FEEDBACK,
            HAPTIC_MESSAGE_GENERATION,
            HAPTIC_BACKGROUND,
            HAPTIC_BACKGROUND_REASONING,
        )
    }

    /** Hook 进程缓存的只读 remote preferences，由 ModuleMain 在 onModuleLoaded 注入。 */
    @Volatile
    private var remote: SharedPreferences? = null

    @Volatile
    private var localAgent: SharedPreferences? = null

    /** 读取 Agent 本地 Int 配置。 */
    fun getInt(key: String, default: Int): Int {
        return localAgent?.getInt(key, default) ?: default
    }

    /** 读取字符串配置。本地 Agent 配置优先，避免和只读 remote 重载抢同一参数。 */
    fun getString(key: String, default: String = ""): String {
        localAgent?.let { prefs ->
            if (prefs.contains(key)) return prefs.getString(key, default) ?: default
        }
        return remote?.getString(key, default) ?: default
    }

    /** 写入 Agent 本地 Int 配置。 */
    fun putInt(key: String, value: Int) {
        localAgent?.edit()?.putInt(key, value)?.apply()
    }

    /** 写入 Agent 本地 String 配置。 */
    fun putString(key: String, value: String) {
        localAgent?.edit()?.putString(key, value)?.apply()
    }

    /** 写入 Agent 本地 Boolean 配置。 */
    fun putBoolean(key: String, value: Boolean) {
        localAgent?.edit()?.putBoolean(key, value)?.apply()
    }

    /** App 进程调用：初始化不依赖 Xposed Service 的 Agent 配置。 */
    fun initLocal(context: Context) {
        if (localAgent == null) {
            synchronized(this) {
                if (localAgent == null) {
                    localAgent = context.applicationContext.getSharedPreferences(
                        LOCAL_AGENT_GROUP,
                        Context.MODE_PRIVATE,
                    )
                }
            }
        }
        // 一次性迁移必须在任何 Agent 偏好读取之前完成；固定标记保证只跑一次。
        localAgent?.let(::migrateLegacyGroupSwitchesIfNeeded)
        AgentTaskSurface.migrateAskToForegroundOnce()
    }

    /** Hook 进程调用：缓存框架提供的只读 SharedPreferences。 */
    fun attachRemote(prefs: SharedPreferences?) {
        remote = prefs
    }

    /** Hook 进程监听框架下发的配置变化；listener 必须由调用方在进程生命周期内强引用。 */
    fun registerRemoteListener(listener: SharedPreferences.OnSharedPreferenceChangeListener): Boolean {
        val preferences = remote ?: return false
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return true
    }

    /**
     * 读取布尔开关。remote 不可用（框架未注入或调用失败）时回退各功能自己的默认值；
     * 默认值与设置页展示保持一致。
     */
    fun isEnabled(key: String): Boolean {
        val default = Keys.BOOLEAN_DEFAULTS[key] ?: true
        val preferences = if (key in Keys.LOCAL_AGENT_KEYS) localAgent ?: remote else remote
        return preferences?.getBoolean(key, default) ?: default
    }

    /** Mind 主动记忆总开关，默认关；读取异常时 fail-closed。 */
    fun isMindEnabled(): Boolean =
        runCatching { isEnabled(Keys.AGENT_MIND_ENABLED) }.getOrDefault(false)

    /** Mind 后台脉搏子开关；总开关关或读取异常时 fail-closed。 */
    fun isMindPulseEnabled(): Boolean =
        isMindEnabled() &&
            runCatching { isEnabled(Keys.AGENT_MIND_PULSE_ENABLED) }.getOrDefault(false)

    /** 源级开关：脉搏开 + 首次明示已确认 + 源开关开，三者缺一不采集。 */
    private fun mindSourceEnabled(switchKey: String, ackKey: String): Boolean =
        isMindPulseEnabled() &&
            runCatching { isEnabled(ackKey) }.getOrDefault(false) &&
            runCatching { isEnabled(switchKey) }.getOrDefault(false)

    fun isMindCalendarSourceEnabled(): Boolean = mindSourceEnabled(
        Keys.AGENT_MIND_CALENDAR_SOURCE, Keys.AGENT_MIND_CALENDAR_SOURCE_ACK,
    )

    fun isMindNotificationSourceEnabled(): Boolean = mindSourceEnabled(
        Keys.AGENT_MIND_NOTIFICATION_SOURCE, Keys.AGENT_MIND_NOTIFICATION_SOURCE_ACK,
    )

    fun isMindDeepResearchEnabled(): Boolean = mindSourceEnabled(
        Keys.AGENT_MIND_DEEP_RESEARCH, Keys.AGENT_MIND_DEEP_RESEARCH_ACK,
    )

    fun isMindProactivePushEnabled(): Boolean = mindSourceEnabled(
        Keys.AGENT_MIND_PROACTIVE_PUSH, Keys.AGENT_MIND_PROACTIVE_PUSH_ACK,
    )

    /** 通知排除名单：未设置时返回预置（含金融类），设置后以用户名单为准。 */
    fun mindNotificationExcludedPackages(): Set<String> =
        io.github.mangi.eta.data.mind.MindSourceCollector
            .parseExcludedPackages(getString(Keys.AGENT_MIND_NOTIFICATION_EXCLUDED))

    /** Mind 脉搏日预算（输入 token），钳制在 1 万到 100 万之间。 */
    fun mindPulseDailyBudget(): Int =
        runCatching { getInt(Keys.AGENT_MIND_PULSE_DAILY_BUDGET, 40_000) }
            .getOrDefault(40_000)
            .coerceIn(10_000, 1_000_000)


    fun powerAssistantTarget(): PowerAssistantTarget = powerAssistantTarget(remote)

    fun powerAssistantTarget(preferences: SharedPreferences?): PowerAssistantTarget {
        val persistedValue = runCatching {
            preferences?.getString(Keys.POWER_KEY_ASSISTANT_TARGET, null)
        }.getOrNull()
        val legacyDefault = Keys.BOOLEAN_DEFAULTS.getValue(Keys.POWER_KEY_TAKEOVER)
        val legacyTakeover = runCatching {
            preferences?.getBoolean(Keys.POWER_KEY_TAKEOVER, legacyDefault)
        }.getOrNull() ?: legacyDefault
        return PowerAssistantTarget.resolve(persistedValue, legacyTakeover)
    }

    /**
     * UI 进程获取可写的 RemotePreferences。
     *
     * [XposedService.getRemotePreferences] 的 commit 会同步等待 binder 提交到 LSPosed
     * 数据库，失败返回 false；service 未就绪时返回 null，让 UI 保持不可写。
     */
    fun remotePreferencesForUi(service: XposedService?): SharedPreferences? =
        runCatching { service?.getRemotePreferences(GROUP) }.getOrNull()

    /** Eta 设置页与 Runtime 使用的本地 Agent 配置，不依赖 LSPosed。 */
    fun localAgentPreferences(): SharedPreferences? = localAgent

    fun exportAgentPreferences(): Map<String, String> {
        val prefs = localAgent ?: return emptyMap()
        return prefs.all.mapNotNull { (key, value) ->
            when (value) {
                is Boolean -> key to "b:$value"
                is Int -> key to "i:$value"
                is Long -> key to "l:$value"
                is Float -> key to "f:$value"
                is String -> key to "s:$value"
                else -> null
            }
        }.toMap()
    }

    fun restoreAgentPreferences(values: Map<String, String>) {
        val prefs = requireNotNull(localAgent) { "Agent preferences 未初始化" }
        val editor = prefs.edit().clear()
        values.forEach { (key, encoded) ->
            if (key.isBlank() || encoded.length < 2 || encoded[1] != ':') return@forEach
            val payload = encoded.substring(2)
            when (encoded[0]) {
                'b' -> editor.putBoolean(key, payload.toBooleanStrictOrNull() ?: return@forEach)
                'i' -> editor.putInt(key, payload.toIntOrNull() ?: return@forEach)
                'l' -> editor.putLong(key, payload.toLongOrNull() ?: return@forEach)
                'f' -> editor.putFloat(key, payload.toFloatOrNull() ?: return@forEach)
                's' -> editor.putString(key, payload)
            }
        }
        check(editor.commit()) { "Agent preferences 恢复未落盘" }
        // 恢复会清空并重写全部本地标量，可能抹掉刚写的一次性标记。
        // 落盘后重新套用迁移：带标记的备份（迁移后导出）原样保留用户选择，
        // 无标记的旧备份若存过 ASK 则补做一次迁移。
        localAgent?.let(::migrateLegacyGroupSwitchesIfNeeded)
        AgentTaskSurface.migrateAskToForegroundOnce()
    }

    /** 关闭时压缩用当前对话模型；已选过自定义模型的旧配置视为开启。 */
    fun isCustomCompressModelEnabled(preferences: SharedPreferences? = localAgent): Boolean {
        val prefs = preferences ?: return false
        if (prefs.contains(Keys.AGENT_COMPRESS_CUSTOM_MODEL_ENABLED)) {
            return prefs.getBoolean(Keys.AGENT_COMPRESS_CUSTOM_MODEL_ENABLED, false)
        }
        return !prefs.getString(Keys.AGENT_COMPRESS_MODEL_PROVIDER_ID, null).isNullOrBlank() &&
            !prefs.getString(Keys.AGENT_COMPRESS_MODEL_ID, null).isNullOrBlank()
    }

    /**
     * 首次升级优先把已有 RemotePreferences 值迁入本地；之后本地值是事实源，并在框架
     * 可用时回写远端，让仍在目标进程中组装请求的 Hook 入口拿到一致的初始配置。
     */
    private val agentPreferenceReconciler = AgentPreferenceReconciler(
        Keys.LOCAL_AGENT_KEYS.associateWith(Keys.BOOLEAN_DEFAULTS::getValue),
    )

    fun reconcileAgentPreferences(service: XposedService?) {
        val local = localAgent ?: return
        val remotePreferences = remotePreferencesForUi(service) ?: return
        agentPreferenceReconciler.reconcile(requireNotNull(service), local, remotePreferences)
        migrateLegacyGroupSwitchesIfNeeded(local)
    }

    /** 将运行时工具名映射为工具列表中的主开关标识，确保同一能力的不同动作变体受同一开关约束。 */
    fun canonicalToolSwitchId(toolName: String): String = when (toolName) {
        "tap" -> "tap_area"
        "long_press_element" -> "long_press"
        "scroll_element" -> "scroll"
        "input_text", "replace_text", "clear_text", "paste_text" -> "type_text"
        "wait", "wait_for_package" -> "wait_for_text"
        "browser_read", "browser_interact", "browser_screenshot" -> "browser_use"
        "search_coloros_notes" -> "search_notes"
        "search_coloros_memories" -> "search_system_memories"
        else -> toolName
    }

    fun disabledTools(preferences: SharedPreferences? = localAgent ?: remote): Set<String> {
        val raw = runCatching {
            preferences?.getString(Keys.AGENT_DISABLED_TOOLS_JSON, null)
        }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet(array.length()) {
                for (index in 0 until array.length()) {
                    val item = array.optString(index).trim()
                    if (item.isNotEmpty()) add(canonicalToolSwitchId(item))
                }
            }
        }.getOrDefault(emptySet())
    }

    fun isToolEnabledInSet(toolName: String, disabled: Set<String>): Boolean {
        if (disabled.isEmpty()) return true
        val canonical = canonicalToolSwitchId(toolName)
        return toolName !in disabled && canonical !in disabled
    }

    fun isToolEnabled(
        toolName: String,
        preferences: SharedPreferences? = localAgent ?: remote,
    ): Boolean = isToolEnabledInSet(toolName, disabledTools(preferences))

    fun setToolEnabled(
        toolName: String,
        enabled: Boolean,
        service: XposedService? = null,
    ): Boolean = setToolsEnabled(listOf(toolName), enabled, service)

    @Synchronized
    fun setToolsEnabled(
        toolNames: Collection<String>,
        enabled: Boolean,
        service: XposedService? = null,
    ): Boolean {
        val local = localAgent ?: return false
        migrateLegacyGroupSwitchesIfNeeded(local)
        val updated = disabledTools(local).toMutableSet()
        toolNames.forEach { rawName ->
            val canonical = canonicalToolSwitchId(rawName)
            if (enabled) {
                updated -= rawName
                updated -= canonical
            } else {
                updated += canonical
            }
        }
        val encoded = JSONArray(updated.sorted()).toString()
        val editor = local.edit().putString(Keys.AGENT_DISABLED_TOOLS_JSON, encoded)
        LEGACY_TOOL_GROUP_KEYS.forEach { key ->
            if (local.contains(key) && !local.getBoolean(key, true)) {
                editor.putBoolean(key, true)
            }
        }
        val committed = runCatching { editor.commit() }.getOrDefault(false)
        if (committed && service != null) {
            reconcileAgentPreferences(service)
        }
        return committed
    }

    internal fun migrateLegacyGroupSwitchesIfNeeded(local: SharedPreferences) {
        if (local.contains(Keys.AGENT_DISABLED_TOOLS_JSON)) return
        val disabledLegacyGroups = LEGACY_TOOL_GROUP_KEYS.filter { key ->
            local.contains(key) && !local.getBoolean(key, true)
        }
        if (disabledLegacyGroups.isEmpty()) return
        val migratedDisabled = disabledLegacyGroups.flatMap { AgentToolCatalog.legacyGroupToolNames(it) }.toSet()
        val editor = local.edit()
            .putString(Keys.AGENT_DISABLED_TOOLS_JSON, JSONArray(migratedDisabled.sorted()).toString())
        disabledLegacyGroups.forEach { key -> editor.putBoolean(key, true) }
        runCatching { editor.commit() }
    }

    private val LEGACY_TOOL_GROUP_KEYS = listOf(
        Keys.AGENT_TERMINAL_TOOLS,
        Keys.AGENT_BROWSER_TOOLS,
        Keys.AGENT_DEVICE_DIRECT_TOOLS,
        Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS,
        Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
    )
}
