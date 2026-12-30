package io.github.mangi.eta.agent.voice

import android.app.Service
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.media.AgentChatImageCache
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.media.AgentVideoCodec
import io.github.mangi.eta.agent.model.AgentCompactionArchive
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.question.AgentQuestionAnswer
import io.github.mangi.eta.agent.question.AgentQuestionCodec
import io.github.mangi.eta.agent.question.AgentQuestionStatus
import io.github.mangi.eta.ui.model.AgentQuestionMessageUi
import io.github.mangi.eta.ui.app.AgentQuestionProjection
import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.delegation.ConversationSubAgentPreferences
import io.github.mangi.eta.agent.delegation.SubAgentConfigKey
import io.github.mangi.eta.ui.components.ConversationSubAgentEditor
import io.github.mangi.eta.ui.components.LocalConversationSubAgentEditor
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentNotificationTrampolineActivity
import io.github.mangi.eta.agent.runtime.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.AgentConversationStore
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.AssistantRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.app.AgentRunMessageProjector
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.app.AgentConversationRevisionReducer
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentChatUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.durationMsAt
import io.github.mangi.eta.ui.model.fullImageSourceAt
import io.github.mangi.eta.ui.model.isVideoAt
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.content.ContentResolver
import android.net.Uri
import io.github.mangi.eta.agent.device.AgentFileReferenceGateway
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/**
 * Eta 数字助理的用户界面窗口。
 *
 * 系统助理会话只负责承接电源键入口；这里固定使用全屏 TYPE_APPLICATION_OVERLAY，
 * 让输入法、动画和厂商助手式浮窗拥有同一个窗口生命周期。
 */
