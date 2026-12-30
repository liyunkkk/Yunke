package io.github.mangi.eta.agent.voice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.mangi.eta.agent.voice.ui.filterAssistantTextContextMenuComponents
import io.github.mangi.eta.agent.voice.ui.rememberAssistantTextContextMenuToolbarProvider
import io.github.mangi.eta.agent.voice.ui.rememberCalmDisplayMessages
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CancelPresentation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.rememberChatVoiceController
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.voice.VoiceEntryMode
import io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig
import io.github.mangi.eta.agent.voice.VoiceModeController
import io.github.mangi.eta.agent.voice.VoiceModeState
import io.github.mangi.eta.R
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.ui.components.AgentChatInputBar
import io.github.mangi.eta.ui.components.EtaDropdownMenu
import io.github.mangi.eta.ui.components.AgentConversationMessages
import io.github.mangi.eta.ui.components.LiquidGlassInkDark
import io.github.mangi.eta.ui.components.LiquidGlassInkLight
import io.github.mangi.eta.ui.components.LiquidGlassInkSecondaryDark
import io.github.mangi.eta.ui.components.LiquidGlassInkSecondaryLight
import io.github.mangi.eta.ui.components.VoiceControlCapsule
import io.github.mangi.eta.ui.components.VoiceReplyCard
import io.github.mangi.eta.ui.components.isLiquidGlassDark
import io.github.mangi.eta.ui.components.liquidGlassSurface
import io.github.mangi.eta.ui.components.voiceReplyPhaseLabel
import io.github.mangi.eta.ui.app.AgentConversationRevisionReducer
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.components.rememberDataUrlBitmap
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlin.math.ceil
import kotlin.math.max
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class EtaVoicePhase {
    READY,
    PROCESSING,
    ERROR,
}

internal data class AssistantConversationItem(
    val id: String,
    val title: String,
    val updatedAt: Long = 0L,
    val isCurrent: Boolean = false,
)

internal data class EtaVoiceUiState(
    val messages: List<AgentChatMessageUi> = emptyList(),
    val phase: EtaVoicePhase = EtaVoicePhase.READY,
    val status: EtaVoiceStatus = EtaVoiceStatus.InputRequest,
    val screenContext: EtaScreenContextUiState = EtaScreenContextUiState(),
    val conversationId: String? = null,
    val conversationTitle: String = "",
    val historyConversations: List<AssistantConversationItem> = emptyList(),
    val isHistoryMenuVisible: Boolean = false,
    val pendingImages: List<PendingImageUi> = emptyList(),
    val pendingFileReferences: List<PendingFileReferenceUi> = emptyList(),
    val modelPickerState: AgentModelPickerUiState = AgentModelPickerUiState(),
    val reasoningEffort: ReasoningEffort = ReasoningEffort.OFF,
    val availableReasoningEfforts: List<ReasoningEffort> = emptyList(),
    val messageEdit: MessageEditUiState? = null,
)

/** 浮窗内的消息改写目标：删除/重新生成前先弹同款下拉确认。 */
internal data class OverlayMessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
)

internal sealed interface EtaVoiceStatus {
    data object InputRequest : EtaVoiceStatus
    data object WaitingForAnswer : EtaVoiceStatus
    data object Reasoning : EtaVoiceStatus
    data object Completed : EtaVoiceStatus
    data class RunningTool(val name: String) : EtaVoiceStatus
    data class Failed(val detail: String?) : EtaVoiceStatus
    data object Stopped : EtaVoiceStatus
}

internal enum class EtaScreenContextPhase {
    CAPTURING,
    AVAILABLE,
    UNAVAILABLE,
    CONSUMED,
}

internal data class EtaScreenContextUiState(
    val phase: EtaScreenContextPhase = EtaScreenContextPhase.CONSUMED,
    val previewDataUrl: String? = null,
    val selected: Boolean = false,
)

internal object EtaScreenContextStateReducer {
    fun select(
        state: EtaScreenContextUiState,
        enabled: Boolean,
        hasAttachment: Boolean,
    ): EtaScreenContextUiState =
        if (enabled && hasAttachment && state.phase == EtaScreenContextPhase.AVAILABLE) {
            state.copy(selected = true)
        } else {
            state
        }

    fun remove(
        state: EtaScreenContextUiState,
        enabled: Boolean,
    ): EtaScreenContextUiState =
        if (enabled && state.selected) state.copy(selected = false) else state

    fun consume(): EtaScreenContextUiState = EtaScreenContextUiState(
        phase = EtaScreenContextPhase.CONSUMED,
    )
}

private data class EtaVoicePanelColors(
    val content: Color,
    val contentGradientEnd: Color,
    val borderHighlight: Color,
    val input: Color,
    val inputPrimary: Color,
    val inputSecondary: Color,
    val inputTertiary: Color,
    val tertiary: Color,
    val scrim: Color,
)

@Composable
private fun rememberEtaVoicePanelColors(): EtaVoicePanelColors {
    val dark = isLiquidGlassDark()
    return remember(dark) {
        if (dark) {
            EtaVoicePanelColors(
                content = Color(0xD41B1D23),
                contentGradientEnd = Color(0xC914161B),
                borderHighlight = Color(0x52FFFFFF),
                input = Color(0x78202228),
                inputPrimary = LiquidGlassInkDark,
                inputSecondary = LiquidGlassInkSecondaryDark,
                inputTertiary = Color(0x7A9AA0AE),
                tertiary = Color(0x47FFFFFF),
                scrim = Color(0x3A000000),
            )
        } else {
            EtaVoicePanelColors(
                content = Color(0xCCFFFFFF),
                contentGradientEnd = Color(0xB8FFFFFF),
                borderHighlight = Color(0xF0FFFFFF),
                input = Color(0x88FFFFFF),
                inputPrimary = LiquidGlassInkLight,
                inputSecondary = LiquidGlassInkSecondaryLight,
                inputTertiary = Color(0x66282E3A),
                tertiary = Color(0x3814171F),
                scrim = Color(0x16000000),
            )
        }
    }
}