internal class EtaAssistantOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancellationExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "EtaAssistantRuntimeCancel")
    }
    private val runtimeClient = AgentRuntimeClient(this, AndroidAgentLogger)
    // 12441a82：浮窗是 Service Context，默认 UriHandler 启动 Activity 不带
    // FLAG_ACTIVITY_NEW_TASK 会崩溃；覆写为仅放行 http/https 并跳转后收起浮窗。
    private val overlayUriHandler = AssistantOverlayUriHandler(
        startActivity = ::startActivity,
        onOpened = ::dismissAndStop,
        onFailed = { throwable ->
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_open_uri_failed") {
                "Eta assistant overlay openUri failed: type=${throwable.javaClass.simpleName}"
            }
            Toast.makeText(this, getString(R.string.chat_sources_open_failed), Toast.LENGTH_SHORT).show()
        },
    )
    private val runMessageProjector = AgentRunMessageProjector()
    private var conversationHistory = emptyList<AgentModelClient.ConversationMessage>()
    private var currentConversationId: String? = null
    // Q2-A：会话键必须跟随当前会话 ID，不能每次随机，
    // 否则浮窗每轮都生成新的 assistant-xxx 会话，与主界面无法统一。
    private val conversationKey: String
        get() = "eta_assistant_${currentConversationId ?: "transient"}"

    private var windowManager: WindowManager? = null
    // 前台化状态：外部自动化在 App 处于后台时只能经 startForegroundService 拉起，
    // 因此服务必须在 onCreate / onStartCommand 里同步完成一次 startForeground。
    private var foregroundActive = false
    private var foregroundRejected = false
    private var windowView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var detachingWindowView: View? = null
    private val windowDetachCallbacks = mutableListOf<(Boolean) -> Unit>()
    private var backInvokedDispatcher: OnBackInvokedDispatcher? = null
    private var backInvokedCallback: OnBackInvokedCallback? = null
    private var runJob: Job? = null
    private var entryCaptureJob: Job? = null
    private var activeRunId: String? = null
    private var entryGeneration = 0L
    private var presentedEntryGeneration = -1L
    @Volatile
    private var entryShownUptimeMs = 0L
    private var screenContextAttachment: EtaScreenContextAttachment? = null
    private var hiddenForForegroundOperation = false
    private var isPausedForPicker = false
    private var handoffInProgress = false
    private var handoffExitRequested by mutableStateOf(false)
    private var inputText by mutableStateOf("")
    private var inputFocusRequestKey by mutableIntStateOf(-1)
    // 浮窗语音态标志：不能用 messages.isEmpty() 判定（我方唤出会异步载入上次会话）。
    // 外部（ShortX 等）通过 EXTRA_ENTRY_MODE 指定本次唤起的入口态；null 表示沿用默认语义。
    private var pendingEntryMode: String? = null
    // 软切换：本次唤出后落到输入态，但不改变默认语义（重新唤出仍是语音态）。
    private var pendingSoftInput = false
    private var entryInVoiceMode by mutableStateOf(false)
    private var voiceNotice by mutableStateOf<String?>(null)
    private var uiState by mutableStateOf(EtaVoiceUiState())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        activeService = this
        // 必须尽早前台化：外部自动化在 App 处于后台时通过 startForegroundService 拉起本服务，
        // 系统要求 5 秒内出现通知，否则抛 ForegroundServiceDidNotStartInTimeException 并杀进程。
        ensureForeground()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        // 每次唤起都刷新：带参数则按参数进态，不带参数置 null 走默认语义。
        // ENTRY_MODE 只接受 voice / input 两个白名单值，其余一律按"未指定"处理。
        pendingEntryMode = normalizeEntryMode(intent?.getStringExtra(EXTRA_ENTRY_MODE))
        pendingSoftInput = intent?.getBooleanExtra(EXTRA_SOFT_INPUT, false) == true
        when (intent?.action) {
            ACTION_SHOW -> showEntry()
            ACTION_HANDOFF_READY -> finishHandoff()
            else -> showEntry()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        entryGeneration++
        entryShownUptimeMs = 0L
        entryCaptureJob?.cancel()
        entryCaptureJob = null
        screenContextAttachment = null
        cancelCurrentRun()
        removeWindow()
        scope.cancel()
        cancellationExecutor.shutdown()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun showEntry() {
        observeRuntimeSelection()
        if (!Settings.canDrawOverlays(this)) {
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_permission_missing") {
                "Eta assistant overlay permission is missing"
            }
            stopSelf()
            return
        }
        // 外部显式指定的入口态（ENTRY_MODE / SOFT_INPUT）每次唤起都必须生效：
        // 面板已经挂在屏幕上时（刚唤起的合并窗、或任务仍在后台跑）只做原位软切换，
        // 既不能把这次的 mode 静默丢弃，也不能留在字段里污染下一次无关的唤起。
        if ((pendingEntryMode != null || pendingSoftInput) &&
            applyExplicitEntryMode(pendingEntryMode, pendingSoftInput)
        ) {
            pendingEntryMode = null
            pendingSoftInput = false
            return
        }
        // 长按电源键的按下/松开或双路派发可能跨越 1s 去重窗后再次到达，
        // 浮窗仍处于刚唤起的初始空闲态时直接合并，避免重建窗口重播入场光效。
        if (isFreshVisibleEntry()) {
            pendingEntryMode = null
            pendingSoftInput = false
            return
        }
        if (activeRunId != null) {
            // 任务仍在后台执行：重新唤起浮窗只把窗口加回来，不取消任务、不重置会话状态，
            // 避免把运行中的界面状态覆盖成可输入。
            entryCaptureJob?.cancel()
            entryCaptureJob = null
            entryGeneration++
            if (windowView == null) {
                hiddenForForegroundOperation = false
                showWindow()
            }
            // 窗口刚补回来时同样要让显式入口态落地（例如运行中要求落到输入态）。
            if (windowView != null &&
                (pendingEntryMode != null || pendingSoftInput) &&
                applyExplicitEntryMode(pendingEntryMode, pendingSoftInput)
            ) {
                pendingEntryMode = null
                pendingSoftInput = false
            }
            return
        }
        cancelCurrentRun()
        entryCaptureJob?.cancel()
        removeWindow()
        val generation = ++entryGeneration
        presentedEntryGeneration = -1L
        screenContextAttachment = null
        inputText = ""
        // 语音态唤起 = 新对话；输入态唤起 = 沿用上次会话。
        // 判定与 presentEntry 的入口态 when 保持一致：有录音权限且非 input 强制时，本次会进入语音态。
        val entryHasAudioPermission =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val startFreshConversation =
            entryHasAudioPermission && pendingEntryMode != ENTRY_MODE_INPUT
        uiState = EtaVoiceUiState(
            messages = if (startFreshConversation) emptyList() else uiState.messages,
            conversationId = if (startFreshConversation) null else currentConversationId,
            conversationTitle = if (startFreshConversation) "" else uiState.conversationTitle,
            historyConversations = uiState.historyConversations,
            isHistoryMenuVisible = false,
            screenContext = EtaScreenContextUiState(
                phase = EtaScreenContextPhase.CAPTURING,
            ),
            modelPickerState = uiState.modelPickerState,
            reasoningEffort = uiState.reasoningEffort,
            availableReasoningEfforts = uiState.availableReasoningEfforts,
        )
        scope.launch {
            loadInitialConversation(startFresh = startFreshConversation)
        }
        hiddenForForegroundOperation = false
        handoffInProgress = false
        handoffExitRequested = false
        entryInVoiceMode = false
        voiceNotice = null
        val accessibility = AgentAccessibilityService.current()
        if (accessibility == null) {
            uiState = uiState.copy(
                screenContext = EtaScreenContextUiState(
                    phase = EtaScreenContextPhase.UNAVAILABLE,
                ),
            )
            presentEntry(generation)
            return
        }
        entryCaptureJob = scope.launch {
            val result = accessibility.captureScreenshotExcludingOverlays(
                onWindowsSubmitted = {
                    scope.launch(Dispatchers.Main.immediate) {
                        presentEntry(generation)
                    }
                },
            )
            val bitmap = result.bitmap
            val attachment = if (bitmap == null || result.criticalWindowMissing) {
                null
            } else {
                try {
                    runCatching {
                        val image = AgentImageCodec.fromScreenContextBitmap(
                            bitmap,
                            source = "screen_context",
                        )
                        val preview = AgentImageCodec.previewFromReference(
                            this@EtaAssistantOverlayService,
                            image,
                        ) ?: return@runCatching null
                        EtaScreenContextAttachment(
                            image = image,
                            previewDataUrl = preview.reference,
                        )
                    }.onFailure { throwable ->
                        AndroidAgentLogger.warn(
                            "Eta assistant entry screenshot encode failed: " +
                                "type=${throwable.javaClass.simpleName}"
                        )
                    }.getOrNull()
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
            withContext(Dispatchers.Main.immediate) {
                if (generation != entryGeneration) return@withContext
                entryCaptureJob = null
                screenContextAttachment = attachment
                uiState = uiState.copy(
                    screenContext = if (attachment == null) {
                        EtaScreenContextUiState(phase = EtaScreenContextPhase.UNAVAILABLE)
                    } else {
                        EtaScreenContextUiState(
                            phase = EtaScreenContextPhase.AVAILABLE,
                            previewDataUrl = attachment.previewDataUrl,
                        )
                    },
                )
                presentEntry(generation)
            }
        }
    }

    /**
     * 面板已在屏幕上时，把外部显式指定的入口态原位切换过去（不重建窗口、不取消在跑的任务）。
     *
     * @return true 表示本次唤起已经被这次软切换完全消费，调用方应停止后续重建流程。
     */
    private fun applyExplicitEntryMode(entryMode: String?, softInput: Boolean): Boolean {
        if (windowView == null) return false
        when (entryMode) {
            // 明确的 input：无条件落到输入态并弹键盘，不再看录音权限、不再被语音态吞掉。
            ENTRY_MODE_INPUT -> {
                voiceNotice = null
                entryInVoiceMode = false
                showKeyboard()
                return true
            }
            ENTRY_MODE_VOICE -> {
                val hasAudio =
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (hasAudio) {
                    entryInVoiceMode = true
                    voiceNotice = null
                    updateSoftInput(visible = false)
                } else {
                    voiceNotice = getString(R.string.voice_audio_permission)
                    entryInVoiceMode = false
                    showKeyboard()
                }
                return true
            }
        }
        if (softInput) {
            voiceNotice = null
            entryInVoiceMode = false
            showKeyboard()
            return true
        }
        return false
    }

    /**
     * 前台化本服务。App 处于后台时（外部自动化 / adb 唤起）系统只允许
     * `startForegroundService`，而它要求服务在 5 秒内出现通知，否则直接杀进程。
     * 这里用 IMPORTANCE_MIN 的静默常驻通知，不发声、不弹横幅、不使用户分心。
     */
    private fun ensureForeground() {
        if (foregroundActive || foregroundRejected) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null) ensureWakeChannel(this, manager)
        try {
            startForeground(
                WAKE_NOTIFICATION_ID,
                wakeNotification(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
            foregroundActive = true
        } catch (failure: RuntimeException) {
            // 缺少通知权限等情况不应让浮窗整体不可用，退化为普通后台服务继续工作。
            foregroundRejected = true
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_foreground_failed") {
                "Eta assistant overlay foreground failed: type=${failure.javaClass.simpleName}"
            }
        }
    }

    private fun presentEntry(generation: Long) {
        if (generation != entryGeneration || presentedEntryGeneration == generation) return
        presentedEntryGeneration = generation
        showWindow()
        if (windowView == null) {
            entryShownUptimeMs = 0L
            stopSelf()
            return
        }
        entryShownUptimeMs = SystemClock.uptimeMillis()
        // 照主仓库语义：有录音权限就直接进语音态（由面板内的 voiceMode 驱动开始录音），无权限才弹键盘。
        // 外部可用 EXTRA_ENTRY_MODE=voice/input 强制指定；voice 在无录音权限时仍退回提示 + 键盘。
        val requestedEntryMode = pendingEntryMode
        pendingEntryMode = null
        val requestedSoftInput = pendingSoftInput
        pendingSoftInput = false
        val hasAudioPermission =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        when {
            requestedEntryMode == ENTRY_MODE_INPUT -> {
                voiceNotice = null
                showKeyboard()
            }
            requestedEntryMode == ENTRY_MODE_VOICE && !hasAudioPermission -> {
                voiceNotice = getString(R.string.voice_audio_permission)
                showKeyboard()
            }
            requestedEntryMode == ENTRY_MODE_VOICE || hasAudioPermission -> {
                entryInVoiceMode = true
                voiceNotice = null
                updateSoftInput(visible = false)
            }
            else -> {
                voiceNotice = getString(R.string.voice_audio_permission)
                showKeyboard()
            }
        }
        // 从"输入态发起的任务"点通知回来时，按默认语义先进语音态，再软切到输入态：
        // 这样本次落在输入态，而重新唤出（胶囊等）依然是语音态，不会把语音态掐断。
        if (requestedSoftInput && entryInVoiceMode) {
            entryInVoiceMode = false
            showKeyboard()
        }
    }

    private fun isFreshVisibleEntry(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean =
        shouldCoalesceFreshEntry(
            hasWindow = windowView != null,
            isDetaching = detachingWindowView != null,
            isDismissing = false,
            hiddenForForegroundOperation = hiddenForForegroundOperation,
            handoffInProgress = handoffInProgress,
            handoffExitRequested = handoffExitRequested,
            hasActiveRun = activeRunId != null,
            hasMessages = uiState.messages.isNotEmpty(),
            entryShownUptimeMs = entryShownUptimeMs,
            nowUptimeMs = nowUptimeMs,
        )

    private fun showWindow() {
        if (windowView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val view = createComposeView {
            val appearance by AppearanceSettingsRepository.settingsFlow()
                .collectAsState(initial = AppearanceSettings())
            AgentAppTheme(
                appearance = appearance,
                applyInterfaceScale = false,
                systemOverlay = true,
            ) {
                // ColorOS 在 Overlay 窗口切换期间可能短暂使用软件画布；RuntimeShader
                // 无法在该画布绘制，因此浮窗统一使用 Miuix 的圆角回退路径。
                // 浮窗不经过本体根节点，拿不到 LocalConversationSubAgentEditor；模型按钮
                // 会因 owner == null 直接 return（表现为点了没反应）。这里按同一 owner 语义
                // 补上，编辑能力仍交给本体（canEdit = false）。
                val panelSubAgentEditor = remember(uiState.conversationId) {
                    uiState.conversationId?.takeIf(String::isNotBlank)?.let { id ->
                        ConversationSubAgentEditor(
                            SubAgentConfigKey.Conversation(id),
                            ConversationSubAgentPreferences(),
                        ) { false }
                    }
                }
                // 语音态 <-> 输入态：窗口级模糊随模式开关（语音态要透明背景）。
                LaunchedEffect(entryInVoiceMode) { applyWindowBlurForMode() }
                CompositionLocalProvider(
                    LocalConversationSubAgentEditor provides panelSubAgentEditor,
                    LocalSquircleEnabled provides false,
                    LocalUriHandler provides overlayUriHandler,
                ) {
                    val activeAssistantId by AssistantRepository.activeId.collectAsState()
                    EtaVoicePanel(
                        state = uiState,
                        input = inputText,
                        inputFocusRequestKey = inputFocusRequestKey,
                        voiceMode = entryInVoiceMode,
                        voiceNotice = voiceNotice,
                        onScreenContextSelect = ::selectScreenContext,
                        onScreenContextRemove = ::removeScreenContext,
                        onScreenTranslation = ::startScreenTranslation,
                        onToggleHistoryMenu = ::toggleHistoryMenu,
                        onSelectConversation = ::selectConversation,
                        onNewConversation = ::newConversation,
                        onDeleteConversation = ::deleteConversation,
                        onModelSelected = { _, modelId -> selectModel(modelId) },
                        onSubmit = { text ->
                            inputText = text
                            submitInput()
                        },
                        onStop = ::stopCurrentRun,
                        onClose = ::dismissOrContinueInBackground,
                        onKeyboard = {
                            entryInVoiceMode = false
                            showKeyboard()
                        },
                        canOpenConversation = activeRunId == null &&
                            uiState.messages.any { message ->
                                message is AgentMessageUi && message.content.isNotBlank()
                            },
                        exitRequested = handoffExitRequested,
                        onOpenConversation = ::openConversation,
                        onAttachImage = ::attachImage,
                        onAttachVideo = ::attachVideo,
                        onRemoveImage = ::removePendingImage,
                        onAttachFiles = ::attachFiles,
                        onAttachFolder = ::attachFolder,
                        onAttachFilePath = ::attachFilePath,
                        onRemoveFileReference = ::removePendingFileReference,
                        onReasoningEffortChange = ::updateReasoningEffort,
                        onAssistantSelected = { id -> AssistantRepository.select(id) },
                        // 浮窗不承载助手编辑页，交给主界面处理。
                        onEditAssistant = {},
                        messageLaterTurnCount = ::messageLaterTurnCount,
                        onEditMessage = ::beginMessageEdit,
                        onDeleteMessage = ::deleteMessage,
                        onRegenerateMessage = ::regenerateMessage,
                        onCancelMessageEdit = ::cancelMessageEdit,
                        history = conversationHistory,
                        autoCompressEnabled = Prefs.isEnabled(Prefs.Keys.AGENT_AUTO_COMPRESS_ENABLED),
                        assistantId = activeAssistantId,
                        onQuestionDraftChanged = ::updateQuestionDraft,
                        onSubmitQuestionAnswer = ::submitQuestionAnswer,
                    )
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            dimAmount = 0f
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            title = "EtaAssistantOverlay"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wm.isCrossWindowBlurEnabled) {
                flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                // 柔光玻璃：对齐原版 79a23839 的模糊半径（110），
                // 24 会让浮窗背景看起来是"半透明色块"而非磨砂玻璃。
                blurBehindRadius = 110
            }
        }
        runCatching { wm.addView(view, params) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_add_failed") {
                "Eta assistant overlay addView failed: type=${throwable.javaClass.simpleName}"
            }
            return
        }
        windowManager = wm
        windowView = view
        windowParams = params
        registerSystemBackCallback(view)
        view.requestFocus()
        applyWindowBlurForMode()
    }

    /**
     * 语音态要求背景完全透明：语音态下摘掉 FLAG_BLUR_BEHIND 并清零半径；
     * 输入态恢复窗口级柔光玻璃。面板切换 voiceMode 时调用。
     */
    private fun applyWindowBlurForMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val wm = windowManager ?: return
        val view = windowView ?: return
        val params = windowParams ?: return
        val voice = entryInVoiceMode
        if (voice) {
            // 语音态保留「轻模糊」：完全透明可读性太差，模糊压低到 55（输入态仍 110）。
            if (wm.isCrossWindowBlurEnabled) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = 55
            }
        } else if (wm.isCrossWindowBlurEnabled) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.blurBehindRadius = 110
        }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun createComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(this).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(this@EtaAssistantOverlayService)
            setViewTreeSavedStateRegistryOwner(this@EtaAssistantOverlayService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent(content)
        }

    private fun registerSystemBackCallback(view: View) {
        unregisterSystemBackCallback()
        val dispatcher = view.findOnBackInvokedDispatcher()
        if (dispatcher == null) {
            AndroidAgentLogger.warn("Eta assistant overlay back dispatcher unavailable")
            return
        }
        val callback = OnBackInvokedCallback(::dismissOrContinueInBackground)
        dispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        backInvokedDispatcher = dispatcher
        backInvokedCallback = callback
    }

    private fun unregisterSystemBackCallback() {
        val dispatcher = backInvokedDispatcher
        val callback = backInvokedCallback
        backInvokedDispatcher = null
        backInvokedCallback = null
        if (dispatcher != null && callback != null) {
            dispatcher.unregisterOnBackInvokedCallback(callback)
        }
    }

    private fun showKeyboard(status: EtaVoiceStatus = EtaVoiceStatus.InputRequest) {
        uiState = uiState.copy(
            phase = EtaVoicePhase.READY,
            status = status,
        )
        updateSoftInput(visible = true)
        inputFocusRequestKey++
    }

    private fun attachImage(uri: String) {
        scope.launch(Dispatchers.IO) {
            try {
                val image = AgentImageCodec.fromReference(
                    context = this@EtaAssistantOverlayService,
                    value = uri,
                    source = "user_attach",
                )
                if (image == null) {
                    withContext(Dispatchers.Main.immediate) {
                        Toast.makeText(
                            this@EtaAssistantOverlayService,
                            getString(R.string.state_ui_unable_to_read_this_image_please_try_again_or_us_d94978),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return@launch
                }
                val preview = AgentImageCodec.previewFromReference(this@EtaAssistantOverlayService, image)
                    ?: image
                val pending = PendingImageUi(
                    id = "img-${UUID.randomUUID()}",
                    uri = image.reference,
                    dataUrl = preview.reference,
                    mimeType = image.mimeType,
                )
                withContext(Dispatchers.Main.immediate) {
                    uiState = uiState.copy(pendingImages = uiState.pendingImages + pending)
                }
            } finally {
                val selectedUri = Uri.parse(uri)
                if (selectedUri.scheme == ContentResolver.SCHEME_CONTENT) {
                    runCatching {
                        contentResolver.releasePersistableUriPermission(
                            selectedUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
        }
    }

    private fun removePendingImage(id: String) {
        uiState = uiState.copy(pendingImages = uiState.pendingImages.filterNot { it.id == id })
    }

    private fun attachFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        resolveAndAttachFileReferences {
            val gateway = AgentFileReferenceGateway(this@EtaAssistantOverlayService, AndroidAgentLogger)
            uris.map { uri ->
                gateway.resolveDocumentUri(
                    uri = Uri.parse(uri),
                    expectedKind = AgentFileReferenceKind.File,
                )
            }
        }
    }

    private fun attachFolder(uri: String) {
        resolveAndAttachFileReferences {
            val gateway = AgentFileReferenceGateway(this@EtaAssistantOverlayService, AndroidAgentLogger)
            listOf(
                gateway.resolveDocumentUri(
                    uri = Uri.parse(uri),
                    expectedKind = AgentFileReferenceKind.Directory,
                ),
            )
        }
    }

    private fun attachFilePath(path: String) {
        resolveAndAttachFileReferences {
            listOf(AgentFileReferenceGateway(AndroidAgentLogger).resolveAbsolutePath(path))
        }
    }

    private fun removePendingFileReference(id: String) {
        uiState = uiState.copy(
            pendingFileReferences = uiState.pendingFileReferences.filterNot { it.id == id },
        )
    }

    private fun resolveAndAttachFileReferences(
        resolver: () -> List<AgentFileReferenceGateway.Resolution>,
    ) {
        scope.launch(Dispatchers.IO) {
            val resolutions = resolver()
            val references = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Success)?.reference
            }
            val failures = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Failure)?.error
            }
            withContext(Dispatchers.Main.immediate) {
                val existingPaths = uiState.pendingFileReferences
                    .mapTo(mutableSetOf()) { it.reference.absolutePath }
                val additions = references
                    .distinctBy { it.absolutePath }
                    .filter { existingPaths.add(it.absolutePath) }
                    .map { reference ->
                        PendingFileReferenceUi(
                            id = "file-${UUID.randomUUID()}",
                            reference = reference,
                        )
                    }
                if (additions.isNotEmpty()) {
                    uiState = uiState.copy(
                        pendingFileReferences = uiState.pendingFileReferences + additions,
                    )
                }
                val message = when {
                    failures.size == 1 && references.isEmpty() -> failures.single().userMessage
                    failures.isNotEmpty() -> resources.getQuantityString(
                        R.plurals.file_references_added_with_failures,
                        failures.size,
                        additions.size,
                        failures.size,
                    )
                    additions.isEmpty() -> getString(R.string.state_ui_the_selected_path_has_been_added_42b432)
                    else -> null
                }
                if (message != null) {
                    Toast.makeText(this@EtaAssistantOverlayService, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val AgentFileReferenceGateway.Error.userMessage: String
        get() = when (this) {
            AgentFileReferenceGateway.Error.UnsupportedDocumentProvider ->
                getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.InvalidPath ->
                getString(R.string.state_ui_please_enter_a_valid_absolute_path_6afeb4)
            AgentFileReferenceGateway.Error.PathNotFound ->
                getString(R.string.state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e)
            AgentFileReferenceGateway.Error.UnsupportedFileType ->
                getString(R.string.state_ui_only_supports_normal_files_and_folders_4adea0)
            AgentFileReferenceGateway.Error.TypeMismatch ->
                getString(R.string.state_ui_the_selected_project_type_does_not_match_3a5c49)
            AgentFileReferenceGateway.Error.RootUnavailable ->
                getString(R.string.state_ui_root_is_not_available_and_the_path_cannot_be_ver_fc4c81)
            AgentFileReferenceGateway.Error.AccessDenied ->
                getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.ImportFailed ->
                getString(R.string.capability_import_failed)
            AgentFileReferenceGateway.Error.ImportTooLarge ->
                getString(R.string.capability_import_too_large)
            AgentFileReferenceGateway.Error.ValidationTimedOut ->
                getString(R.string.state_ui_path_verification_timed_out_please_try_again_703687)
        }

    private fun submitInput() {
        val prompt = inputText.trim()
        val hasAttachment = uiState.pendingImages.isNotEmpty() ||
            uiState.pendingFileReferences.isNotEmpty()
        if ((prompt.isBlank() && !hasAttachment) || activeRunId != null) return
        submitPrompt(prompt)
    }

    /** 浮窗侧合成最小 AgentChatUiState，复用本体同一套轮次裁剪逻辑。 */
    private fun revisionState(): AgentChatUiState = AgentChatUiState(
        messages = uiState.messages,
        history = conversationHistory,
        input = inputText,
        isStreaming = activeRunId != null,
        thinkingEnabled = false,
        messageEdit = uiState.messageEdit,
    )

    /** 删除/重新生成前问一句「后面还有几轮」，与本体同一口径。 */
    private fun messageLaterTurnCount(messageId: String): Int? =
        AgentConversationRevisionReducer.boundary(revisionState(), messageId)?.laterTurnCount

    private fun String.overlayImageMimeType(): String =
        takeIf { startsWith("data:") }
            ?.substringAfter("data:")
            ?.substringBefore(';')
            ?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"

    private fun beginMessageEdit(messageId: String) {
        if (activeRunId != null) return
        if (uiState.messageEdit != null) return
        val boundary = AgentConversationRevisionReducer.boundary(revisionState(), messageId) ?: return
        val images = boundary.userMessage.images.mapIndexed { index, dataUrl ->
            val video = boundary.userMessage.isVideoAt(index)
            PendingImageUi(
                id = "edit-${boundary.userMessage.id}-$index",
                uri = boundary.userMessage.fullImageSourceAt(index),
                dataUrl = dataUrl,
                mimeType = if (video) "video/mp4" else dataUrl.overlayImageMimeType(),
                isVideo = video,
                durationMs = boundary.userMessage.durationMsAt(index),
            )
        }
        val parsed = AgentFileReferencePromptCodec.parse(boundary.userMessage.content)
        // 先记下编辑前的草稿与附件，再覆盖输入框；否则取消编辑还原不回去。
        val previousInput = inputText
        val previousImages = uiState.pendingImages
        val previousFileReferences = uiState.pendingFileReferences
        inputText = parsed.request
        uiState = uiState.copy(
            messageEdit = MessageEditUiState(
                targetMessageId = boundary.userMessage.id,
                previousInput = previousInput,
                previousImages = previousImages,
                previousFileReferences = previousFileReferences,
                hasLaterTurns = boundary.laterTurnCount > 0,
            ),
            isHistoryMenuVisible = false,
            pendingImages = images,
            pendingFileReferences = parsed.references.mapIndexed { index, reference ->
                PendingFileReferenceUi(
                    id = "edit-${boundary.userMessage.id}-file-$index",
                    reference = reference,
                )
            },
        )
        inputFocusRequestKey++
    }

    private fun cancelMessageEdit() {
        val edit = uiState.messageEdit ?: return
        inputText = edit.previousInput
        uiState = uiState.copy(
            messageEdit = null,
            pendingImages = edit.previousImages,
            pendingFileReferences = edit.previousFileReferences,
        )
    }

    private fun deleteMessage(messageId: String) {
        if (activeRunId != null) return
        val revised = AgentConversationRevisionReducer.deleteFromTurn(revisionState(), messageId)
            ?: return
        val remaining = revised.messages
        val remainingHistory = revised.history
        val conversationId = currentConversationId ?: return
        inputText = ""
        if (remaining.isEmpty()) {
            // 与本体一致：这一轮删完就只剩空壳，整条会话一起清掉并切到最近的一条。
            deleteConversation(conversationId)
            return
        }
        conversationHistory = remainingHistory
        uiState = uiState.copy(
            messages = remaining,
            messageEdit = null,
            isHistoryMenuVisible = false,
        )
        scope.launch {
            AgentConversationStore.saveAssistantConversation(
                context = this@EtaAssistantOverlayService,
                conversationId = conversationId,
                title = uiState.conversationTitle,
                messages = remaining,
                history = remainingHistory,
            )
            refreshHistoryConversations(conversationId)
        }
    }

    private fun regenerateMessage(messageId: String) {
        if (activeRunId != null) return
        val boundary = AgentConversationRevisionReducer.boundary(revisionState(), messageId) ?: return
        val user = boundary.userMessage
        val parsed = AgentFileReferencePromptCodec.parse(user.content)
        val runtimePrompt = AgentFileReferencePromptCodec.format(
            parsed.request,
            parsed.references,
            parsed.conversations,
        )
        val runImages = user.images.mapIndexed { index, dataUrl ->
            AgentModelClient.ModelImage(
                reference = dataUrl,
                mimeType = if (user.isVideoAt(index)) "video/mp4" else dataUrl.overlayImageMimeType(),
                bytes = dataUrl.length,
                source = user.fullImageSourceAt(index),
            )
        }
        val conversationId = currentConversationId ?: return
        // 重新生成不新增用户气泡，只把上下文截到该轮之前，再跑一次。
        conversationHistory = boundary.historyPrefix
        inputText = ""
        uiState = uiState.copy(
            messageEdit = null,
            isHistoryMenuVisible = false,
            pendingImages = emptyList(),
            pendingFileReferences = emptyList(),
        )
        startOverlayRun(
            normalized = parsed.request,
            runtimePrompt = runtimePrompt,
            runImages = runImages,
            history = boundary.historyPrefix,
            messages = uiState.messages.take(boundary.userMessageIndex + 1),
            targetConversationId = conversationId,
            titleSeed = parsed.request,
        )
    }

    private fun submitPrompt(prompt: String) {
        val normalized = prompt.trim()
        val pendingImages = uiState.pendingImages
        val pendingFileReferences = uiState.pendingFileReferences
        if (
            (normalized.isBlank() && pendingImages.isEmpty() && pendingFileReferences.isEmpty()) ||
            activeRunId != null
        ) {
            return
        }
        val fileReferences = pendingFileReferences.map { it.reference }
        val runtimePrompt = AgentFileReferencePromptCodec.format(normalized, fileReferences)
        val attachment = screenContextAttachment.takeIf { uiState.screenContext.selected }
        val runImages = attachment?.let { listOf(it.image) }.orEmpty() +
            pendingImages.map { image ->
                AgentModelClient.ModelImage(
                    reference = image.dataUrl,
                    mimeType = image.mimeType,
                    bytes = image.dataUrl.length,
                    source = image.uri,
                )
            }
        val previewImages = attachment?.let { listOf(it.previewDataUrl) }.orEmpty() +
            pendingImages.map { it.dataUrl }
        screenContextAttachment = null
        inputText = ""
        if (currentConversationId == null) {
            currentConversationId = "conv-${UUID.randomUUID()}"
        }
        val targetConvId = currentConversationId ?: return
        val runId = UUID.randomUUID().toString()
        val edit = uiState.messageEdit
        val editBoundary = edit?.let {
            AgentConversationRevisionReducer.boundary(revisionState(), it.targetMessageId)
        }
        if (edit != null && editBoundary == null) {
            uiState = uiState.copy(messageEdit = null)
            return
        }
        val history = editBoundary?.historyPrefix ?: conversationHistory
        if (editBoundary != null) conversationHistory = editBoundary.historyPrefix
        val messages = if (editBoundary != null) {
            // 编辑重发：替换该轮用户气泡，后面的轮次一并丢弃（与本体 sendCurrentMessage 一致）。
            uiState.messages.take(editBoundary.userMessageIndex) + UserMessageUi(
                id = editBoundary.userMessage.id,
                content = runtimePrompt,
                images = previewImages,
                isEdited = true,
                imageSources = pendingImages.map { it.uri },
                imageIsVideo = pendingImages.map { it.isVideo },
                imageDurationsMs = pendingImages.map { it.durationMs },
            )
        } else {
            uiState.messages + UserMessageUi(
                id = "user-$runId",
                content = runtimePrompt,
                images = previewImages,
            )
        }
        startOverlayRun(
            normalized = normalized,
            runtimePrompt = runtimePrompt,
            runImages = runImages,
            history = history,
            messages = messages,
            targetConversationId = targetConvId,
            titleSeed = normalized.ifBlank { runtimePrompt },
            runId = runId,
        )
    }

    private fun startOverlayRun(
        normalized: String,
        runtimePrompt: String,
        runImages: List<AgentModelClient.ModelImage>,
        history: List<AgentModelClient.ConversationMessage>,
        messages: List<AgentChatMessageUi>,
        targetConversationId: String,
        titleSeed: String,
        runId: String = UUID.randomUUID().toString(),
    ) {
        if (activeRunId != null) return
        val newTitle = uiState.conversationTitle.ifBlank { titleSeed.take(40) }
        activeRunId = runId
        uiState = uiState.copy(
            conversationId = targetConversationId,
            conversationTitle = newTitle,
            isHistoryMenuVisible = false,
            phase = EtaVoicePhase.PROCESSING,
            status = EtaVoiceStatus.Reasoning,
            screenContext = EtaScreenContextStateReducer.consume(),
            pendingImages = emptyList(),
            pendingFileReferences = emptyList(),
            messageEdit = null,
            messages = messages,
        )
        updateSoftInput(visible = false)
        runJob = scope.launch {
            val config = AgentModelClient.loadConfig()
            val payload = AgentExternalArchivePayload(
                userText = runtimePrompt,
                conversationKey = conversationKey,
                title = normalized.ifBlank { runtimePrompt }.take(40),
            )
            val result = runtimeClient.run(
                request = AgentRuntimeWire.RunRequest(
                    runId = runId,
                    prompt = runtimePrompt,
                    config = config,
                    images = runImages,
                    history = history,
                    handoff = AgentRuntimeWire.EntryHandoff(
                        id = "$conversationKey:$runId",
                        source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE,
                        payload = payload.toJson(),
                        dismissEntrySurfaceOnForegroundOperation = true,
                    ),
                ),
                onEvent = { event -> handleRuntimeEvent(runId, event) },
            )
            val shouldStopAfterResult = withContext(Dispatchers.Main.immediate) {
                if (activeRunId != runId) return@withContext false
                activeRunId = null
                runJob = null
                // 任务结束后面板若已隐藏，就不再需要前台常驻；面板还开着则继续保持。
                syncForegroundState()
                if (result.ok) {
                    conversationHistory = conversationHistory +
                        AgentModelClient.buildUserHistoryMessage(runtimePrompt, runImages) +
                        result.transcript
                    uiState = uiState.copy(
                        phase = EtaVoicePhase.READY,
                        status = EtaVoiceStatus.Completed,
                        messages = finishRunMessages(runId, result),
                    )
                } else {
                    uiState = uiState.copy(
                        phase = EtaVoicePhase.ERROR,
                        status = EtaVoiceStatus.Failed(null),
                        messages = finishRunMessages(runId, result),
                    )
                }
                if (!hiddenForForegroundOperation) {
                    updateSoftInput(visible = false)
                }
                val finalMessages = uiState.messages
                val finalHistory = conversationHistory
                val saveConvId = currentConversationId ?: targetConversationId
                val saveTitle = uiState.conversationTitle.ifBlank { newTitle }
                scope.launch {
                    AgentConversationStore.saveAssistantConversation(
                        context = this@EtaAssistantOverlayService,
                        conversationId = saveConvId,
                        title = saveTitle,
                        messages = finalMessages,
                        history = finalHistory,
                    )
                    refreshHistoryConversations(saveConvId)
                }
                // 浮窗退到后台（关闭浮窗但任务继续）时，主界面状态机不参与本次运行，
                // 不会代发完成通知，需要在这里补发，否则用户收不到任何完成提示。
                val hideAfterResult = hiddenForForegroundOperation
                if (hideAfterResult) {
                    val stopped = result.error == LEGACY_STOPPED_ERROR ||
                        result.error == SYNTHETIC_STOPPED
                    if (!stopped) {
                        val notifyTitle = runtimePrompt
                            .lineSequence().firstOrNull()?.trim()?.take(30).orEmpty()
                        val notifyContent = if (result.ok) {
                            result.content.trim()
                        } else {
                            result.error.orEmpty()
                        }
                        AgentExecutionService.postCompletionNotification(
                            context = applicationContext,
                            runId = runId,
                            title = notifyTitle,
                            content = notifyContent,
                            isError = !result.ok,
                            source = AgentNotificationTrampolineActivity.SOURCE_OVERLAY,
                            conversationKey = conversationKey,
                            softInput = !entryInVoiceMode,
                        )
                    }
                }
                hideAfterResult
            }
            runtimeClient.ackResult(runId)
            if (shouldStopAfterResult) {
                withContext(Dispatchers.Main.immediate) {
                    if (activeRunId == null) {
                        removeWindow()
                        stopSelf()
                    }
                }
            }
        }
    }

    private fun updateQuestionDraft(conversationId: String, questionId: String, draft: AgentQuestionAnswer) {
        val question = uiState.messages.filterIsInstance<AgentQuestionMessageUi>().singleOrNull {
            it.request.conversationId == conversationId && it.request.questionId == questionId
        } ?: return
        if (question.request.runId != activeRunId || question.status != AgentQuestionStatus.Waiting || question.submitting) return
        val kind = when {
            draft.kind == "option" -> "option"
            draft.kind == "other" && question.request.allowOther -> "other"
            draft.kind == "delegate" && question.request.allowDelegation -> "delegate"
            else -> return
        }
        val updated = question.copy(answerKind = kind,
            selectedOptionId = draft.optionId?.takeIf { id -> question.request.options.any { it.id == id } },
            otherText = draft.otherText.take(2000), note = if (question.request.allowNote) draft.note.take(2000) else "", error = null)
        uiState = uiState.copy(messages = uiState.messages.map { if (it.id == question.id) updated else it })
    }

    private fun submitQuestionAnswer(conversationId: String, questionId: String) {
        val question = uiState.messages.filterIsInstance<AgentQuestionMessageUi>().singleOrNull {
            it.request.conversationId == conversationId && it.request.questionId == questionId
        } ?: return
        if (question.request.runId != activeRunId || question.status != AgentQuestionStatus.Waiting || question.submitting) return
        val answer = AgentQuestionProjection.draftAnswer(question)
        val validation = AgentQuestionCodec.validateAnswer(question.request, answer)
        if (!validation.accepted) {
            uiState = uiState.copy(messages = uiState.messages.map {
                if (it.id == question.id) question.copy(error = validation.message.ifBlank { validation.code }) else it
            })
            return
        }
        uiState = uiState.copy(messages = uiState.messages.map {
            if (it.id == question.id) question.copy(submitting = true, error = null) else it
        })
        scope.launch(Dispatchers.Main.immediate) {
            val owner = question.request
            val receipt = withContext(Dispatchers.IO) { runtimeClient.submitQuestionAnswer(
                owner.conversationId, owner.runId, owner.questionId, owner.toolCallId, answer) }
            uiState = uiState.copy(messages = uiState.messages.map { m -> if (m is AgentQuestionMessageUi &&
                AgentQuestionProjection.sameOwner(m.request, owner)) AgentQuestionProjection.acknowledged(m, answer, receipt) else m })
            if (receipt.accepted) kotlinx.coroutines.delay(1_000)
            // Terminal projection can close the card before the ACK; still query its exact
            // owner once unless already Answered. The read corrects missed answers, not liveness.
            if (AgentQuestionProjection.needsAuthoritativeQuery(uiState.messages, owner)) {
                val snapshot = withContext(Dispatchers.IO) { runtimeClient.queryQuestion(owner.conversationId,
                    owner.runId, owner.questionId, owner.toolCallId) }
                uiState = uiState.copy(messages = AgentQuestionProjection.reconcileMessages(
                    uiState.messages, owner, snapshot))
            }
        }
    }

    private fun handleRuntimeEvent(runId: String, event: AgentEvent) {
        scope.launch(Dispatchers.Main.immediate) {
            if (activeRunId != runId) return@launch
            if (AgentOverlayVisibilityPolicy.shouldDismissEntrySurfaceFor(event)) {
                hideForForegroundOperation()
            }
            uiState = projectRuntimeEvent(runId, event, uiState)
        }
    }

    private fun projectRuntimeEvent(
        runId: String,
        event: AgentEvent,
        state: EtaVoiceUiState,
    ): EtaVoiceUiState {
        var messages = state.messages
        var status = state.status
        var phase = state.phase
        when (event) {
            is AgentEvent.QuestionRequested -> {
                messages = runMessageProjector.requestQuestion(event.request.conversationId, runId, event, messages)
                status = EtaVoiceStatus.WaitingForAnswer
                updateSoftInput(visible = true)
            }
            is AgentEvent.QuestionResolved -> {
                val owner = messages.filterIsInstance<AgentQuestionMessageUi>().singleOrNull {
                    it.request.runId == runId && it.request.questionId == event.questionId
                }?.request?.conversationId
                if (owner != null) messages = runMessageProjector.resolveQuestion(owner, runId, event, messages)
                status = EtaVoiceStatus.Reasoning
            }
            is AgentEvent.AssistantBlockStart -> {
                messages = runMessageProjector.startAssistantBlock(runId, event, messages)
            }

            is AgentEvent.AssistantBlockDelta -> {
                messages = when (event.kind) {
                    AgentEvent.AssistantBlockKind.TEXT ->
                        runMessageProjector.appendTextDelta(
                            runId,
                            event.round,
                            event.index,
                            event.delta,
                            messages,
                        )

                    AgentEvent.AssistantBlockKind.THINKING ->
                        runMessageProjector.appendReasoningDelta(
                            runId,
                            event.round,
                            event.index,
                            event.delta,
                            messages,
                        )

                    AgentEvent.AssistantBlockKind.TOOL_CALL -> messages
                }
            }

            is AgentEvent.AssistantBlockEnd -> {
                messages = when (event.kind) {
                    AgentEvent.AssistantBlockKind.TEXT ->
                        runMessageProjector.finalizeTextBlock(
                            runId,
                            event.round,
                            event.index,
                            event.replacementContent,
                            messages,
                        )

                    AgentEvent.AssistantBlockKind.THINKING ->
                        runMessageProjector.finalizeThinkingBlock(
                            runId,
                            event.round,
                            event.index,
                            event.replacementContent,
                            messages,
                        )

                    AgentEvent.AssistantBlockKind.TOOL_CALL -> messages
                }
            }

            is AgentEvent.UsageReceived -> {
                if (!event.projected) {
                    val assistantPrefix = "assistant-$runId-${event.round}"
                    val usage = TokenUsageUi(
                        contextTokens = event.usage.contextTokens,
                        inputTokens = event.usage.inputTokens,
                        outputTokens = event.usage.outputTokens,
                        reasoningTokens = event.usage.reasoningTokens,
                        cachedTokens = event.usage.cachedTokens,
                    )
                    val targetIndex = messages.indexOfLast { message ->
                        message is AgentMessageUi &&
                            (message.id == assistantPrefix || message.id.startsWith("$assistantPrefix-"))
                    }
                    messages = messages.mapIndexed { index, message ->
                        if (index == targetIndex && message is AgentMessageUi) {
                            message.copy(usage = usage)
                        } else {
                            message
                        }
                    }
                }
            }

            is AgentEvent.UserSupplementReceived -> {
                val id = "user-$runId-supplement-${event.index}"
                if (messages.none { it.id == id }) {
                    messages = messages + UserMessageUi(id = id, content = event.text)
                }
            }

            is AgentEvent.ToolStarted -> {
                status = EtaVoiceStatus.RunningTool(event.name)
                messages = runMessageProjector.startTool(
                    runId,
                    event,
                    runMessageProjector.finalizeTextRound(
                        runId,
                        event.round,
                        runMessageProjector.finalizeThinkingRound(runId, event.round, messages),
                    ),
                )
            }

            is AgentEvent.ToolFinished -> {
                messages = runMessageProjector.finishTool(runId, event, messages)
            }

            is AgentEvent.HostedToolStarted -> {
                status = EtaVoiceStatus.RunningTool(event.name)
                messages = runMessageProjector.startHostedTool(
                    runId,
                    event,
                    runMessageProjector.finalizeTextRound(
                        runId,
                        event.round,
                        runMessageProjector.finalizeThinkingRound(runId, event.round, messages),
                    ),
                )
            }

            is AgentEvent.HostedToolFinished -> {
                messages = runMessageProjector.finishHostedTool(runId, event, messages)
            }

            is AgentEvent.ErrorReconnectChanged -> {
                messages = runMessageProjector.reconnectChanged(runId, event, messages)
                status = EtaVoiceStatus.Reasoning
            }

            is AgentEvent.RunFailed -> {
                phase = EtaVoicePhase.ERROR
                status = EtaVoiceStatus.Failed(null)
                messages = runMessageProjector.terminalFailure(runId, event.reason,
                    runMessageProjector.failRunningTools(event.reason,
                        runMessageProjector.finalizeText(runId,
                            runMessageProjector.finalizeThinking(runId, messages))))
            }

            is AgentEvent.AssistantReceived -> {
                messages = runMessageProjector.markModelRetryRecovered(runId, messages)
                if (event.reasoningContent.isNotBlank()) {
                    messages = runMessageProjector.ensureCompletedThinking(
                        runId = runId,
                        round = event.round,
                        content = event.reasoningContent,
                        messages = messages,
                    )
                }
            }

            is AgentEvent.RunFinished -> {
                messages = runMessageProjector.finalizeText(
                    runId,
                    runMessageProjector.finalizeThinking(
                        runId,
                        runMessageProjector.markModelRetryRecovered(runId, messages),
                    ),
                )
            }

            is AgentEvent.ModelRetryScheduled -> {
                messages = runMessageProjector.scheduleModelRetry(runId, event, messages)
                status = EtaVoiceStatus.Reasoning
            }
            is AgentEvent.ProviderRequestStarted -> status = EtaVoiceStatus.Reasoning
            is AgentEvent.ProviderResponseStarted ->
                messages = runMessageProjector.markModelRetryRecovered(runId, messages)
            is AgentEvent.ChildContextUpdated,
            is AgentEvent.RunStarted,
            is AgentEvent.ToolImagesAttached,
            is AgentEvent.RoundStarted,
            is AgentEvent.AutoCompactWaiting,
            is AgentEvent.ContextCompactionStarted,
            is AgentEvent.ContextCompacted,
            -> Unit
        }
        return state.copy(messages = messages, phase = phase, status = status)
    }

    private fun finishRunMessages(
        runId: String,
        result: AgentRuntimeWire.RunResult,
    ): List<AgentChatMessageUi> {
        var messages = runMessageProjector.finalizeText(
            runId,
            runMessageProjector.finalizeThinking(runId, uiState.messages),
        )
        if (!result.ok) {
            messages = runMessageProjector.failRunningTools(
                result.error ?: SYNTHETIC_RUNTIME_FAILED,
                messages,
            )
        }
        if (!result.ok) {
            messages = if (result.error == LEGACY_STOPPED_ERROR) {
                runMessageProjector.runStopped(runId, messages) +
                    SystemNoticeMessageUi("interrupted-$runId", SystemNoticeCode.Stopped)
            } else runMessageProjector.terminalFailure(runId,
                result.error ?: SYNTHETIC_RUNTIME_FAILED, messages)
            runMessageProjector.clearRun(runId)
            return messages
        }
        val notice = when {
            result.ok && result.content.isBlank() -> SystemNoticeCode.EmptyResult
            !result.ok && result.error == LEGACY_STOPPED_ERROR -> SystemNoticeCode.Stopped
            !result.ok -> SystemNoticeCode.RuntimeFailed
            else -> null
        }
        val lastAssistantIndex = AgentRunMessageProjector.resultTargetIndex(runId, messages)
        val resultTail = AgentRunMessageProjector.completedResultTail(runId, messages, lastAssistantIndex, result.content)
        messages = if (lastAssistantIndex >= 0) {
            val targetRound = (messages[lastAssistantIndex] as AgentMessageUi).id
                .assistantRound(runId)
            val sameRoundBlocks = targetRound?.let { round ->
                messages.count { message ->
                    message is AgentMessageUi && message.id.assistantRound(runId) == round
                }
            } ?: 0
            messages.mapIndexed { index, message ->
                if (index == lastAssistantIndex && message is AgentMessageUi) {
                    if (notice == null) {
                        message.copy(
                            content = if (sameRoundBlocks <= 1) {
                                resultTail
                            } else {
                                message.content.ifBlank { resultTail }
                            },
                            isStreaming = false,
                            renderMarkdown = true,
                        )
                    } else {
                        SystemNoticeMessageUi(
                            id = message.id,
                            code = notice,
                            detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
                        )
                    }
                } else {
                    message
                }
            }
        } else {
            if (notice == null) {
                messages + AgentMessageUi(
                    id = AgentRunMessageProjector.resultFallbackId(runId, messages),
                    content = resultTail,
                    isStreaming = false,
                    renderMarkdown = true,
                )
            } else {
                messages + SystemNoticeMessageUi(
                    id = AgentRunMessageProjector.resultFallbackId(runId, messages),
                    code = notice,
                    detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
                )
            }
        }
        if (result.ok) {
            messages = runMessageProjector.markModelRetryRecovered(runId, messages)
        }
        messages = runMessageProjector.finalizeRun(runId, messages)
        runMessageProjector.clearRun(runId)
        return messages
    }

    private fun String.assistantRound(runId: String): Int? {
        val prefix = "assistant-$runId-"
        return removePrefix(prefix)
            .takeIf { it != this }
            ?.substringBefore('-')
            ?.toIntOrNull()
    }

    private fun stopCurrentRun() {
        val runId = activeRunId
        if (runId != null) {
            activeRunId = null
            requestRuntimeCancellation(runId)
            runJob?.cancel()
            runJob = null
            uiState = uiState.copy(
                phase = EtaVoicePhase.READY,
                status = EtaVoiceStatus.Stopped,
                messages = runMessageProjector.runStopped(runId,
                    runMessageProjector.failRunningTools(SYNTHETIC_STOPPED, uiState.messages)),
            )
            uiState = uiState.copy(messages = runMessageProjector.finalizeRun(runId, uiState.messages))
            runMessageProjector.clearRun(runId)
            updateSoftInput(visible = true)
            inputFocusRequestKey++
        } else {
            dismissAndStop()
        }
    }

    private fun cancelCurrentRun() {
        val runId = activeRunId ?: return
        activeRunId = null
        requestRuntimeCancellation(runId)
        runJob?.cancel()
        runJob = null
    }

    private fun requestRuntimeCancellation(runId: String) {
        runCatching {
            cancellationExecutor.execute { runtimeClient.cancelRun(runId) }
        }
    }

    private fun pauseWindowForPicker() {
        if (isPausedForPicker) return
        isPausedForPicker = true
        updateSoftInput(visible = false)
        removeWindow()
    }

    private fun resumeWindowFromPicker() {
        if (!isPausedForPicker) return
        isPausedForPicker = false
        if (detachingWindowView != null) {
            windowDetachCallbacks.add {
                if (!isPausedForPicker && windowView == null) {
                    showWindow()
                }
            }
        } else {
            showWindow()
        }
    }

    private fun updateSoftInput(visible: Boolean) {
        val wm = windowManager ?: return
        val view = windowView ?: return
        val params = windowParams ?: return
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            if (visible) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun selectScreenContext() {
        uiState = uiState.copy(
            screenContext = EtaScreenContextStateReducer.select(
                state = uiState.screenContext,
                enabled = activeRunId == null,
                hasAttachment = screenContextAttachment != null,
            ),
        )
    }

    /**
     * 屏幕翻译入口：启动翻译控制器与覆盖层，隐藏自身面板。
     * 翻译运行期间不再需要本面板，用户通过覆盖层控制胶囊停止翻译。
     */
    private fun startScreenTranslation() {
        io.github.mangi.eta.agent.translation.ScreenTranslationController.start(applicationContext)
        io.github.mangi.eta.agent.translation.ScreenTranslationOverlayService.show(applicationContext)
        hideForForegroundOperation()
    }

    private fun removeScreenContext() {
        uiState = uiState.copy(
            screenContext = EtaScreenContextStateReducer.remove(
                state = uiState.screenContext,
                enabled = activeRunId == null,
            ),
        )
    }

    private suspend fun loadInitialConversation(startFresh: Boolean = false) {
        // startFresh=true 用于语音态唤起：跳过「上次选中的会话」恢复，直接开一个全新会话。
        val convData = if (startFresh) {
            null
        } else {
            AgentConversationStore.loadAssistantConversation(this, currentConversationId)
        }
        val recent = AgentConversationStore.loadRecentConversations(this)
        withContext(Dispatchers.Main.immediate) {
            if (convData != null) {
                currentConversationId = convData.conversationId
                conversationHistory = convData.history
                val items = recent.map { meta ->
                    AssistantConversationItem(
                        id = meta.id,
                        title = meta.title,
                        updatedAt = meta.updatedAt,
                        isCurrent = meta.id == convData.conversationId,
                    )
                }
                uiState = uiState.copy(
                    messages = convData.messages.distinctBy { it.id },
                    conversationId = convData.conversationId,
                    conversationTitle = convData.title,
                    historyConversations = items,
                )
            } else {
                val newId = "conv-${UUID.randomUUID()}"
                currentConversationId = newId
                conversationHistory = emptyList()
                val items = recent.map { meta ->
                    AssistantConversationItem(
                        id = meta.id,
                        title = meta.title,
                        updatedAt = meta.updatedAt,
                        isCurrent = false,
                    )
                }
                uiState = uiState.copy(
                    conversationId = newId,
                    historyConversations = items,
                )
            }
        }
    }

    private fun refreshHistoryConversations(activeId: String? = currentConversationId) {
        scope.launch {
            val recent = AgentConversationStore.loadRecentConversations(
                this@EtaAssistantOverlayService,
            )
            withContext(Dispatchers.Main.immediate) {
                val items = recent.map { meta ->
                    AssistantConversationItem(
                        id = meta.id,
                        title = meta.title,
                        updatedAt = meta.updatedAt,
                        isCurrent = meta.id == activeId,
                    )
                }
                uiState = uiState.copy(historyConversations = items)
            }
        }
    }

    private fun toggleHistoryMenu() {
        val next = !uiState.isHistoryMenuVisible
        uiState = uiState.copy(isHistoryMenuVisible = next)
        if (next) {
            updateSoftInput(visible = false)
            refreshHistoryConversations()
        }
    }

    private fun selectConversation(targetId: String) {
        if (activeRunId != null) return
        if (targetId == currentConversationId) {
            uiState = uiState.copy(isHistoryMenuVisible = false)
            return
        }
        scope.launch {
            val data = AgentConversationStore.loadAssistantConversation(
                this@EtaAssistantOverlayService,
                targetId,
            )
            val recent = AgentConversationStore.loadRecentConversations(
                this@EtaAssistantOverlayService,
            )
            if (data != null) {
                AgentConversationStore.selectConversation(
                    this@EtaAssistantOverlayService,
                    data.conversationId,
                )
            }
            withContext(Dispatchers.Main.immediate) {
                if (data != null) {
                    currentConversationId = data.conversationId
                    conversationHistory = data.history
                    val items = recent.map { meta ->
                        AssistantConversationItem(
                            id = meta.id,
                            title = meta.title,
                            updatedAt = meta.updatedAt,
                            isCurrent = meta.id == data.conversationId,
                        )
                    }
                    inputText = ""
                    uiState = uiState.copy(
                        messages = data.messages.distinctBy { it.id },
                        conversationId = data.conversationId,
                        conversationTitle = data.title,
                        historyConversations = items,
                        isHistoryMenuVisible = false,
                        pendingImages = emptyList(),
                        pendingFileReferences = emptyList(),
                    )
                }
            }
        }
    }

    /** 浮窗删除会话：与本体同源，落库后本体回到前台按指纹自动同步。 */
    private fun deleteConversation(conversationId: String) {
        if (activeRunId != null) return
        val deletingCurrent = conversationId == currentConversationId
        uiState = uiState.copy(isHistoryMenuVisible = false)
        scope.launch {
            AgentConversationStore.deleteConversation(
                this@EtaAssistantOverlayService,
                conversationId,
            )
            runCatching { AgentChatImageCache(applicationContext).deleteConversation(conversationId) }
                .onFailure {
                    AndroidAgentLogger.warn("浮窗会话图片缓存清理失败：${it.javaClass.simpleName}")
                }
            runCatching { AgentCompactionArchive(filesDir, conversationId).delete() }
                .onFailure {
                    AndroidAgentLogger.warn("浮窗压缩原文清理失败：${it.javaClass.simpleName}")
                }
            AgentConversationStore.externalRevision += 1
            val recent = AgentConversationStore.loadRecentConversations(
                this@EtaAssistantOverlayService,
            )
            val nextId = recent.firstOrNull()?.id
            val data = if (deletingCurrent && nextId != null) {
                AgentConversationStore.loadAssistantConversation(
                    this@EtaAssistantOverlayService,
                    nextId,
                )
            } else {
                null
            }
            if (deletingCurrent && nextId != null) {
                AgentConversationStore.selectConversation(
                    this@EtaAssistantOverlayService,
                    nextId,
                )
            }
            withContext(Dispatchers.Main.immediate) {
                if (deletingCurrent) {
                    if (data != null) {
                        currentConversationId = data.conversationId
                        conversationHistory = data.history
                        inputText = ""
                        uiState = uiState.copy(
                            messages = data.messages.distinctBy { it.id },
                            conversationId = data.conversationId,
                            conversationTitle = data.title,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            messageEdit = null,
                        )
                    } else {
                        currentConversationId = null
                        conversationHistory = emptyList()
                        inputText = ""
                        uiState = uiState.copy(
                            messages = emptyList(),
                            conversationId = null,
                            conversationTitle = "",
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            messageEdit = null,
                        )
                    }
                }
                val items = recent.map { meta ->
                    AssistantConversationItem(
                        id = meta.id,
                        title = meta.title,
                        updatedAt = meta.updatedAt,
                        isCurrent = meta.id == currentConversationId,
                    )
                }
                uiState = uiState.copy(historyConversations = items)
            }
        }
    }

    private fun newConversation() {
        cancelCurrentRun()
        val newId = "conv-${UUID.randomUUID()}"
        currentConversationId = newId
        conversationHistory = emptyList()
        inputText = ""
        uiState = uiState.copy(
            messages = emptyList(),
            conversationId = newId,
            conversationTitle = "",
            isHistoryMenuVisible = false,
            historyConversations = uiState.historyConversations.map { it.copy(isCurrent = false) },
            pendingImages = emptyList(),
            pendingFileReferences = emptyList(),
        )
        // 语音态下新建对话不弹键盘：留在语音态继续聆听，避免 IME 与语音态互相打架。
        if (entryInVoiceMode) updateSoftInput(visible = false) else showKeyboard()
    }

    private var currentReasoningCapabilities: ModelReasoningCapabilities? = null
    private var selectionObservationStarted = false

    private fun observeRuntimeSelection() {
        if (selectionObservationStarted) return
        selectionObservationStarted = true
        scope.launch(Dispatchers.IO) {
            combine(
                RuntimeConfigRepository.selectedProviderIdFlow(),
                RuntimeConfigRepository.selectedModelIdFlow(),
                ProviderRepository.providersFlow(),
            ) { providerId, modelId, providers ->
                Triple(providerId, modelId, providers)
            }
                .distinctUntilChanged()
                .collectLatest { (providerId, modelId, providers) ->
                    val pickerState = AgentModelPickerProjector.project(
                        providers = providers,
                        selectedProviderId = providerId,
                        selectedModelId = modelId,
                    )
                    val capabilities = RuntimeConfigRepository.currentRuntimeConfig()
                        ?.reasoningCapabilities
                    withContext(Dispatchers.Main.immediate) {
                        currentReasoningCapabilities = capabilities
                        val normalized = capabilities?.normalize(uiState.reasoningEffort) ?: ReasoningEffort.OFF
                        uiState = uiState.copy(
                            modelPickerState = pickerState.copy(
                                isChanging = uiState.modelPickerState.isChanging,
                            ),
                            reasoningEffort = normalized,
                            availableReasoningEfforts = capabilities?.selectableEfforts.orEmpty(),
                        )
                    }
                }
        }
    }

    /** 推理强度切换：按当前模型能力归一化后写回浮窗状态。 */
    private fun updateReasoningEffort(effort: ReasoningEffort) {
        val normalized = currentReasoningCapabilities?.normalize(effort) ?: ReasoningEffort.OFF
        uiState = uiState.copy(reasoningEffort = normalized)
    }
    /** 视频附件：与主界面共用 AgentVideoCodec 导入，产出 isVideo 的 PendingImageUi。 */
    private fun attachVideo(uri: String) {
        scope.launch(Dispatchers.IO) {
            val attachment = runCatching {
                AgentVideoCodec.importFromUri(this@EtaAssistantOverlayService, Uri.parse(uri))
            }.getOrNull()
            if (attachment == null) {
                withContext(Dispatchers.Main.immediate) {
                    Toast.makeText(
                        this@EtaAssistantOverlayService,
                        getString(R.string.state_ui_unable_to_read_this_video),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@launch
            }
            val pending = PendingImageUi(
                id = "vid-${UUID.randomUUID()}",
                uri = attachment.file.absolutePath,
                dataUrl = attachment.thumbnail.reference,
                mimeType = attachment.mimeType,
                isVideo = true,
                durationMs = attachment.durationMs.takeIf { it > 0L },
                byteSize = attachment.bytes,
            )
            withContext(Dispatchers.Main.immediate) {
                uiState = uiState.copy(pendingImages = uiState.pendingImages + pending)
            }
        }
    }
    private fun selectModel(modelId: String) {
        if (activeRunId != null || uiState.modelPickerState.isChanging ||
            uiState.modelPickerState.selectedModel?.id == modelId
        ) {
            return
        }
        uiState = uiState.copy(
            modelPickerState = uiState.modelPickerState.copy(isChanging = true),
        )
        scope.launch(Dispatchers.IO) {
            try {
                RuntimeConfigRepository.setSelectedModelId(modelId)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                withContext(Dispatchers.Main.immediate) {
                    Toast.makeText(
                        this@EtaAssistantOverlayService,
                        getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    uiState = uiState.copy(
                        modelPickerState = uiState.modelPickerState.copy(isChanging = false),
                    )
                }
            }
        }
    }

    private fun hideForForegroundOperation(onComplete: ((Boolean) -> Unit)? = null) {
        hiddenForForegroundOperation = true
        EtaVoiceInteractionSession.requestHideForForegroundOperation(this)
        removeWindow(onComplete)
    }

    private fun removeWindow(onComplete: ((Boolean) -> Unit)? = null) {
        entryShownUptimeMs = 0L
        unregisterSystemBackCallback()
        detachingWindowView?.let { detachingView ->
            onComplete?.let(windowDetachCallbacks::add)
            if (!detachingView.isAttachedToWindow) {
                finishWindowDetach(success = true)
            }
            return
        }

        val view = windowView
        val wm = windowManager
        if (view == null || wm == null || !view.isAttachedToWindow) {
            windowView = null
            windowParams = null
            windowManager = null
            onComplete?.invoke(true)
            syncForegroundState()
            return
        }

        onComplete?.let(windowDetachCallbacks::add)
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                finishWindowDetach(success = true)
            }
        }
        detachingWindowView = view
        view.addOnAttachStateChangeListener(attachListener)

        val removed = runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            wm.removeView(view)
            true
        }.getOrElse { throwable ->
            view.removeOnAttachStateChangeListener(attachListener)
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_remove_failed") {
                "Eta assistant overlay removeView failed: type=${throwable.javaClass.simpleName}"
            }
            false
        }
        if (!removed) {
            finishWindowDetach(success = false)
            return
        }

        windowView = null
        windowParams = null
        windowManager = null
        if (!view.isAttachedToWindow) {
            view.removeOnAttachStateChangeListener(attachListener)
            finishWindowDetach(success = true)
        }
    }

    private fun finishWindowDetach(success: Boolean) {
        detachingWindowView = null
        val callbacks = windowDetachCallbacks.toList()
        windowDetachCallbacks.clear()
        callbacks.forEach { callback -> callback(success) }
        syncForegroundState()
    }

    /**
     * 只在「确实需要后台存活」时保持前台态：面板可见，或任务仍在后台执行。
     * 两者都不成立时立刻撤销常驻通知，避免用户离开浮窗后状态栏一直挂着一条提示。
     */
    private fun syncForegroundState() {
        if (!foregroundActive) return
        if (windowView != null || detachingWindowView != null || activeRunId != null) return
        foregroundActive = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    /**
     * 关闭浮窗入口（关闭按钮 / 返回键 / 下拉手势 / 点击遮罩）。
     *
     * 任务仍在执行时只隐藏窗口，运行在后台继续，完成后由灵动岛与通知提示；
     * 没有在执行的任务时才真正关闭服务。要中止任务请用面板上的停止按钮。
     */
    private fun dismissOrContinueInBackground() {
        if (activeRunId != null) {
            hideForForegroundOperation()
            return
        }
        dismissAndStop()
    }

    private fun dismissAndStop() {
        entryGeneration++
        entryCaptureJob?.cancel()
        entryCaptureJob = null
        screenContextAttachment = null
        cancelCurrentRun()
        removeWindow()
        stopSelf()
    }

    private fun openConversation() {
        if (handoffInProgress || activeRunId != null || uiState.messages.isEmpty()) return
        handoffInProgress = true
        AndroidAgentLogger.info("Eta assistant handoff requested")
        updateSoftInput(visible = false)
        val intent = Intent(this, MainActivity::class.java)
            .setAction(ACTION_OPEN_CONVERSATION)
            .putExtra(EXTRA_CONVERSATION_KEY, conversationKey)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        val creatorOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                pendingIntentCreatorBackgroundActivityStartMode =
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            HANDOFF_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions.toBundle(),
        )
        val senderOptions = ActivityOptions.makeBasic().apply {
            pendingIntentBackgroundActivityStartMode =
                if (Build.VERSION.SDK_INT >= 36) {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                } else {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
        }
        runCatching { pendingIntent.send(senderOptions.toBundle()) }
            .onFailure {
                handoffInProgress = false
                AndroidAgentLogger.warn("Eta assistant handoff activity launch failed")
                return
            }
        scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_TIMEOUT_MS)
            if (handoffInProgress) {
                AndroidAgentLogger.warn("Eta assistant handoff timed out waiting for chat")
                handoffInProgress = false
            }
        }
    }

    private fun finishHandoff() {
        if (!handoffInProgress) return
        if (handoffExitRequested) return
        AndroidAgentLogger.info("Eta assistant handoff chat ready")
        handoffExitRequested = true
        scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_EXIT_DURATION_MS)
            handoffInProgress = false
            removeWindow()
            stopSelf()
        }
    }

    internal companion object {
        const val ACTION_SHOW = "io.github.mangi.eta.agent.voice.SHOW"
        const val ACTION_OPEN_CONVERSATION = "io.github.mangi.eta.agent.voice.OPEN_CONVERSATION"
        const val EXTRA_CONVERSATION_KEY = "io.github.mangi.eta.agent.voice.extra.CONVERSATION_KEY"
        /** 外部指定入口态：voice=直接语音聆听，input=直接输入态。缺省时沿用录音权限判定。 */
        const val EXTRA_SOFT_INPUT = "io.github.mangi.eta.agent.voice.extra.SOFT_INPUT"
        const val EXTRA_ENTRY_MODE = "io.github.mangi.eta.agent.voice.extra.ENTRY_MODE"
        const val ENTRY_MODE_VOICE = "voice"
        const val ENTRY_MODE_INPUT = "input"
        private const val ACTION_HANDOFF_READY = "io.github.mangi.eta.agent.voice.HANDOFF_READY"
        private const val HANDOFF_TIMEOUT_MS = 5_000L
        private const val HANDOFF_EXIT_DURATION_MS = 220L
        private const val HANDOFF_REQUEST_CODE = 0x455441
        private const val LEGACY_STOPPED_ERROR = "已停止"
        private const val SYNTHETIC_STOPPED = "eta_status:stopped"
        private const val SYNTHETIC_RUNTIME_FAILED = "eta_status:runtime_failed"
        private const val FOREGROUND_DISMISS_TIMEOUT_MS = 2_000L
        internal const val FRESH_ENTRY_COALESCE_WINDOW_MS = 5_000L
        private const val WAKE_CHANNEL = "eta_assistant_overlay_wake"
        private const val WAKE_NOTIFICATION_ID = 0x45544F
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var activeService: EtaAssistantOverlayService? = null

        /** 只接受 voice / input 两个白名单值，其余（含大小写、空白差异）一律视为未指定。 */
        internal fun normalizeEntryMode(raw: String?): String? =
            when (raw?.trim()?.lowercase()) {
                ENTRY_MODE_VOICE -> ENTRY_MODE_VOICE
                ENTRY_MODE_INPUT -> ENTRY_MODE_INPUT
                else -> null
            }

        private fun ensureWakeChannel(context: Context, manager: NotificationManager) {
            if (manager.getNotificationChannel(WAKE_CHANNEL) != null) return
            val channel = NotificationChannel(
                WAKE_CHANNEL,
                context.getString(R.string.voice_interaction_service_label),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            manager.createNotificationChannel(channel)
        }

        private fun wakeNotification(context: Context): Notification {
            val contentIntent = PendingIntent.getActivity(
                context,
                HANDOFF_REQUEST_CODE,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return Notification.Builder(context, WAKE_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.voice_interaction_service_label))
                .setContentText(context.getString(R.string.voice_overlay_foreground_notice))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .build()
        }

        fun hasFreshVisibleEntry(nowUptimeMs: Long = SystemClock.uptimeMillis()): Boolean =
            activeService?.isFreshVisibleEntry(nowUptimeMs) == true

        internal fun shouldCoalesceFreshEntry(
            hasWindow: Boolean,
            isDetaching: Boolean,
            isDismissing: Boolean,
            hiddenForForegroundOperation: Boolean,
            handoffInProgress: Boolean,
            handoffExitRequested: Boolean,
            hasActiveRun: Boolean,
            hasMessages: Boolean,
            entryShownUptimeMs: Long,
            nowUptimeMs: Long,
            coalesceWindowMs: Long = FRESH_ENTRY_COALESCE_WINDOW_MS,
        ): Boolean {
            if (!hasWindow || isDetaching || isDismissing) return false
            if (hiddenForForegroundOperation || handoffInProgress || handoffExitRequested) return false
            if (hasActiveRun || hasMessages) return false
            if (entryShownUptimeMs <= 0L) return false
            return nowUptimeMs - entryShownUptimeMs in 0L..coalesceWindowMs
        }

        /**
         * Eta 自己拥有入口浮层，直接关闭并等待具体 View detach；不能按包名猜测，
         * 因为入口、Runtime 与结果浮层都属于同一个包。
         */
        fun dismissForForegroundOperation(context: Context): Boolean {
            val service = activeService
            if (service == null) {
                EtaVoiceInteractionSession.requestHideForForegroundOperation(context)
                return true
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                service.hideForForegroundOperation()
                return service.windowView == null && service.detachingWindowView == null
            }

            val completed = CountDownLatch(1)
            val dismissed = AtomicBoolean(false)
            mainHandler.post {
                val current = activeService
                if (current == null) {
                    EtaVoiceInteractionSession.requestHideForForegroundOperation(context)
                    dismissed.set(true)
                    completed.countDown()
                } else if (current !== service) {
                    completed.countDown()
                } else {
                    current.hideForForegroundOperation { success ->
                        dismissed.set(success)
                        completed.countDown()
                    }
                }
            }
            return try {
                completed.await(FOREGROUND_DISMISS_TIMEOUT_MS, TimeUnit.MILLISECONDS) &&
                    dismissed.get()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
        }

        fun show(context: Context, softInput: Boolean = false) {
            requestWake(context = context, softInput = softInput)
        }

        /**
         * 统一的外部唤起通道。
         *
         * Android 8+ 在 App 处于后台时只允许 `startForegroundService`，因此这里不再直接用
         * `startService`：服务在 onCreate/onStartCommand 会同步完成一次 `startForeground`，
         * 既满足系统的 5 秒通知要求，也让 ShortX / Tasker / adb 在任意时刻都能拉起浮窗。
         *
         * @param entryMode 只接受 [ENTRY_MODE_VOICE] / [ENTRY_MODE_INPUT]，其他值按未指定处理。
         */
        fun requestWake(
            context: Context,
            entryMode: String? = null,
            softInput: Boolean = false,
            conversationKey: String? = null,
        ) {
            val app = context.applicationContext
            val intent = Intent(app, EtaAssistantOverlayService::class.java)
                .setAction(ACTION_SHOW)
                .apply {
                    if (softInput) putExtra(EXTRA_SOFT_INPUT, true)
                    normalizeEntryMode(entryMode)?.let { putExtra(EXTRA_ENTRY_MODE, it) }
                    conversationKey?.takeIf { it.isNotBlank() }
                        ?.let { putExtra(EXTRA_CONVERSATION_KEY, it) }
                }
            try {
                // 已经确认前台化失败时不要再用 startForegroundService：
                // 那样系统会在 5 秒后抛 ForegroundServiceDidNotStartInTimeException 直接杀掉进程。
                if (activeService?.foregroundRejected == true) {
                    app.startService(intent)
                } else {
                    app.startForegroundService(intent)
                }
            } catch (failure: RuntimeException) {
                // 系统拒绝（后台启动配额、被厂商拦截）时只记日志：绝不让调用方崩溃。
                AndroidAgentLogger.warnThrottled("eta_assistant_overlay_start_rejected") {
                    "Eta assistant overlay start rejected: type=${failure.javaClass.simpleName}"
                }
            }
        }

        fun isServiceActive(): Boolean = activeService != null
        fun pauseForAttachmentPicker() {
            mainHandler.post {
                activeService?.pauseWindowForPicker()
            }
        }

        fun resumeFromAttachmentPicker() {
            mainHandler.post {
                activeService?.resumeWindowFromPicker()
            }
        }


        fun dismiss(context: Context) {
            context.applicationContext.stopService(
                Intent(context.applicationContext, EtaAssistantOverlayService::class.java),
            )
        }

        fun notifyHandoffReady(context: Context) {
            context.applicationContext.startService(
                Intent(context.applicationContext, EtaAssistantOverlayService::class.java)
                    .setAction(ACTION_HANDOFF_READY),
            )
        }
    }
}

private data class EtaScreenContextAttachment(
    val image: AgentModelClient.ModelImage,
    val previewDataUrl: String,
)

/** 仅允许浮窗内的外部网页链接跳转，并显式附加 `FLAG_ACTIVITY_NEW_TASK` 适配 Service Context（12441a82）。 */
internal fun buildOverlayWebUriIntent(rawUri: String): Intent? {
    val normalized = rawUri.trim()
    if (normalized.isEmpty()) return null
    val uri = runCatching { Uri.parse(normalized) }.getOrNull() ?: return null
    val scheme = uri.scheme.orEmpty()
    if (!scheme.equals("https", ignoreCase = true) && !scheme.equals("http", ignoreCase = true)) {
        return null
    }
    if (uri.host.isNullOrBlank()) return null
    return Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal class AssistantOverlayUriHandler(
    private val startActivity: (Intent) -> Unit,
    private val onOpened: () -> Unit,
    private val onFailed: (Throwable) -> Unit = {},
) : UriHandler {
    override fun openUri(uri: String) {
        val intent = buildOverlayWebUriIntent(uri) ?: return
        runCatching { startActivity(intent) }
            .onSuccess { onOpened() }
            .onFailure(onFailed)
    }
}