@Composable
internal fun EtaVoicePanel(
    state: EtaVoiceUiState,
    input: String,
    inputFocusRequestKey: Int,
    canOpenConversation: Boolean,
    exitRequested: Boolean,
    onScreenContextSelect: () -> Unit,
    onScreenContextRemove: () -> Unit,
    onScreenTranslation: () -> Unit,
    onToggleHistoryMenu: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    onModelSelected: (String, String) -> Unit,
    onSubmit: (String) -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onKeyboard: () -> Unit,
    onOpenConversation: () -> Unit,
    onAttachImage: (String) -> Unit,
    onAttachVideo: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onAssistantSelected: (String) -> Unit,
    onEditAssistant: (String) -> Unit,
    messageLaterTurnCount: (String) -> Int?,
    onEditMessage: (String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    history: List<AgentModelClient.ConversationMessage>,
    autoCompressEnabled: Boolean,
    assistantId: String,
    voiceMode: Boolean = false,
    voiceNotice: String? = null,
    onQuestionDraftChanged: (String, String, io.github.mangi.eta.agent.question.AgentQuestionAnswer) -> Unit,
    onSubmitQuestionAnswer: (String, String) -> Unit,
) {
    val colors = rememberEtaVoicePanelColors()
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    // 浮窗语音态：控制器提升到面板根部，供四周波纹与声波共用。
    val voiceController = rememberChatVoiceController(state.conversationId, onSubmit)
    val voiceState by voiceController.state.collectAsState()
    val voiceLevel by voiceController.level.collectAsState()
    val voiceConfig by DoubaoVoiceConfig.state.collectAsState()
    // 浮条也支持三种模式（用户要求与输入框一致）：记录上次选择，按策略解析出本次实际使用的模式。
    var voiceEntryRaw by remember {
        mutableStateOf(Prefs.getString(Prefs.Keys.AGENT_VOICE_LAST_ENTRY))
    }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(Unit) { DoubaoVoiceConfig.load(appContext) }
    val voiceModes = io.github.mangi.eta.agent.voice.VoiceEntryPolicy.modes(voiceConfig)
    val voiceEntry = io.github.mangi.eta.agent.voice.VoiceEntryPolicy
        .directMode(voiceConfig, voiceEntryRaw)
        ?: VoiceEntryMode.UNIVERSAL
    val voiceUsable = remember(voiceConfig, voiceEntry) {
        if (voiceEntry == VoiceEntryMode.DOUBAO_DUPLEX) true
        else SpeechInputSession.ready(voiceEntry)
    }
    val voiceFeedback = voiceState.error ?: voiceNotice
        ?: if (voiceMode && !voiceUsable) stringResource(R.string.voice_speech_unavailable) else null
    // 浮窗会话切换（语音态下点历史按钮）同样要重启聆听：controller 内部会在
    // conversationId 变化时 stop()，这里跟着把语音态重新拉起来，避免「假聆听」。
    LaunchedEffect(voiceMode, state.conversationId, voiceEntry) {
        if (voiceMode) voiceController.start(voiceEntry) else voiceController.stop()
    }
    // 浮窗侧把消息流喂给语音控制器：主界面在 AgentChatBody 里做同一件事；
    // 浮窗此前从未调用 updateChat，导致 voiceState.reply 恒为空（语音态看不到回复）。
    LaunchedEffect(state.messages, state.phase) {
        val last = state.messages.filterIsInstance<AgentMessageUi>().lastOrNull()
        voiceController.updateChat(
            VoiceChatSnapshot(
                isStreaming = state.phase == EtaVoicePhase.PROCESSING,
                lastAgentId = last?.id,
                lastAgentText = last?.content.orEmpty(),
            ),
        )
    }
    val entryProgress = remember { Animatable(0f) }
    val scrimProgress = remember { Animatable(0f) }
    val exitAlpha by animateFloatAsState(
        targetValue = if (exitRequested) 0f else 1f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "assistant_exit",
    )

    LaunchedEffect(Unit) {
        launch { entryProgress.animateTo(1f, tween(160, easing = LinearOutSlowInEasing)) }
        delay(180)
        scrimProgress.animateTo(1f, tween(280, easing = LinearOutSlowInEasing))
    }

    LaunchedEffect(inputFocusRequestKey) {
        if (inputFocusRequestKey >= 0 && state.phase != EtaVoicePhase.PROCESSING) {
            delay(120)
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    // 上游14划词工具栏：浮窗自有文本选择菜单（复制/全选），退出时取消。
    val textMenuProvider = rememberAssistantTextContextMenuToolbarProvider()
    var rootCoordinates by remember {
        mutableStateOf<LayoutCoordinates?>(null, policy = neverEqualPolicy())
    }
    LaunchedEffect(exitRequested) {
        if (exitRequested) textMenuProvider.cancel()
    }
    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides textMenuProvider) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .filterAssistantTextContextMenuComponents()
            .onGloballyPositioned { rootCoordinates = it }
            .graphicsLayer { alpha = exitAlpha }
            // 仅保留极轻中性暗角，无任何紫蓝底雾，完整透出下层模糊桌面色彩。
            .drawBehind {
                val scrimAlpha = if (voiceMode) colors.scrim.alpha * 0.45f else colors.scrim.alpha
                drawRect(colors.scrim.copy(alpha = scrimAlpha * scrimProgress.value))
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )

        EtaAssistantEdgeGlow(
            active = voiceState.active && !exitRequested,
        )
        EtaAssistantWave(
            active = voiceState.active && !exitRequested,
            level = { voiceLevel },
            modifier = Modifier.align(Alignment.BottomCenter),
        )


        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = entryProgress.value
                    translationY = (1f - entryProgress.value) * with(density) { 18.dp.toPx() }
                },
        ) {
            val imeBottom = WindowInsets.ime.getBottom(density)
            val navigationBottom = WindowInsets.navigationBars.getBottom(density)
            val statusTop = WindowInsets.statusBars.getTop(density)
            val bottomInset = max(imeBottom, navigationBottom)
            val imeOverlap = (imeBottom - navigationBottom).coerceAtLeast(0)
            val maxContentHeightPx = with(density) {
                (maxHeight - 88.dp).toPx() - statusTop - navigationBottom
            }.coerceAtLeast(with(density) { 220.dp.toPx() })

            AssistantTopGlassPill(
                visible = !voiceMode,
                hasMessages = state.messages.isNotEmpty(),
                screenContext = state.screenContext,
                canOpenConversation = canOpenConversation,
                onClick = {
                    when {
                        state.messages.isNotEmpty() && canOpenConversation -> onOpenConversation()
                        state.messages.isEmpty() &&
                            state.screenContext.phase == EtaScreenContextPhase.AVAILABLE &&
                            !state.screenContext.selected -> onScreenContextSelect()
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = with(density) { statusTop.toDp() } + 10.dp),
            )
            AssistantPanel(
                voiceMode = voiceMode,
                voiceEntry = voiceEntry,
                voiceModes = voiceModes,
                onSelectVoiceMode = { mode ->
                    Prefs.putString(Prefs.Keys.AGENT_VOICE_LAST_ENTRY, mode.wireValue)
                    voiceEntryRaw = mode.wireValue
                },
                voiceController = voiceController,
                voiceState = voiceState,
                voiceFeedback = voiceFeedback,
                state = state,
                input = input,
                colors = colors,
                focusRequester = focusRequester,
                canOpenConversation = canOpenConversation,
                baseContentHeightPx = assistantBaseHeightPx(
                    messages = state.messages,
                    maxHeightPx = maxContentHeightPx,
                    density = density.density,
                ),
                maxContentHeightPx = maxContentHeightPx,
                bottomInsetPx = bottomInset,
                imeOverlapPx = imeOverlap,
                onScreenContextSelect = onScreenContextSelect,
                onScreenContextRemove = onScreenContextRemove,
                onScreenTranslation = onScreenTranslation,
                onToggleHistoryMenu = onToggleHistoryMenu,
                onSelectConversation = onSelectConversation,
                onNewConversation = onNewConversation,
                onDeleteConversation = onDeleteConversation,
                onModelSelected = onModelSelected,
                onSubmit = { text ->
                    keyboard?.hide()
                    onSubmit(text)
                },
                onStop = onStop,
                onClose = onClose,
                onKeyboard = onKeyboard,
                onOpenConversation = onOpenConversation,
                onAttachImage = onAttachImage,
                onAttachVideo = onAttachVideo,
                onRemoveImage = onRemoveImage,
                onAttachFiles = onAttachFiles,
                onAttachFolder = onAttachFolder,
                onAttachFilePath = onAttachFilePath,
                onRemoveFileReference = onRemoveFileReference,
                onReasoningEffortChange = onReasoningEffortChange,
                onAssistantSelected = onAssistantSelected,
                onEditAssistant = onEditAssistant,
                messageLaterTurnCount = messageLaterTurnCount,
                onEditMessage = onEditMessage,
                onDeleteMessage = onDeleteMessage,
                onRegenerateMessage = onRegenerateMessage,
                onCancelMessageEdit = onCancelMessageEdit,
                history = history,
                autoCompressEnabled = autoCompressEnabled,
                assistantId = assistantId,
                onQuestionDraftChanged = onQuestionDraftChanged,
                onSubmitQuestionAnswer = onSubmitQuestionAnswer,
            )
        }
        textMenuProvider.Overlay(
            anchorCoordinates = { rootCoordinates },
            modifier = Modifier.fillMaxSize(),
        )
    }
    }
}

@Composable
private fun BoxScope.AssistantPanel(
    state: EtaVoiceUiState,
    input: String,
    colors: EtaVoicePanelColors,
    focusRequester: FocusRequester,
    canOpenConversation: Boolean,
    baseContentHeightPx: Float,
    maxContentHeightPx: Float,
    bottomInsetPx: Int,
    imeOverlapPx: Int,
    onScreenContextSelect: () -> Unit,
    onScreenContextRemove: () -> Unit,
    onScreenTranslation: () -> Unit,
    onToggleHistoryMenu: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    onModelSelected: (String, String) -> Unit,
    onSubmit: (String) -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onKeyboard: () -> Unit,
    onOpenConversation: () -> Unit,
    onAttachImage: (String) -> Unit,
    onAttachVideo: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onAssistantSelected: (String) -> Unit,
    onEditAssistant: (String) -> Unit,
    messageLaterTurnCount: (String) -> Int?,
    onEditMessage: (String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    history: List<AgentModelClient.ConversationMessage>,
    autoCompressEnabled: Boolean,
    assistantId: String,
    voiceMode: Boolean = false,
    voiceEntry: VoiceEntryMode? = null,
    voiceModes: List<VoiceEntryMode> = emptyList(),
    onSelectVoiceMode: (VoiceEntryMode) -> Unit = {},
    voiceController: VoiceModeController,
    voiceState: VoiceModeState,
    voiceFeedback: String? = null,
    onQuestionDraftChanged: (String, String, io.github.mangi.eta.agent.question.AgentQuestionAnswer) -> Unit,
    onSubmitQuestionAnswer: (String, String) -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var settledHeightPx by remember { mutableFloatStateOf(baseContentHeightPx) }
    var draggedHeightPx by remember { mutableStateOf<Float?>(null) }
    var dismissPullPx by remember { mutableFloatStateOf(0f) }
    var handoffPullPx by remember { mutableFloatStateOf(0f) }
    var directHandoffPullPx by remember { mutableFloatStateOf(0f) }
    var thresholdHapticSent by remember { mutableStateOf(false) }
    var handoffRunning by remember { mutableStateOf(false) }
    var keepBottomAnchored by remember { mutableStateOf(true) }
    var messageDeleteTarget by remember { mutableStateOf<OverlayMessageMutationTarget?>(null) }
    var messageRegenerateTarget by remember { mutableStateOf<OverlayMessageMutationTarget?>(null) }
    val handoffThresholdPx = with(density) { 72.dp.toPx() }
    val directHandoffThresholdPx = with(density) { 48.dp.toPx() }
    val dismissThresholdPx = with(density) { 92.dp.toPx() }
    val handoffVelocityPx = with(density) { 900.dp.toPx() }
    // 面板态底栏与输入栏共用同一个语音控制器（浮窗为 Service，LocalContext/LocalLifecycleOwner 均可用）。

    // 语音态下按「无消息」处理：面板高度与背景均收到 0，只留波纹与底部入口。
    val hasMessages = state.messages.isNotEmpty() && !voiceMode
    // 语音态只留波纹 + 聆听提示 + 圆按钮，建议气泡不在其中（与语音态裁决一致）。
    val showSuggestions = state.messages.isEmpty() && !voiceMode
    val targetHeightPx = if (hasMessages) {
        settledHeightPx.coerceIn(baseContentHeightPx, maxContentHeightPx)
    } else {
        0f
    }
    val animatedHeightPx by animateFloatAsState(
        targetValue = targetHeightPx,
        animationSpec = folmeSpring(damping = 1.0f, response = 0.38f),
        label = "assistant_content_height",
    )
    val sheetBackgroundAlpha = animateFloatAsState(
        targetValue = if (hasMessages) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = LinearOutSlowInEasing),
        label = "assistant_sheet_background",
    )
    val messageRevealProgress = animateFloatAsState(
        targetValue = if (hasMessages) 1f else 0f,
        animationSpec = if (hasMessages) {
            tween(durationMillis = 180, delayMillis = 50, easing = LinearOutSlowInEasing)
        } else {
            tween(durationMillis = 100, easing = FastOutSlowInEasing)
        },
        label = "assistant_message_reveal",
    )
    val currentAnimatedHeight = rememberUpdatedState(animatedHeightPx)
    val sheetHeightPx = draggedHeightPx ?: animatedHeightPx
    // 输入栏（含附件/推理/助手/模型/发送）是 sheet 之下固定占位的一层。
    // 消息区必须为它预留高度，否则 IME 弹出时输入栏会被消息区顶出可视区。
    val composerReservedHeightPx = with(density) {
        val base = 136.dp
        val historyExtra = if (state.isHistoryMenuVisible) 180.dp else 0.dp
        (base + historyExtra).toPx()
    }
    val maxAvailableForSheetPx = (
        maxContentHeightPx - imeOverlapPx - composerReservedHeightPx
        ).coerceAtLeast(0f)
    val visibleSheetHeightPx = sheetHeightPx.coerceAtMost(maxAvailableForSheetPx)
    val nearFullscreen = sheetHeightPx >= maxContentHeightPx * 0.88f
    val handoffReady = canOpenConversation && nearFullscreen &&
        (handoffPullPx >= handoffThresholdPx ||
            directHandoffPullPx >= directHandoffThresholdPx)
    val sheetTranslationPx = dismissPullPx * 0.28f - handoffPullPx.coerceAtMost(
        with(density) { 28.dp.toPx() },
    ) * 0.12f

    LaunchedEffect(hasMessages, baseContentHeightPx, maxContentHeightPx) {
        settledHeightPx = if (hasMessages) {
            settledHeightPx.coerceIn(baseContentHeightPx, maxContentHeightPx)
        } else {
            0f
        }
    }
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) keepBottomAnchored = true
    }
    LaunchedEffect(handoffReady) {
        if (handoffReady && !thresholdHapticSent) {
            thresholdHapticSent = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!handoffReady) {
            thresholdHapticSent = false
        }
    }

    fun triggerHandoff() {
        if (handoffRunning || !canOpenConversation) return
        handoffRunning = true
        settledHeightPx = maxContentHeightPx
        draggedHeightPx = null
        scope.launch {
            delay(120)
            onOpenConversation()
        }
    }

    fun dragBy(deltaY: Float): Float {
        if (handoffRunning || state.messages.isEmpty()) return 0f
        val current = draggedHeightPx ?: currentAnimatedHeight.value
        val requested = current - deltaY
        return when {
            requested > maxContentHeightPx -> {
                draggedHeightPx = maxContentHeightPx
                if (deltaY < 0f) handoffPullPx += -deltaY
                deltaY
            }
            requested < baseContentHeightPx -> {
                draggedHeightPx = baseContentHeightPx
                if (deltaY > 0f) dismissPullPx += deltaY
                deltaY
            }
            else -> {
                draggedHeightPx = requested
                dismissPullPx = 0f
                handoffPullPx = 0f
                deltaY
            }
        }
    }

    fun finishDrag(velocityY: Float = 0f) {
        val current = draggedHeightPx ?: currentAnimatedHeight.value
        when {
            dismissPullPx >= dismissThresholdPx -> onClose()
            canOpenConversation && current >= maxContentHeightPx * 0.88f &&
                (handoffReady || velocityY <= -handoffVelocityPx) -> triggerHandoff()
            else -> {
                val medium = baseContentHeightPx +
                    (maxContentHeightPx - baseContentHeightPx) * 0.58f
                val anchors = floatArrayOf(baseContentHeightPx, medium, maxContentHeightPx)
                settledHeightPx = anchors.minBy { kotlin.math.abs(it - current) }
                draggedHeightPx = null
                dismissPullPx = 0f
                handoffPullPx = 0f
            }
        }
    }

    val bottomInset = with(density) { bottomInsetPx.toDp() }
    val messageRevealOffsetPx = with(density) { 12.dp.toPx() }
    val darkSheet = isLiquidGlassDark()
    // 上游14新版形态：悬空回复卡片（四角28dp）+ 底部独立输入胶囊，
    // 卡片与胶囊之间留缝透出下层 App；语音态容器不变。
    val cardCornerDp = 28.dp
    val cardShape = RoundedCornerShape(cardCornerDp)
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .offset(y = with(density) { sheetTranslationPx.toDp() }),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                // 吸收卡片内的空白点击，避免穿透到 scrim 触发 onClose 关掉浮窗。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .drawBehind {
                val bgAlpha = sheetBackgroundAlpha.value
                if (bgAlpha <= 0.001f) return@drawBehind
                val glassBrush = Brush.verticalGradient(
                    0.0f to colors.content.copy(alpha = colors.content.alpha * bgAlpha),
                    0.56f to colors.contentGradientEnd.copy(alpha = colors.contentGradientEnd.alpha * bgAlpha),
                    1.0f to (if (darkSheet) Color(0xD217191E) else Color(0xC6FFFFFF)).copy(
                        alpha = (if (darkSheet) 0.84f else 0.78f) * bgAlpha,
                    ),
                )
                drawRect(brush = glassBrush)

                // 顶部无色液态玻璃镜面弧光
                val specHeight = (size.height * 0.22f).coerceAtLeast(44.dp.toPx())
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (if (darkSheet) 0.14f else 0.38f) * bgAlpha),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = specHeight,
                    ),
                    size = Size(size.width, specHeight),
                )

                // 四角折射亮边（悬空卡片全圆角）
                val cornerPx = cardCornerDp.toPx()
                val strokePx = 1.2.dp.toPx()
                val rimBrush = Brush.verticalGradient(
                    0.0f to colors.borderHighlight.copy(alpha = colors.borderHighlight.alpha * bgAlpha),
                    0.35f to colors.borderHighlight.copy(alpha = colors.borderHighlight.alpha * 0.40f * bgAlpha),
                    1.0f to Color.Transparent,
                    startY = 0f,
                    endY = size.height * 0.72f,
                )
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { visibleSheetHeightPx.toDp() }),
            ) {
            DragHandle(
                colors = colors,
                modifier = Modifier.pointerInput(baseContentHeightPx, maxContentHeightPx) {
                    detectVerticalDragGestures(
                        onDragStart = { draggedHeightPx = currentAnimatedHeight.value },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragBy(dragAmount)
                        },
                        onDragEnd = { finishDrag() },
                        onDragCancel = { finishDrag() },
                    )
                },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        alpha = messageRevealProgress.value
                        translationY = (1f - messageRevealProgress.value) * messageRevealOffsetPx
                    },
            ) {
                if (hasMessages) {
                    AgentConversationMessages(
                        // 编辑某条消息时只显示到它为止，与本体 AgentChatBody 同一口径；
                        // 流式文本先过上游14 CalmStream 分拍提交，避免逐字抖动长高。
                        visibleMessages = AgentConversationRevisionReducer.visibleMessagesForEdit(
                            rememberCalmDisplayMessages(
                                messages = state.messages,
                                isStreaming = state.phase == EtaVoicePhase.PROCESSING,
                            ),
                            state.messageEdit?.targetMessageId,
                        ),
                        scrollState = listState,
                        isStreaming = state.phase == EtaVoicePhase.PROCESSING,
                        bottomInset = 8.dp,
                        keepBottomAnchored = keepBottomAnchored,
                        onBottomAnchorChanged = { keepBottomAnchored = it },
                        onEditMessage = onEditMessage,
                        onDeleteMessage = { id ->
                            messageLaterTurnCount(id)?.let { count ->
                                messageDeleteTarget = OverlayMessageMutationTarget(id, count)
                            }
                        },
                        onRegenerateMessage = { id ->
                            when (val count = messageLaterTurnCount(id)) {
                                null -> Unit
                                0 -> onRegenerateMessage(id)
                                else -> messageRegenerateTarget =
                                    OverlayMessageMutationTarget(id, count)
                            }
                        },
                        // 浮窗沿用本体同一套操作栏；分支按钮按裁决不接（branchEnabled 保持 false）。
                        messageActionsEnabled = state.phase != EtaVoicePhase.PROCESSING,
                        editTargetMessageId = state.messageEdit?.targetMessageId,
                        onQuestionDraftChanged = onQuestionDraftChanged,
                        onSubmitQuestionAnswer = onSubmitQuestionAnswer,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // 浮窗没有 Activity token，本体那套 WindowDialog 会抛 BadTokenException；
                // 这里用与浮窗其它菜单同款的下拉弹层做二次确认。
                val mutationTarget = messageDeleteTarget ?: messageRegenerateTarget
                if (mutationTarget != null) {
                    val isDelete = messageDeleteTarget != null
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        EtaDropdownMenu(
                            expanded = true,
                            onDismissRequest = {
                                messageDeleteTarget = null
                                messageRegenerateTarget = null
                            },
                            // 按裁决固定居中：不跟随具体按钮，始终落在消息区正中。
                            centerOnAnchor = true,
                            minWidth = 0.dp,
                            focusable = false,
                        ) {
                            Text(
                                text = stringResource(
                                    if (isDelete) {
                                        R.string.conversation_delete_message_title
                                    } else {
                                        R.string.conversation_regenerate_title
                                    },
                                ),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.inputPrimary,
                                modifier = Modifier.padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = 4.dp,
                                    bottom = 2.dp,
                                ),
                            )
                            Text(
                                text = if (isDelete) {
                                    if (mutationTarget.laterTurnCount == 0) {
                                        stringResource(R.string.conversation_delete_message_body)
                                    } else {
                                        pluralStringResource(
                                            R.plurals.conversation_delete_later_turns,
                                            mutationTarget.laterTurnCount,
                                            mutationTarget.laterTurnCount,
                                        )
                                    }
                                } else {
                                    if (mutationTarget.laterTurnCount == 0) {
                                        stringResource(R.string.conversation_regenerate_current_turn)
                                    } else {
                                        pluralStringResource(
                                            R.plurals.conversation_regenerate_later_turns,
                                            mutationTarget.laterTurnCount,
                                            mutationTarget.laterTurnCount,
                                        )
                                    }
                                },
                                fontSize = 12.sp,
                                color = colors.inputSecondary,
                                modifier = Modifier.padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    bottom = 4.dp,
                                ),
                            )
                            DropdownMenuItem(
                                modifier = Modifier.height(40.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                text = {
                                    Text(
                                        text = stringResource(R.string.action_cancel),
                                        fontSize = 14.sp,
                                        color = colors.inputPrimary,
                                    )
                                },
                                onClick = {
                                    messageDeleteTarget = null
                                    messageRegenerateTarget = null
                                },
                            )
                            DropdownMenuItem(
                                modifier = Modifier.height(40.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                text = {
                                    Text(
                                        text = stringResource(
                                            if (isDelete) {
                                                R.string.action_delete
                                            } else {
                                                R.string.action_regenerate
                                            },
                                        ),
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    val id = mutationTarget.messageId
                                    messageDeleteTarget = null
                                    messageRegenerateTarget = null
                                    if (isDelete) onDeleteMessage(id) else onRegenerateMessage(id)
                                },
                            )
                        }
                    }
                }
            }
            }
        }
        if (hasMessages) Spacer(Modifier.height(10.dp))
        AnimatedVisibility(
            visible = state.isHistoryMenuVisible,
            enter = fadeIn(tween(180, easing = LinearOutSlowInEasing)) +
                slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 4 },
            exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { it / 4 },
        ) {
            AssistantHistorySheet(
                state = state,
                colors = colors,
                onSelectConversation = onSelectConversation,
                onNewConversation = onNewConversation,
                onDeleteConversation = onDeleteConversation,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        EtaAssistantSuggestions(
            onSuggestionClick = onSubmit,
            visible = showSuggestions,
            keyboardVisible = imeOverlapPx > 0,
        )
        AssistantComposer(
            voiceMode = voiceMode,
            voiceEntry = voiceEntry,
            voiceModes = voiceModes,
            onSelectVoiceMode = onSelectVoiceMode,
            voiceFeedback = voiceFeedback,
            onKeyboard = onKeyboard,
            state = state,
            input = input,
            colors = colors,
            focusRequester = focusRequester,
            onScreenContextSelect = onScreenContextSelect,
            onScreenContextRemove = onScreenContextRemove,
            onScreenTranslation = onScreenTranslation,
            onToggleHistoryMenu = onToggleHistoryMenu,
            onNewConversation = onNewConversation,
            onModelSelected = onModelSelected,
            onSubmit = onSubmit,
            onStop = onStop,
            onCancelMessageEdit = onCancelMessageEdit,
            onAttachImage = onAttachImage,
            onAttachVideo = onAttachVideo,
            onRemoveImage = onRemoveImage,
            onAttachFiles = onAttachFiles,
            onAttachFolder = onAttachFolder,
            onAttachFilePath = onAttachFilePath,
            onRemoveFileReference = onRemoveFileReference,
            onReasoningEffortChange = onReasoningEffortChange,
            onAssistantSelected = onAssistantSelected,
            onEditAssistant = onEditAssistant,
            history = history,
            autoCompressEnabled = autoCompressEnabled,
            assistantId = assistantId,
            voiceController = voiceController,
            voiceState = voiceState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 4.dp,
                    end = 4.dp,
                    top = 8.dp,
                    bottom = bottomInset + 10.dp,
                ),
        )
    }
}

@Composable
private fun AssistantComposer(
    state: EtaVoiceUiState,
    input: String,
    colors: EtaVoicePanelColors,
    focusRequester: FocusRequester,
    onScreenContextSelect: () -> Unit,
    onScreenContextRemove: () -> Unit,
    onScreenTranslation: () -> Unit,
    onToggleHistoryMenu: () -> Unit,
    onNewConversation: () -> Unit,
    onModelSelected: (String, String) -> Unit,
    onSubmit: (String) -> Unit,
    onStop: () -> Unit,
    onCancelMessageEdit: () -> Unit,
    onAttachImage: (String) -> Unit,
    onAttachVideo: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onAssistantSelected: (String) -> Unit,
    onEditAssistant: (String) -> Unit,
    history: List<AgentModelClient.ConversationMessage>,
    autoCompressEnabled: Boolean,
    assistantId: String,
    voiceController: VoiceModeController,
    voiceState: VoiceModeState,
    voiceMode: Boolean = false,
    voiceEntry: VoiceEntryMode? = null,
    voiceModes: List<VoiceEntryMode> = emptyList(),
    onSelectVoiceMode: (VoiceEntryMode) -> Unit = {},
    voiceFeedback: String? = null,
    onKeyboard: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val voiceLevel by voiceController.level.collectAsState()
    // 语音态暂停：点停止=暂停（保留面板），再点=恢复聆听。
    var voicePaused by remember { mutableStateOf(false) }
    LaunchedEffect(voiceState.active) {
        if (voiceState.active) voicePaused = false
    }
    Column(
        modifier = modifier.animateContentSize(
            animationSpec = folmeSpring(damping = 0.92f, response = 0.34f),
        ),
    ) {
        EtaSpeechFeedback(error = voiceFeedback)
        AnimatedContent(
            targetState = voiceMode,
            transitionSpec = {
                fadeIn(tween(250)) togetherWith fadeOut(tween(160)) using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.BottomCenter,
            label = "assistant_input_mode",
        ) { inVoiceMode ->
            if (inVoiceMode) {
                AssistantVoiceCapsule(
                    voiceState = voiceState,
                    colors = colors,
                    level = voiceLevel,
                    paused = voicePaused,
                    onToggleStop = {
                        if (voicePaused) {
                            voiceEntry?.let { mode -> voiceController.start(mode) }
                            voicePaused = false
                        } else {
                            voiceController.stop()
                            voicePaused = true
                        }
                    },
                    onKeyboard = {
                        voiceController.stop()
                        onKeyboard()
                    },
                    onFinishSpeech = { voiceController.finishSpeech() },
                    onHistory = onToggleHistoryMenu,
                    screenContextAttached = state.screenContext.selected,
                    onRemoveScreenContext = onScreenContextRemove,
                    selectedMode = voiceEntry,
                    availableModes = voiceModes,
                    onSelectMode = onSelectVoiceMode,
                )
            } else {
                // AnimatedContent 的内容槽是 Box 语义（子项叠放）；三胶囊、间距与
                // 输入栏必须自己收进一层 Column，否则会叠在同一位置被输入栏盖住。
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ConversationCapsule(
                            title = state.conversationTitle.ifBlank {
                                stringResource(R.string.conversation_unnamed)
                            },
                            isMenuVisible = state.isHistoryMenuVisible,
                            enabled = state.phase != EtaVoicePhase.PROCESSING,
                            colors = colors,
                            onClick = onToggleHistoryMenu,
                        )
                        ScreenContextAttachment(
                            state = state.screenContext,
                            enabled = state.phase != EtaVoicePhase.PROCESSING,
                            colors = colors,
                            onSelect = onScreenContextSelect,
                            onRemove = onScreenContextRemove,
                        )
                        ScreenTranslationCapsule(
                            enabled = state.phase != EtaVoicePhase.PROCESSING,
                            colors = colors,
                            onClick = onScreenTranslation,
                        )
                    }
                    // Q3a：间距无条件保留。上游曾把它改成「非 CONSUMED 才留」，
                    // 导致发送后 phase 变 CONSUMED、间距塌陷，三胶囊被压到贴住输入框。
                    Spacer(Modifier.height(7.dp))
                    // 与主界面共用同一个输入栏：附件入口、推理强度、模型选择、助手切换
                    // 全部走同一套组件，两处不再各写一份；附件预览条也由输入栏自己渲染。
                    key(state.conversationId) {
                        AgentChatInputBar(
                            input = input,
                            modelPickerState = state.modelPickerState,
                            history = history,
                            autoCompressEnabled = autoCompressEnabled,
                            showContextUsage = false,
                            isStreaming = state.phase == EtaVoicePhase.PROCESSING,
                            reasoningEffort = state.reasoningEffort,
                            availableReasoningEfforts = state.availableReasoningEfforts,
                            pendingImages = state.pendingImages,
                            pendingFileReferences = state.pendingFileReferences,
                            isEditingMessage = state.messageEdit != null,
                            assistantId = assistantId,
                            editHasLaterTurns = state.messageEdit?.hasLaterTurns == true,
                            onReasoningEffortChange = onReasoningEffortChange,
                            onModelSelected = onModelSelected,
                            onSubmit = onSubmit,
                            onStop = onStop,
                            onAttachImage = onAttachImage,
                            onAttachVideo = onAttachVideo,
                            onRemoveImage = onRemoveImage,
                            onAttachFiles = onAttachFiles,
                            onAttachFolder = onAttachFolder,
                            onAttachFilePath = onAttachFilePath,
                            onRemoveFileReference = onRemoveFileReference,
                            onCancelMessageEdit = onCancelMessageEdit,
                            onEditAssistant = onEditAssistant,
                            onAssistantSelected = onAssistantSelected,
                            focusRequester = focusRequester,
                            voiceState = voiceState,
                            onStartVoiceMode = voiceController::start,
                            onStopVoiceMode = voiceController::stop,
                            overlayMode = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenContextAttachment(
    state: EtaScreenContextUiState,
    enabled: Boolean,
    colors: EtaVoicePanelColors,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            (fadeIn(tween(180, easing = LinearOutSlowInEasing)) +
                slideInVertically(tween(180, easing = LinearOutSlowInEasing)) { it / 5 })
                .togetherWith(
                    fadeOut(tween(120, easing = FastOutSlowInEasing)) +
                        slideOutVertically(tween(120, easing = FastOutSlowInEasing)) { -it / 6 },
                )
        },
        contentKey = { it.phase to it.selected },
        label = "assistant_screen_context",
    ) { screenContext ->
        when {
            screenContext.phase == EtaScreenContextPhase.CONSUMED -> Unit
            screenContext.phase == EtaScreenContextPhase.AVAILABLE && screenContext.selected -> {
                SelectedScreenContext(
                    previewDataUrl = screenContext.previewDataUrl,
                    enabled = enabled,
                    colors = colors,
                    onRemove = onRemove,
                )
            }
            else -> {
                val available = screenContext.phase == EtaScreenContextPhase.AVAILABLE && enabled
                val dark = isLiquidGlassDark()
                Row(
                    modifier = Modifier
                        .height(35.dp)
                        .liquidGlassSurface(
                            shape = CircleShape,
                            surfaceAlpha = if (dark) 0.48f else 0.44f,
                            rimAlpha = 0.88f,
                            rimWidth = 1.dp,
                            elevation = 7.dp,
                        )
                        .clickable(enabled = available, onClick = onSelect)
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (screenContext.phase) {
                        EtaScreenContextPhase.CAPTURING -> CircularProgressIndicator(
                            size = 15.dp,
                            strokeWidth = 2.dp,
                        )
                        EtaScreenContextPhase.AVAILABLE -> Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (available) colors.inputPrimary else colors.inputTertiary,
                        )
                        EtaScreenContextPhase.UNAVAILABLE -> Icon(
                            imageVector = Icons.Rounded.CancelPresentation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.inputTertiary,
                        )
                        EtaScreenContextPhase.CONSUMED -> Unit
                    }
                    Spacer(Modifier.size(7.dp))
                    Text(
                        text = when (screenContext.phase) {
                            EtaScreenContextPhase.CAPTURING -> stringResource(R.string.voice_screen_preparing)
                            EtaScreenContextPhase.AVAILABLE -> stringResource(R.string.voice_screen_add)
                            EtaScreenContextPhase.UNAVAILABLE -> stringResource(R.string.voice_screen_unavailable)
                            EtaScreenContextPhase.CONSUMED -> ""
                        },
                        color = if (available) colors.inputPrimary else colors.inputSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenTranslationCapsule(
    enabled: Boolean,
    colors: EtaVoicePanelColors,
    onClick: () -> Unit,
) {
    val dark = isLiquidGlassDark()
    Row(
        modifier = Modifier
            .height(35.dp)
            .liquidGlassSurface(
                shape = CircleShape,
                surfaceAlpha = if (dark) 0.48f else 0.44f,
                rimAlpha = 0.88f,
                rimWidth = 1.dp,
                elevation = 7.dp,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Translate,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (enabled) colors.inputPrimary else colors.inputTertiary,
        )
        Spacer(Modifier.size(7.dp))
        Text(
            text = stringResource(R.string.screen_translation_start),
            color = if (enabled) colors.inputPrimary else colors.inputSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun SelectedScreenContext(
    previewDataUrl: String?,
    enabled: Boolean,
    colors: EtaVoicePanelColors,
    onRemove: () -> Unit,
) {
    val previewBitmap = previewDataUrl?.let { rememberDataUrlBitmap(it) }
    val dark = isLiquidGlassDark()
    Row(
        modifier = Modifier
            .height(60.dp)
            .liquidGlassSurface(
                shape = RoundedCornerShape(16.dp),
                surfaceAlpha = if (dark) 0.68f else 0.74f,
                rimAlpha = 0.84f,
                rimWidth = 1.dp,
                elevation = 8.dp,
            )
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        previewBitmap?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.voice_screen_preview),
                modifier = Modifier
                    .size(50.dp)
                    .squircleClip(11.dp),
                contentScale = ContentScale.Crop,
            )
        }
        Column(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp),
        ) {
            Text(
                text = stringResource(R.string.voice_screen_title),
                color = colors.inputPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                text = stringResource(R.string.voice_screen_context_summary),
                color = colors.inputSecondary,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        IconButton(
            onClick = onRemove,
            enabled = enabled,
            minWidth = 30.dp,
            minHeight = 30.dp,
            cornerRadius = 15.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.voice_screen_remove),
                modifier = Modifier.size(14.dp),
                tint = if (enabled) colors.inputSecondary else colors.inputTertiary,
            )
        }
    }
}

@Composable
private fun DragHandle(colors: EtaVoicePanelColors, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.tertiary),
        )
    }
}

private fun assistantBaseHeightPx(
    messages: List<AgentChatMessageUi>,
    maxHeightPx: Float,
    density: Float,
): Float {
    if (messages.isEmpty()) return 0f
    val estimatedLines = messages.sumOf { message ->
        when (message) {
            is UserMessageUi -> ceil(message.content.length / 22f).toInt().coerceAtLeast(1)
            is AgentMessageUi -> ceil(message.content.length / 24f).toInt().coerceAtLeast(1)
            is ThinkingMessageUi -> 2
            is io.github.mangi.eta.ui.model.AgentQuestionMessageUi -> 7 + message.request.options.size * 2
            is ToolActivityMessageUi -> 2
            else -> 1
        }
    }
    val estimatedDp = 92f + estimatedLines * 23f + messages.size * 12f
    return max(230f, estimatedDp)
        .times(density)
        .coerceAtMost(maxHeightPx * 0.68f)
}


@Composable
private fun ConversationCapsule(
    title: String,
    isMenuVisible: Boolean,
    enabled: Boolean,
    colors: EtaVoicePanelColors,
    onClick: () -> Unit,
) {
    val dark = isLiquidGlassDark()
    Row(
        modifier = Modifier
            .height(35.dp)
            .liquidGlassSurface(
                shape = CircleShape,
                surfaceAlpha = if (dark) {
                    if (isMenuVisible) 0.56f else 0.48f
                } else {
                    if (isMenuVisible) 0.54f else 0.44f
                },
                rimAlpha = 0.88f,
                rimWidth = 1.dp,
                elevation = 7.dp,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Chat,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = if (enabled) colors.inputPrimary.copy(alpha = 0.84f) else colors.inputTertiary,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = title,
            color = if (enabled) colors.inputPrimary else colors.inputSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp),
        )
        Spacer(Modifier.size(4.dp))
        Icon(
            imageVector = if (isMenuVisible) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (enabled) colors.inputSecondary else colors.inputTertiary,
        )
    }
}

@Composable
private fun AssistantHistorySheet(
    state: EtaVoiceUiState,
    colors: EtaVoicePanelColors,
    onSelectConversation: (String) -> Unit,
    onNewConversation: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isLiquidGlassDark()
    Column(
        modifier = modifier
            .heightIn(max = 240.dp)
            .liquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                surfaceAlpha = if (dark) 0.76f else 0.78f,
                rimAlpha = 0.86f,
                rimWidth = 1.1.dp,
                elevation = 14.dp,
            )
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.action_conversation_history),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.inputPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onNewConversation)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = colors.inputPrimary,
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = stringResource(R.string.action_new_conversation),
                    fontSize = 12.sp,
                    color = colors.inputPrimary,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(colors.inputTertiary.copy(alpha = 0.2f)),
        )
        if (state.historyConversations.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.conversation_empty),
                    fontSize = 13.sp,
                    color = colors.inputTertiary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp),
            ) {
                items(state.historyConversations, key = { it.id }) { item ->
                    HistoryConversationItemRow(
                        item = item,
                        colors = colors,
                        onSelect = { onSelectConversation(item.id) },
                        onDelete = { onDeleteConversation(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryConversationItemRow(
    item: AssistantConversationItem,
    colors: EtaVoicePanelColors,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val isSelected = item.isCurrent
    var confirmDelete by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .squircleSurface(
                color = if (isSelected) colors.input.copy(alpha = 0.85f) else Color.Transparent,
                cornerRadius = 12.dp,
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Chat,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (isSelected) colors.inputPrimary else colors.inputSecondary,
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = item.title.ifBlank { stringResource(R.string.conversation_unnamed) },
            fontSize = 13.sp,
            color = if (isSelected) colors.inputPrimary else colors.inputSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    modifier = Modifier.size(16.dp),
                    tint = colors.inputSecondary,
                )
            }
            // 与浮窗其它弹层同款：二次确认后再真正删除，避免误触。
            EtaDropdownMenu(
                expanded = confirmDelete,
                onDismissRequest = { confirmDelete = false },
                alignEnd = true,
                preferAbove = true,
                minWidth = 0.dp,
                focusable = false,
            ) {
                Text(
                    text = stringResource(R.string.conversation_delete_title),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inputPrimary,
                    modifier = Modifier.padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = 2.dp,
                    ),
                )
                Text(
                    text = stringResource(R.string.conversation_delete_message),
                    fontSize = 12.sp,
                    color = colors.inputSecondary,
                    modifier = Modifier.padding(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = 4.dp,
                    ),
                )
                DropdownMenuItem(
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    text = {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            fontSize = 14.sp,
                            color = colors.inputPrimary,
                        )
                    },
                    onClick = { confirmDelete = false },
                )
                DropdownMenuItem(
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    text = {
                        Text(
                            text = stringResource(R.string.action_delete),
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                )
            }
        }
        if (isSelected) {
            Spacer(Modifier.size(4.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.inputPrimary,
            )
        }
    }
}

@Composable
private fun AssistantVoiceCapsule(
    voiceState: VoiceModeState,
    colors: EtaVoicePanelColors,
    level: Float,
    paused: Boolean,
    onToggleStop: () -> Unit,
    onKeyboard: () -> Unit,
    onFinishSpeech: () -> Unit,
    onHistory: () -> Unit,
    screenContextAttached: Boolean,
    onRemoveScreenContext: () -> Unit,
    selectedMode: VoiceEntryMode?,
    availableModes: List<VoiceEntryMode>,
    onSelectMode: (VoiceEntryMode) -> Unit,
) {
    var modeMenu by remember { mutableStateOf(false) }
    val isListening = !paused && voiceState.phase == VoiceModePhase.Listening
    Column(modifier = Modifier.fillMaxWidth()) {
        // 第一版液态玻璃：紧凑通透卡片压在三段式操控坞上方；聆听中显示实时转写与呼吸声纹，思考/朗读显示流式回复。
        val voiceStreaming = voiceState.phase == VoiceModePhase.Thinking ||
            voiceState.phase == VoiceModePhase.Speaking
        VoiceReplyCard(
            statusText = if (paused) {
                stringResource(R.string.voice_mode_paused)
            } else {
                voiceReplyPhaseLabel(voiceState.phase, voiceStreaming)
            },
            reply = when (voiceState.phase) {
                VoiceModePhase.Connecting,
                VoiceModePhase.Listening,
                VoiceModePhase.Transcribing -> voiceState.transcript
                else -> voiceState.reply
            },
            streaming = voiceStreaming,
            backdrop = null,
            listening = isListening,
            level = level,
            paused = paused,
            screenContextAttached = screenContextAttached,
            onRemoveScreenContext = onRemoveScreenContext,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        Box(modifier = Modifier.fillMaxWidth()) {
        VoiceControlCapsule(
            statusText = if (paused) {
                stringResource(R.string.voice_mode_paused)
            } else {
                voiceReplyPhaseLabel(voiceState.phase, false)
            },
            level = level,
            listening = isListening,
            paused = paused,
            backdrop = null,
            onMessage = onHistory,
            onKeyboard = onKeyboard,
            onStop = onToggleStop,
            onStopLongClick = if (availableModes.size > 1) ({ modeMenu = true }) else null,
            onPrimaryAction = {
                if (paused) onToggleStop() else onFinishSpeech()
            },
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (availableModes.size > 1) {
            EtaDropdownMenu(
                expanded = modeMenu,
                onDismissRequest = { modeMenu = false },
                alignEnd = true,
                preferAbove = true,
            ) {
                availableModes.forEach { mode ->
                    val label = when (mode) {
                        VoiceEntryMode.DICTATION -> R.string.voice_mode_dictation
                        VoiceEntryMode.UNIVERSAL -> R.string.voice_mode_universal
                        VoiceEntryMode.DOUBAO_DUPLEX -> R.string.voice_mode_doubao
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                modeMenu = false
                                onSelectMode(mode)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(label),
                            fontSize = 13.sp,
                            color = if (mode == selectedMode) colors.inputPrimary else colors.inputSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (mode == selectedMode) {
                            Text(
                                text = "✓",
                                fontSize = 13.sp,
                                color = colors.inputPrimary,
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AssistantRoundButton(
    iconRes: Int? = null,
    contentDescription: String,
    progress: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    imageVector: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer {
                alpha = progress
                scaleX = 0.8f + progress * 0.2f
                scaleY = 0.8f + progress * 0.2f
            }
            .clip(CircleShape)
            .background(Color(0xFFF4F5F7))
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (imageVector != null) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = Color(0xE6000000),
                modifier = Modifier.size(22.dp),
            )
        } else if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = Color(0xE6000000),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * V2 顶部极简无色液态玻璃感知/交回胶囊：
 * - 空态：显示「Yunke · 已感知当前屏幕」（点按快捷附加屏幕上下文）；
 * - 对话流式面板态：显示「上拉可交回主界面」（完成后点按可直接进入主界面）。
 */
@Composable
private fun AssistantTopGlassPill(
    visible: Boolean,
    hasMessages: Boolean,
    screenContext: EtaScreenContextUiState,
    canOpenConversation: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isLiquidGlassDark()
    val textColor = if (dark) LiquidGlassInkDark else LiquidGlassInkLight
    val label = when {
        hasMessages -> "上拉可交回主界面"
        screenContext.phase == EtaScreenContextPhase.CAPTURING -> "Yunke · 正在感知当前屏幕"
        screenContext.phase == EtaScreenContextPhase.AVAILABLE || screenContext.selected -> "Yunke · 已感知当前屏幕"
        else -> "Yunke · 随时为你效劳"
    }
    val interactive = (hasMessages && canOpenConversation) ||
        (!hasMessages && screenContext.phase == EtaScreenContextPhase.AVAILABLE && !screenContext.selected)

    val dotPulse by rememberInfiniteTransition(label = "top_pill_pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "top_pill_dot_pulse",
    )

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(220, easing = LinearOutSlowInEasing)),
        exit = fadeOut(tween(140, easing = FastOutSlowInEasing)),
    ) {
        Row(
            modifier = Modifier
                .height(33.dp)
                .liquidGlassSurface(
                    shape = CircleShape,
                    surfaceAlpha = if (dark) 0.46f else 0.42f,
                    rimAlpha = 0.90f,
                    rimWidth = 1.dp,
                    elevation = 10.dp,
                )
                .then(if (interactive) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        scaleX = 0.88f + dotPulse * 0.24f
                        scaleY = 0.88f + dotPulse * 0.24f
                        alpha = 0.42f + dotPulse * 0.52f
                    }
                    .clip(CircleShape)
                    .background(textColor),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
