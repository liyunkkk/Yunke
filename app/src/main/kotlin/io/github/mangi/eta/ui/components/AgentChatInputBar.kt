package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import kotlinx.coroutines.launch
import androidx.compose.material3.DropdownMenuItem
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.KeyboardVoice
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.mangi.eta.ui.model.ConversationMention
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.media.AgentVideoCodec
import io.github.mangi.eta.agent.voice.VoiceEntryMode
import io.github.mangi.eta.agent.voice.VoiceModeState
import io.github.mangi.eta.agent.voice.VoiceModePhase
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.ComposerDirectiveParser
import io.github.mangi.eta.agent.model.ComposerToken
import io.github.mangi.eta.agent.model.ComposerTokenKind
import io.github.mangi.eta.agent.skill.SkillCompatibilityChecker
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.data.model.GptSpeedMode
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.config.Prefs
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.ui.haptics.TouchHaptics
import io.github.mangi.eta.data.repository.AssistantRepository
import io.github.mangi.eta.ui.screens.assistants.AssistantPickerDialog
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.liveContextUsage
import io.github.mangi.eta.ui.model.ConversationMentionInputUi
import io.github.mangi.eta.ui.model.SkillSlashMention
import io.github.mangi.eta.ui.model.SlashCommandId
import io.github.mangi.eta.ui.model.SlashCommands
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.ListPopupDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle

private val SendButtonVisualSize = ChatInputActionIconSize
private val SendIconSize = 16.dp
private val StopIconSize = 10.dp
private val ThinkingIconSize = 21.dp
private val InputContainerShape = RoundedCornerShape(EtaInputCornerRadius)

/**
 * Agent 输入器始终保持同一空间结构，聚焦、输入和执行过程只改变状态，不搬动操作入口。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentChatInputBar(
    input: String,
    draftField: androidx.compose.foundation.text.input.TextFieldState? = null,
    modelPickerState: AgentModelPickerUiState,
    history: List<AgentModelClient.ConversationMessage>,
    billedContextTokens: Int? = null,
    projectedContextTokens: Int? = null,
    billedHistoryTokens: Int? = null,
    requestOverheadTokens: Int = 0,
    measuredContextTokens: Int? = null,
    contextDisplayPolicy: io.github.mangi.eta.ui.model.ContextDisplayPolicy = io.github.mangi.eta.ui.model.ContextDisplayPolicy(),
    billedOverheadTokens: Int? = null,
    activeRunContextWindow: Int? = null,
    autoCompressEnabled: Boolean,
    showContextUsage: Boolean,
    conversationUsage: io.github.mangi.eta.ui.model.ConversationTokenUsageUi? = null,
    isStreaming: Boolean,
    isCompressingContext: Boolean = false,
    showMorphLoading: Boolean = false,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    conversationMentions: ConversationMentionInputUi = ConversationMentionInputUi(),
    isEditingMessage: Boolean,
    collaborationConversationId: String? = null,
    assistantId: String = "",
    voiceState: VoiceModeState = VoiceModeState(),
    onStartVoiceMode: (VoiceEntryMode) -> Unit = {},
    onStopVoiceMode: () -> Unit = {},
    editHasLaterTurns: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onModelSelected: (String, String) -> Unit,
    onSubmit: (String) -> Unit,
    onStop: () -> Unit,
    /** 斜杠面板内置命令入口；null 时不展示内置命令（如悬浮窗）。 */
    onSlashCommand: ((SlashCommandId) -> Unit)? = null,
    onContinue: () -> Unit = {},
    onAbortPausedRun: () -> Unit = {},
    isPaused: Boolean = false,
    canContinueDisconnected: Boolean = false,
    onAttachImage: (String) -> Unit,
    onAttachVideo: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    onEditAssistant: (String) -> Unit,
    onAssistantSelected: (String) -> Unit = {},
    /** 宿主可注入自己的 FocusRequester；浮窗用它驱动输入框聚焦。 */
    focusRequester: FocusRequester = remember { FocusRequester() },
    /** 输入框焦点变化回调：宿主据此只在输入框聚焦时处理“点击外部收起”。 */
    onInputFocusChanged: (Boolean) -> Unit = {},
    /** 浮窗（TYPE_APPLICATION_OVERLAY + Service context）没有 Activity 窗口 token，
     *  任何 WindowDialog/Dialog.show 都会抛 BadTokenException 并杀死进程。
     *  开启后弹层全部改走 Popup 路线（挂在 overlay 自己的窗口 token 下）。 */
    overlayMode: Boolean = false,
    /** GPT 速度档位（真值来自 owner 的 uiState，UI 不本地记忆）。 */
    gptSpeedMode: GptSpeedMode = GptSpeedMode.NORMAL,
    /** 长按速度图标时派发给 owner 的循环切换事件。 */
    onCycleGptSpeedMode: () -> Unit = {},
    /** 占位文案覆写（如项目内提问）；streaming 提示优先于覆写。 */
    placeholderOverride: String? = null,
    modifier: Modifier = Modifier,
) {
    // Commit count only: no snapshot writes, no callbacks retained, no CPU-time claim.
    SideEffect { StreamPerformanceDiagnostics.record("chat.input.compose") }
    val textFieldState = draftField ?: rememberTextFieldState(initialText = input)
    var wasEditingMessage by remember { mutableStateOf(isEditingMessage) }
    var inputFocused by remember { mutableStateOf(false) }
    val draftText = textFieldState.text.toString()
    val skillAppContext = LocalContext.current.applicationContext
    val assistantProfiles by AssistantRepository.profiles.collectAsState()
    val repositoryActiveId by AssistantRepository.activeId.collectAsState()
    val availableSkills = remember(assistantId, skillAppContext, assistantProfiles, repositoryActiveId) {
        val profile = assistantProfiles.firstOrNull { it.id == assistantId }
            ?: assistantProfiles.firstOrNull { it.id == repositoryActiveId }
            ?: AssistantRepository.active()
        val enabledIds = profile.enabledSkillIds.toSet()
        SkillRuntime.createIndexService(skillAppContext)
            .listSkillsForManagement()
            .filter { it.installed && it.id in enabledIds }
            .filter { SkillCompatibilityChecker.evaluate(it).available }
    }
    val supportsVision = modelPickerState.selectedModel?.supportsVision == true
    val supportsVideo = modelPickerState.selectedModel?.supportsVideo == true
    // 只有“实际选中模型”的 modelId 是 GPT 速度模型、端点仍是文本 OpenAI 且非图像/视频生成时，
    // 思考图标才具备长按切速度语义。非 GPT 立即走普通原色分支，不给长按语义，也不做旋转/缩放。
    val gptSpeedSupported = modelPickerState.selectedModel?.gptSpeedSupported == true
    val liveUsage = remember(contextDisplayPolicy, billedContextTokens, modelPickerState.selectedModel,
        activeRunContextWindow, billedHistoryTokens, billedOverheadTokens) {
        // 圆环只显示真实云端回执：没有实测回执时不投影任何本地估算。
        liveContextUsage(
            billedContextTokens = billedContextTokens,
            selectedModel = modelPickerState.selectedModel,
            contextDisplayPolicy = contextDisplayPolicy,
            activeRunContextWindow = activeRunContextWindow,
            billedHistoryTokens = billedHistoryTokens,
            billedOverheadTokens = billedOverheadTokens,
        )
    }
    // The budget only serves manual send blocking. Skip all local history work
    // when the existing policy cannot block; the cloud-only ring stays independent.
    val contextSendBlocked = contextSendBlocked(measuredContextTokens, autoCompressEnabled) {
        val historyTokenCount = remember(history) { history.sumOf { io.github.mangi.eta.agent.model.AgentContextBudget.countMessage(it) } }
        val localHistoryTokenCount = remember(history, supportsVision, supportsVideo) {
            io.github.mangi.eta.agent.model.AgentRequestTokenEstimate.history(history, supportsVision, supportsVideo)
        }
        val sendBudget = remember(historyTokenCount, localHistoryTokenCount, draftText, pendingImages, pendingFileReferences,
            conversationMentions.pending, modelPickerState.selectedModel, billedContextTokens,
            billedHistoryTokens, requestOverheadTokens, billedOverheadTokens, projectedContextTokens, activeRunContextWindow) {
            io.github.mangi.eta.ui.model.compressionContextUsage(
                history = emptyList(), currentInput = draftText, pendingImages = pendingImages,
                selectedModel = modelPickerState.selectedModel, historyTokenCount = historyTokenCount,
                localHistoryTokenCount = localHistoryTokenCount,
                pendingFileReferences = pendingFileReferences, pendingConversationMentions = conversationMentions.pending,
                billedContextTokens = billedContextTokens, requestOverheadTokens = requestOverheadTokens,
                billedHistoryTokens = billedHistoryTokens, billedOverheadTokens = billedOverheadTokens,
                projectedContextTokens = projectedContextTokens,
                activeRunContextWindow = activeRunContextWindow,
            )
        }
        sendBudget
    }
    val compressionSendBlocked = isCompressingContext
    val canSend = !modelPickerState.isChanging && modelPickerState.selectedModel != null && !contextSendBlocked && !compressionSendBlocked && (
        textFieldState.text.isNotBlank() ||
            pendingImages.isNotEmpty() ||
            (pendingFileReferences.isNotEmpty() || conversationMentions.pending.isNotEmpty())
        )
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    var inputContainerTopPx by remember { mutableIntStateOf(0) }
    val thinkingPopupMaxHeight = with(density) {
        (inputContainerTopPx - statusBarTopPx).coerceAtLeast(0).toDp()
    }.minus(ChatInputPopupMargin * 2)
        .coerceAtLeast(ListPopupDefaults.MinPopupHeight)

    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val drawerBlocksIme = LocalConversationDrawerBlocksIme.current
    // 附件入口与工具箱面板共用同一套选择器句柄：主界面走 Compose 选择器，
    // 悬浮窗等没有 ActivityResultRegistry 的场景自动回退 Trampoline Activity。
    val attachmentLaunchers = rememberAttachmentPickerLaunchers(
        onAttachImage = onAttachImage,
        onAttachVideo = onAttachVideo,
        onAttachFiles = onAttachFiles,
        onAttachFolder = onAttachFolder,
    )
    LaunchedEffect(isEditingMessage) {
        // 编辑模式切换由业务状态驱动；日常输入使用会话拥有的 TextFieldState，
        // 不让每个字符触发消息列表和 Markdown 重组。
        if (draftField == null && (isEditingMessage || wasEditingMessage)) {
            textFieldState.setTextAndPlaceCursorAtEnd(input)
        }
        if (isEditingMessage && !wasEditingMessage && !drawerBlocksIme) {
            showChatInputIme(focusRequester, keyboard, view)
        }
        wasEditingMessage = isEditingMessage
    }

    CompositionLocalProvider(LocalChatInputFocusRequester provides focusRequester) {
    Column(
        modifier = modifier
            .fillMaxWidth(),
    ) {
        val mentionQuery = ConversationMention.queryAtCursor(draftText, textFieldState.selection.end)
            .takeIf { textFieldState.selection.collapsed }
        val skillQuery = SkillSlashMention.queryAtCursor(draftText, textFieldState.selection.end)
            .takeIf { textFieldState.selection.collapsed }
        SlashMentionPanel(
            skills = availableSkills,
            query = skillQuery?.query,
            selectedIds = SkillSlashMention.selectedIds(draftText),
            commands = if (onSlashCommand == null || skillQuery == null) {
                emptyList()
            } else {
                SlashCommands.candidates(
                    query = skillQuery.query,
                    isStreaming = isStreaming,
                    canCompact = history.isNotEmpty() && !isCompressingContext,
                    canExport = history.isNotEmpty(),
                )
            },
            onCommand = { commandId ->
                val query = skillQuery
                if (query != null && onSlashCommand != null) {
                    val end = textFieldState.selection.end
                    textFieldState.edit {
                        replace(query.start, end, "")
                        selection = TextRange(query.start)
                    }
                    onSlashCommand(commandId)
                }
            },
            onSelect = { skill ->
                val query = skillQuery
                if (query != null) {
                    val end = textFieldState.selection.end
                    textFieldState.edit {
                        replace(query.start, end, SkillSlashMention.token(skill.id))
                        selection = TextRange(query.start + SkillSlashMention.token(skill.id).length)
                    }
                    focusRequester.requestFocus()
                }
            },
        )
        ConversationMentionPanel(
            state = conversationMentions,
            query = mentionQuery?.query,
            onSelect = { id ->
                val query = mentionQuery
                if (query != null && conversationMentions.onAttach(id)) {
                    val end = textFieldState.selection.end
                    textFieldState.edit {
                        replace(query.start, end, "")
                        selection = TextRange(query.start)
                    }
                    focusRequester.requestFocus()
                }
            },
            onSelectFile = { path ->
                val query = mentionQuery
                if (query != null) {
                    val end = textFieldState.selection.end
                    textFieldState.edit {
                        replace(query.start, end, "")
                        selection = TextRange(query.start)
                    }
                    onAttachFilePath(path)
                    focusRequester.requestFocus()
                }
            },
            onSelectMcp = { token ->
                val query = mentionQuery
                if (query != null) {
                    val end = textFieldState.selection.end
                    textFieldState.edit {
                        replace(query.start, end, token)
                        selection = TextRange(query.start + token.length)
                    }
                    focusRequester.requestFocus()
                }
            },
        )
        // 技能/MCP 胶囊：草稿标记的可视化与一键移除，与斜杠/@面板共存，
        // 不改输入状态机；提交时标记展开为结构化段落。
        val composerTokens = ComposerDirectiveParser.tokens(draftText)
        AnimatedVisibility(
            visible = composerTokens.isNotEmpty(),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(160)),
        ) {
            ComposerTokenStrip(
                tokens = composerTokens,
                skillNames = availableSkills.associate { it.id to it.name },
                onRemove = { token ->
                    val current = textFieldState.text.toString()
                    val start = current.indexOf(token.raw, token.start.coerceAtMost(current.length))
                        .takeIf { it >= 0 } ?: current.indexOf(token.raw)
                    if (start >= 0) {
                        var end = start + token.raw.length
                        if (end < current.length && current[end] == ' ') end += 1
                        textFieldState.edit {
                            replace(start, end, "")
                            selection = TextRange(start)
                        }
                    }
                },
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = pendingFileReferences.isNotEmpty(),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(160)),
        ) {
            PendingFileReferenceStrip(
                references = pendingFileReferences,
                onRemoveReference = onRemoveFileReference,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = pendingImages.isNotEmpty(),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(160)),
        ) {
            PendingImageStrip(
                images = pendingImages,
                onRemoveImage = onRemoveImage,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = isEditingMessage,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
        ) {
            Text(
                text = if (editHasLaterTurns) {
                    stringResource(R.string.chat_edit_replace_later)
                } else {
                    stringResource(R.string.chat_edit_replace_message)
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }

        AnimatedVisibility(
            visible = contextSendBlocked,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
        ) {
            Text(
                text = stringResource(R.string.context_window_send_blocked),
                style = MiuixTheme.textStyles.body2,
                color = StatusError,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }

        AnimatedVisibility(
            visible = compressionSendBlocked,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
        ) {
            Text(
                text = stringResource(R.string.compress_conversation_in_progress),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }

        // DSH Go 双态输入逻辑：获得焦点立即展开；失焦后，普通草稿仍保留但收回单行胶囊。
        // 附件、编辑和运行态继续强制展开，以保留其操作入口。
        val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
        val couiDark = CouiTheme.isDark
        val isExpandedComposer = resolveComposerExpanded(
            inputFocused = inputFocused,
            hasPendingImages = pendingImages.isNotEmpty(),
            hasPendingFileReferences = pendingFileReferences.isNotEmpty(),
            hasPendingMentions = conversationMentions.pending.isNotEmpty(),
            isEditingMessage = isEditingMessage,
            isStreaming = isStreaming,
            isPaused = isPaused,
            canContinueDisconnected = canContinueDisconnected,
            isCompressingContext = isCompressingContext,
        )
        val containerCorner by animateDpAsState(
            targetValue = if (isExpandedComposer) 24.dp else 28.dp,
            animationSpec = tween(durationMillis = 160),
            label = "composer_corner",
        )
        // COUI 下采用原生 RoundedCornerShape（Outline.Rounded），确保 HWUI 硬件阴影在四角圆滑无伪影。
        val couiInputShape = remember(containerCorner) { RoundedCornerShape(containerCorner) }
        val overlayDark = isLiquidGlassDark()
        val tinted = io.github.mangi.eta.ui.app.LocalTintedSurfacePalette.current.takeUnless { overlayMode }
        val softCircleTint = when {
            tinted != null -> tinted.ink.copy(alpha = 0.06f)
            isCoui -> if (couiDark) Color(0x18FFFFFF) else Color(0x0D000000)
            else -> MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        }
        val overlayAttachCircleModifier = if (overlayMode) {
            Modifier
                .size(38.dp)
                .liquidGlassCircle(rimWidth = 0.9.dp)
        } else {
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(softCircleTint)
        }
        val overlayTextColor = if (overlayMode) {
            if (overlayDark) LiquidGlassInkDark else LiquidGlassInkLight
        } else {
            MiuixTheme.colorScheme.onSurface
        }
        val overlayHintColor = if (overlayMode) {
            if (overlayDark) LiquidGlassInkSecondaryDark else LiquidGlassInkSecondaryLight
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
        val sendMode = resolveChatComposerSendMode(
            isStreaming = isStreaming,
            isPaused = isPaused,
            canContinueDisconnected = canContinueDisconnected,
            hasSteerContent = textFieldState.text.isNotBlank() ||
                pendingImages.isNotEmpty() ||
                (pendingFileReferences.isNotEmpty() || conversationMentions.pending.isNotEmpty()),
            canStartNewSend = canSend,
            isCompressingContext = isCompressingContext,
        )
        val sendInteraction = remember { MutableInteractionSource() }
        val context = LocalContext.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("agent-chat-input-container")
                .onGloballyPositioned { coordinates ->
                    inputContainerTopPx = coordinates.positionInWindow().y.roundToInt()
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {}
                    .animateContentSize(animationSpec = tween(durationMillis = 160))
                    .then(
                        when {
                            overlayMode -> {
                                Modifier.liquidGlassSurface(
                                    shape = couiInputShape,
                                    surfaceAlpha = if (overlayDark) 0.54f else 0.48f,
                                    rimAlpha = 0.90f,
                                    rimWidth = 1.15.dp,
                                    elevation = 14.dp,
                                )
                            }
                            isCoui -> {
                                val shadowTint = (tinted?.chromeShadow ?: Color.Black)
                                    .copy(alpha = if (couiDark) 0.28f else 0.10f)
                                val inputFill = tinted?.topBarButtonBg ?: if (couiDark) Color(0xFF1E2024) else Color.White
                                val inputBorder = tinted?.chromeHairline
                                    ?: if (couiDark) Color(0x22FFFFFF) else Color(0x12000000)
                                Modifier
                                    .shadow(
                                        elevation = if (couiDark) 4.dp else 2.5.dp,
                                        shape = couiInputShape,
                                        clip = false,
                                        ambientColor = shadowTint,
                                        spotColor = shadowTint,
                                    )
                                    .clip(couiInputShape)
                                    .background(
                                        inputFill,
                                        couiInputShape,
                                    )
                                    .border(
                                        width = 0.5.dp,
                                        color = inputBorder,
                                        shape = couiInputShape,
                                    )
                            }
                            else -> {
                                Modifier
                                    .dropShadow(
                                        shape = RoundedCornerShape(containerCorner),
                                        shadow = Shadow(
                                            radius = 8.dp,
                                            color = Color.Black,
                                            alpha = 0.08f,
                                        ),
                                    )
                                    // Q2-A：半透明输入框底色，让浮窗 blurBehindRadius 透出来（本体与浮窗统一）。
                                    .squircleSurface(
                                        color = tinted?.topBarButtonBg ?: MiuixTheme.colorScheme.surfaceContainer.copy(
                                            alpha = 0.35f,
                                        ),
                                        cornerRadius = containerCorner,
                                    )
                                    .squircleBorder(
                                        width = 0.5.dp,
                                        color = tinted?.chromeHairline ?: MiuixTheme.colorScheme.outline.copy(alpha = 0.30f),
                                        cornerRadius = containerCorner,
                                    )
                            }
                        },
                    )
                    .padding(
                        horizontal = if (isExpandedComposer) 12.dp else 8.dp,
                        vertical = if (isExpandedComposer) 10.dp else 6.dp,
                    ),
            ) {
                ComposerDualStateLayout(
                    expanded = isExpandedComposer,
                    inputField = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = if (isExpandedComposer) 38.dp else 36.dp)
                                .padding(
                                    horizontal = if (isExpandedComposer) 6.dp else 4.dp,
                                    vertical = if (isExpandedComposer) 4.dp else 6.dp,
                                ),
                            contentAlignment = if (isExpandedComposer) Alignment.TopStart else Alignment.CenterStart,
                        ) {
                            if (textFieldState.text.isBlank()) {
                                Text(
                                    text = if (isStreaming) {
                                        stringResource(R.string.chat_eta_working)
                                    } else {
                                        placeholderOverride ?: stringResource(R.string.chat_input_hint)
                                    },
                                    style = MiuixTheme.textStyles.body1,
                                    color = overlayHintColor,
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                state = textFieldState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("agent-chat-input-field")
                                    .onFocusChanged {
                                        inputFocused = it.isFocused
                                        onInputFocusChanged(it.isFocused)
                                    }
                                    .focusRequester(focusRequester)
                                    .focusProperties { canFocus = !drawerBlocksIme },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                                textStyle = TextStyle(
                                    color = overlayTextColor,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                ),
                                cursorBrush = SolidColor(
                                    if (overlayMode) {
                                        overlayTextColor
                                    } else {
                                        MiuixTheme.colorScheme.primary
                                    },
                                ),
                                lineLimits = TextFieldLineLimits.MultiLine(
                                    minHeightInLines = 1,
                                    maxHeightInLines = if (isExpandedComposer) 6 else 1,
                                ),
                            )
                        }
                    },
                    attachSlot = {
                        if (isEditingMessage) {
                            Box(
                                modifier = overlayAttachCircleModifier,
                                contentAlignment = Alignment.Center,
                            ) {
                                IconButton(
                                    onClick = onCancelMessageEdit,
                                    minWidth = 38.dp,
                                    minHeight = 38.dp,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.ui_cancel_edit_c698df),
                                        modifier = Modifier.size(ChatInputActionIconSize),
                                        tint = overlayTextColor,
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = overlayAttachCircleModifier,
                                contentAlignment = Alignment.Center,
                            ) {
                                AgentAttachmentPickerButton(
                                    launchers = attachmentLaunchers,
                                    onAttachFilePath = onAttachFilePath,
                                )
                            }
                        }
                    },
                    contextSlot = if (showContextUsage) {
                        {
                            AgentContextUsageButton(
                                conversationUsage = conversationUsage,
                                usage = liveUsage,
                                popupMaxHeight = thinkingPopupMaxHeight,
                                sendBlocked = contextSendBlocked,
                            )
                        }
                    } else {
                        null
                    },
                    voiceSlot = {
                        val usePearlVoiceOrb = overlayMode && !isExpandedComposer
                        Box(
                            modifier = when {
                                usePearlVoiceOrb -> Modifier.size(40.dp)
                                !isExpandedComposer -> Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(softCircleTint)
                                else -> Modifier
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            val orbVisual: (@Composable (Boolean) -> Unit)? = if (usePearlVoiceOrb) {
                                { active ->
                                    LiquidGlassVoiceOrb(
                                        size = 38.dp,
                                        active = active,
                                    )
                                }
                            } else {
                                null
                            }
                            if (isEditingMessage) {
                                ChatSpeechIndicator(
                                    textFieldState = textFieldState,
                                    showGeneration = showMorphLoading,
                                    interactionBlocked = drawerBlocksIme,
                                    resetKey = isStreaming to isEditingMessage,
                                    customVisual = orbVisual,
                                )
                            } else {
                                VoiceEntryButton(
                                    textFieldState = textFieldState,
                                    showGeneration = showMorphLoading,
                                    interactionBlocked = drawerBlocksIme,
                                    resetKey = isStreaming to isEditingMessage,
                                    voiceState = voiceState,
                                    onStartVoiceMode = onStartVoiceMode,
                                    onStopVoiceMode = onStopVoiceMode,
                                    customVisual = orbVisual,
                                )
                            }
                        }
                    },
                    expandedLeftExtra = if (!isEditingMessage) {
                        {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                // GPT 速度模型即使没有思考 options 也保留图标以便长按切速度；
                                // 非 GPT 行为不变：仅在有思考 options 时出现。
                                if (availableReasoningEfforts.isNotEmpty() || gptSpeedSupported) {
                                    ThinkingEffortChip(
                                        effort = reasoningEffort,
                                        options = availableReasoningEfforts,
                                        enabled = (!isStreaming || isPaused) && !modelPickerState.isChanging,
                                        gptSpeedMode = gptSpeedMode,
                                        gptSpeedSupported = gptSpeedSupported,
                                        onCycleGptSpeedMode = onCycleGptSpeedMode,
                                        onEffortChange = onReasoningEffortChange,
                                        overlayMode = overlayMode,
                                    )
                                }

                                AssistantPickerButton(
                                    enabled = !isStreaming || isPaused,
                                    selectedAssistantId = assistantId,
                                    onEditAssistant = onEditAssistant,
                                    onAssistantSelected = onAssistantSelected,
                                    overlayMode = overlayMode,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    expandedRightExtra = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AgentModelPickerButton(
                                conversationId = collaborationConversationId,
                                collaborationTaskRunning = isStreaming || isPaused || isCompressingContext,
                                state = modelPickerState,
                                isStreaming = isStreaming,
                                isPaused = isPaused,
                                popupAnchorTopPx = inputContainerTopPx,
                                popupMaxHeight = thinkingPopupMaxHeight,
                                onModelSelected = onModelSelected,
                            )

                            Box(
                                modifier = Modifier
                                    .size(ChatInputActionSize)
                                    .focusProperties { canFocus = false }
                                    .combinedClickable(
                                        enabled = sendMode != "idle",
                                        indication = null,
                                        interactionSource = sendInteraction,
                                        hapticFeedbackEnabled = false,
                                        onClick = {
                                            TouchHaptics.click(view)
                                            when (sendMode) {
                                                "blocked" -> Toast.makeText(
                                                    context,
                                                    R.string.compress_conversation_in_progress,
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                "stop" -> onStop()
                                                "continue" -> onContinue()
                                                "send" -> {
                                                    val submittedText = textFieldState.text.toString()
                                                    // Q1-A：浮窗未接入外部草稿（draftField == null）时，
                                                    // 提交后必须清空内部 TextFieldState，否则文字残留。
                                                    if (draftField == null) textFieldState.clearText()
                                                    // 发送视同离开输入：清掉焦点，收起为单行胶囊。
                                                    focusManager.clearFocus(force = true)
                                                    keyboard?.hide()
                                                    onSubmit(submittedText)
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            if (sendMode != "stop" && !(sendMode == "continue" && isPaused)) return@combinedClickable
                                            TouchHaptics.longPress(view)
                                            onAbortPausedRun()
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val sendButtonColor by animateColorAsState(
                                    targetValue = when (sendMode) {
                                        "send", "continue" -> MiuixTheme.colorScheme.primary
                                        "stop" -> tinted?.accent ?: MiuixTheme.colorScheme.onSurface
                                        else -> tinted?.ink?.copy(alpha = 0.12f) ?: MiuixTheme.colorScheme.surfaceContainerHigh
                                    },
                                    animationSpec = tween(durationMillis = 160),
                                    label = "send_button_color",
                                )
                                val sendCircleModifier = if (overlayMode) {
                                    when (sendMode) {
                                        "send", "continue", "stop" -> Modifier
                                            .size(38.dp)
                                            .liquidGlassPearlActionCircle(rimWidth = 1.15.dp)
                                        else -> Modifier
                                            .size(38.dp)
                                            .liquidGlassCircle(rimWidth = 0.95.dp)
                                    }
                                } else {
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(sendButtonColor)
                                }
                                Box(
                                    modifier = sendCircleModifier,
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AnimatedContent(
                                        targetState = sendMode,
                                        transitionSpec = {
                                            (fadeIn(tween(130)) + scaleIn(tween(160), initialScale = 0.72f))
                                                .togetherWith(
                                                    fadeOut(tween(90)) +
                                                        scaleOut(tween(110), targetScale = 0.72f)
                                                )
                                        },
                                        label = "send_stop_icon",
                                    ) { mode ->
                                        Icon(
                                            imageVector = when (mode) {
                                                "stop" -> Icons.Rounded.Stop
                                                "continue" -> Icons.Rounded.PlayArrow
                                                else -> Icons.Rounded.ArrowUpward
                                            },
                                            contentDescription = when (mode) {
                                                "stop" -> stringResource(R.string.chat_stop)
                                                "continue" -> if (isPaused) {
                                                    stringResource(R.string.chat_continue) +
                                                        "，" + stringResource(R.string.chat_continue_abort)
                                                } else {
                                                    stringResource(R.string.chat_continue)
                                                }
                                                else -> stringResource(R.string.chat_send)
                                            },
                                            modifier = Modifier.size(
                                                if (mode == "stop") 14.dp else 18.dp
                                            ),
                                            tint = if (overlayMode) {
                                                when (mode) {
                                                    "send", "continue" -> LiquidGlassInkLight
                                                    "stop" -> LiquidGlassStopRedLight
                                                    else -> overlayHintColor
                                                }
                                            } else {
                                                when (mode) {
                                                    "send", "continue" -> MiuixTheme.colorScheme.onPrimary
                                                    "stop" -> tinted?.onAccent ?: MiuixTheme.colorScheme.surface
                                                    else -> tinted?.ink?.copy(alpha = 0.38f) ?: MiuixTheme.colorScheme.onSurfaceVariantActions
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
    }
    }

}

/**
 * 持久化双态输入容器布局：
 * input / attach / context / voice 始终挂载在同一组合槽位，单行与双行切换时仅重排测量位置，
 * 避免 BasicTextField 失去焦点、软键盘闪烁或语音听写被中途销毁。
 */
@Composable
private fun ComposerDualStateLayout(
    expanded: Boolean,
    inputField: @Composable () -> Unit,
    attachSlot: @Composable () -> Unit,
    contextSlot: (@Composable () -> Unit)?,
    voiceSlot: @Composable () -> Unit,
    expandedLeftExtra: (@Composable () -> Unit)?,
    expandedRightExtra: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box(Modifier.layoutId("input")) { inputField() }
            Box(Modifier.layoutId("attach")) { attachSlot() }
            if (contextSlot != null) {
                Box(Modifier.layoutId("context")) { contextSlot() }
            }
            Box(Modifier.layoutId("voice")) { voiceSlot() }
            if (expanded && expandedLeftExtra != null) {
                Box(Modifier.layoutId("left_extra")) { expandedLeftExtra() }
            }
            if (expanded) {
                Box(Modifier.layoutId("right_extra")) { expandedRightExtra() }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gapPx = 6.dp.roundToPx()
        val rowGapPx = 6.dp.roundToPx()
        val minRowHeightPx = 42.dp.roundToPx()

        val inputMeasurable = measurables.first { it.layoutId == "input" }
        val attachMeasurable = measurables.first { it.layoutId == "attach" }
        val contextMeasurable = measurables.firstOrNull { it.layoutId == "context" }
        val voiceMeasurable = measurables.first { it.layoutId == "voice" }

        val attachPlaceable = attachMeasurable.measure(loose)
        val contextPlaceable = contextMeasurable?.measure(loose)
        val voicePlaceable = voiceMeasurable.measure(loose)

        if (!expanded) {
            val trailingWidth = voicePlaceable.width +
                if (contextPlaceable != null) contextPlaceable.width + gapPx else 0
            val inputWidth = (constraints.maxWidth - attachPlaceable.width - trailingWidth - gapPx * 2)
                .coerceAtLeast(0)
            val inputPlaceable = inputMeasurable.measure(
                loose.copy(minWidth = inputWidth, maxWidth = inputWidth),
            )
            val totalHeight = maxOf(
                minRowHeightPx,
                attachPlaceable.height,
                inputPlaceable.height,
                contextPlaceable?.height ?: 0,
                voicePlaceable.height,
            )
            layout(constraints.maxWidth, totalHeight) {
                attachPlaceable.placeRelative(0, (totalHeight - attachPlaceable.height) / 2)
                inputPlaceable.placeRelative(
                    attachPlaceable.width + gapPx,
                    (totalHeight - inputPlaceable.height) / 2,
                )
                val voiceX = constraints.maxWidth - voicePlaceable.width
                contextPlaceable?.placeRelative(
                    (voiceX - gapPx - contextPlaceable.width).coerceAtLeast(0),
                    (totalHeight - contextPlaceable.height) / 2,
                )
                voicePlaceable.placeRelative(voiceX, (totalHeight - voicePlaceable.height) / 2)
            }
        } else {
            val leftExtraPlaceable = measurables.firstOrNull { it.layoutId == "left_extra" }?.measure(loose)
            val rightExtraPlaceable = measurables.first { it.layoutId == "right_extra" }.measure(loose)
            val inputPlaceable = inputMeasurable.measure(
                loose.copy(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth),
            )
            val bottomHeight = maxOf(
                minRowHeightPx,
                attachPlaceable.height,
                leftExtraPlaceable?.height ?: 0,
                voicePlaceable.height,
                contextPlaceable?.height ?: 0,
                rightExtraPlaceable.height,
            )
            val totalHeight = inputPlaceable.height + rowGapPx + bottomHeight
            val bottomTop = inputPlaceable.height + rowGapPx
            layout(constraints.maxWidth, totalHeight) {
                inputPlaceable.placeRelative(0, 0)

                var leftEnd = attachPlaceable.width
                attachPlaceable.placeRelative(0, bottomTop + (bottomHeight - attachPlaceable.height) / 2)
                if (leftExtraPlaceable != null) {
                    leftExtraPlaceable.placeRelative(
                        leftEnd + 4.dp.roundToPx(),
                        bottomTop + (bottomHeight - leftExtraPlaceable.height) / 2,
                    )
                    leftEnd += 4.dp.roundToPx() + leftExtraPlaceable.width
                }

                val rightExtraX = (constraints.maxWidth - rightExtraPlaceable.width).coerceAtLeast(0)
                rightExtraPlaceable.placeRelative(
                    rightExtraX,
                    bottomTop + (bottomHeight - rightExtraPlaceable.height) / 2,
                )
                var rightStart = rightExtraX
                if (contextPlaceable != null) {
                    val contextX = (rightExtraX - 2.dp.roundToPx() - contextPlaceable.width).coerceAtLeast(0)
                    contextPlaceable.placeRelative(
                        contextX,
                        bottomTop + (bottomHeight - contextPlaceable.height) / 2,
                    )
                    rightStart = contextX
                }

                // 麦克风默认居中于整条操作栏，空间紧凑时夹在左右按钮组之间避免重叠。
                val idealVoiceX = (constraints.maxWidth - voicePlaceable.width) / 2
                val minVoiceX = leftEnd + 2.dp.roundToPx()
                val maxVoiceX = (rightStart - 2.dp.roundToPx() - voicePlaceable.width).coerceAtLeast(minVoiceX)
                val voiceX = idealVoiceX.coerceIn(minVoiceX, maxVoiceX)
                voicePlaceable.placeRelative(
                    voiceX,
                    bottomTop + (bottomHeight - voicePlaceable.height) / 2,
                )
            }
        }
    }
}

/**
 * 思考强度图标：单击打开旧的思考强度弹窗；当实际选中模型是 GPT 速度模型时，
 * 长按在原位循环切换速度档位（NORMAL → FAST → ULTRA_FAST → NORMAL）。
 *
 * 颜色始终由 owner 传入的 [gptSpeedMode] 决定（非 GPT 立即回到普通原色）；
 * 旋转/缩放只是“一次长按正好一圈”的手势反馈，颜色与业务真值都不本地记忆。
 */
@Composable
internal fun ThinkingEffortChip(
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    enabled: Boolean,
    gptSpeedMode: GptSpeedMode = GptSpeedMode.NORMAL,
    gptSpeedSupported: Boolean = false,
    onCycleGptSpeedMode: () -> Unit = {},
    onEffortChange: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
    overlayMode: Boolean = false,
) {
    val showPicker = remember { mutableStateOf(false) }
    val active = effort != ReasoningEffort.OFF
    val pickerEnabled = enabled && options.isNotEmpty()
    LaunchedEffect(pickerEnabled) {
        if (!pickerEnabled) showPicker.value = false
    }

    val normalColor = if (active) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    // 颜色来自 owner 的 gptSpeedMode：非 GPT（gptSpeedSupported=false）直接回落普通原色，
    // 且最终 tint 当帧恢复原色，不保存旧档位。
    val contentColor by animateColorAsState(
        targetValue = if (gptSpeedSupported) {
            gptSpeedChipColor(gptSpeedMode, normalColor)
        } else {
            normalColor
        },
        animationSpec = tween(durationMillis = GptSpeedAnimationDurationMillis),
        label = "thinking_content",
    )

    val displayedColor = if (gptSpeedSupported) contentColor else normalColor
    val canLongPressSpeed = gptSpeedSupported && enabled
    val context = LocalContext.current
    val progress = remember { Animatable(0f) }
    val gate = remember { GptSpeedAnimationGate() }
    val scope = rememberCoroutineScope()

    // 用 rememberUpdatedState 固定回调身份：pointerInput 的 key 不随重组改变，
    // 避免长按手势被反复重启，也不让重组触发额外旋转。
    val pickerEnabledState = rememberUpdatedState(pickerEnabled)
    val canLongPressState = rememberUpdatedState(canLongPressSpeed)
    val gptSpeedModeState = rememberUpdatedState(gptSpeedMode)
    val contextState = rememberUpdatedState(context)
    val latestOnCycle by rememberUpdatedState(onCycleGptSpeedMode)

    val openPicker: () -> Unit = remember {
        { if (pickerEnabledState.value) showPicker.value = true }
    }
    val cycleSpeed: () -> Unit = remember {
        {
            // 动画中拒绝新的长按：不排队、不累计圈数，避免截断当前一圈或产生过期切换。
            if (canLongPressState.value) {
                val token = gate.request()
                if (token != 0) {
                    val nextMode = gptSpeedModeState.value.next()
                    latestOnCycle()
                    Toast.makeText(
                        contextState.value,
                        gptSpeedToastMessage(nextMode),
                        Toast.LENGTH_SHORT,
                    ).show()
                    scope.launch {
                        try {
                            progress.snapTo(0f)
                            progress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = GptSpeedAnimationDurationMillis,
                                    easing = LinearEasing,
                                ),
                            )
                        } finally {
                            // 携带自己的 token：被取消的旧动画不会关掉随后新动画的门禁。
                            gate.finish(token)
                        }
                    }
                }
            }
        }
    }

    // 模型切到非 GPT：立即清动画（取消进行中的一圈并复位），最终 tint 当帧恢复原色。
    LaunchedEffect(gptSpeedSupported) {
        if (!gptSpeedSupported) {
            gate.reset()
            progress.snapTo(0f)
        }
    }

    val contentDescription = if (gptSpeedSupported) {
        gptSpeedChipDescription(
            stringResource(R.string.chat_reasoning_effort, effort.displayName),
            gptSpeedMode,
        )
    } else {
        stringResource(R.string.chat_reasoning_effort, effort.displayName)
    }

    ChatInputNonFocusableIconButton(
        onClick = openPicker,
        contentDescription = contentDescription,
        onLongClick = if (canLongPressSpeed) cycleSpeed else null,
        longClickLabel = gptSpeedLongPressLabel(),
        modifier = modifier,
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.ic_atom),
            contentDescription = null,
            modifier = Modifier
                .size(ThinkingIconSize)
                .then(
                    if (gptSpeedSupported) {
                        Modifier.graphicsLayer {
                            rotationZ = gptSpeedRotationDegrees(progress.value)
                            val scale = gptSpeedScale(progress.value)
                            scaleX = scale
                            scaleY = scale
                        }
                    } else {
                        Modifier
                    }
                ),
            tint = gptSpeedChipTint(
                displayedColor,
                if (gptSpeedSupported) gptSpeedMode else GptSpeedMode.NORMAL,
                enabled = pickerEnabled || canLongPressSpeed,
            ),
        )
    }
    if (overlayMode) {
        // 浮窗：无 Activity token，必须走 Popup（挂在 overlay 窗口下）。
        EtaDropdownMenu(
            expanded = showPicker.value && pickerEnabled,
            onDismissRequest = { showPicker.value = false },
            preferAbove = true,
            minWidth = 0.dp,
            focusable = false,
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    text = {
                        androidx.compose.material3.Text(
                            text = option.displayName,
                            color = if (option == effort) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    },
                    onClick = {
                        showPicker.value = false
                        onEffortChange(option)
                    },
                )
            }
        }
    } else {
        ThinkingEffortPickerDialog(
            show = showPicker.value && pickerEnabled,
            effort = effort,
            options = options,
            onDismiss = { showPicker.value = false },
            onEffortChange = onEffortChange,
        )
    }
}

@Composable
internal fun ThinkingEffortPickerDialog(
    show: Boolean,
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    onDismiss: () -> Unit,
    onEffortChange: (ReasoningEffort) -> Unit,
    description: String? = null,
) {
    if (options.isEmpty()) return
    val view = LocalView.current
    val selectedIndex = options.indexOf(effort).coerceAtLeast(0)
    var sliderValue by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }
    val latestEffort by rememberUpdatedState(effort)
    val latestOptions by rememberUpdatedState(options)
    val latestOnEffortChange by rememberUpdatedState(onEffortChange)
    LaunchedEffect(show, selectedIndex, options) {
        if (show) {
            sliderValue = selectedIndex.toFloat()
            lastHapticIndex = selectedIndex
        }
    }
    val previewIndex = sliderValue.roundToInt().coerceIn(0, options.lastIndex)
    val preview = options[previewIndex]
    val maxIndex = (options.size - 1).toFloat().coerceAtLeast(0f)

    WindowDialog(
        show = show,
        title = stringResource(R.string.reasoning_picker_title),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (description != null) {
                Text(
                    text = description,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_atom),
                contentDescription = null,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(32.dp),
                tint = if (preview != ReasoningEffort.OFF) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
            )
            Text(
                text = preview.displayName,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
            )
            if (options.size > 1) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = sliderValue.coerceIn(0f, maxIndex),
                        onValueChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        valueRange = 0f..maxIndex,
                        steps = (options.size - 2).coerceAtLeast(0),
                        showKeyPoints = true,
                        keyPoints = options.indices.map { it.toFloat() },
                        magnetThreshold = 0.18f,
                        hapticEffect = SliderDefaults.SliderHapticEffect.None,
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .pointerInput(options.size) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                    var current = discreteSliderIndexForTap(
                                        down.position.x,
                                        width,
                                        latestOptions.size,
                                    )
                                    sliderValue = current.toFloat()
                                    lastHapticIndex = current
                                    TouchHaptics.click(view)
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull() ?: break
                                        val index = discreteSliderIndexForTap(
                                            change.position.x,
                                            width,
                                            latestOptions.size,
                                        )
                                        if (index != current) {
                                            current = index
                                            sliderValue = current.toFloat()
                                            if (current != lastHapticIndex) {
                                                lastHapticIndex = current
                                                TouchHaptics.click(view)
                                            }
                                        }
                                        change.consume()
                                        if (!event.changes.any { it.pressed }) break
                                    }
                                    val coerced = current.coerceIn(0, latestOptions.lastIndex)
                                    sliderValue = coerced.toFloat()
                                    lastHapticIndex = coerced
                                    val next = latestOptions[coerced]
                                    if (next != latestEffort) latestOnEffortChange(next)
                                }
                            },
                    )
                }
            }
        }
    }
}

internal fun discreteSliderIndexForTap(x: Float, width: Float, count: Int): Int {
    if (count <= 1 || width <= 0f) return 0
    val fraction = (x / width).coerceIn(0f, 1f)
    return (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
}


/** 技能/MCP 胶囊条：展示草稿中的 /skill: 与 @mcp: 标记，可一键移除。 */
@Composable
internal fun ComposerTokenStrip(
    tokens: List<ComposerToken>,
    skillNames: Map<String, String>,
    onRemove: (ComposerToken) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tokens.forEach { token ->
            val label = when (token.kind) {
                ComposerTokenKind.SKILL -> skillNames[token.label] ?: token.label
                ComposerTokenKind.MCP -> token.label
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MiuixTheme.colorScheme.surfaceContainer)
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (token.kind == ComposerTokenKind.SKILL) "/$label" else "@$label",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable { onRemove(token) }
                        .semantics { contentDescription = "移除 $label" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 横向跟随 Chip，竖向则避开整个输入面板；默认下拉定位只会避开 Chip 自身。
 */
@Composable
internal fun PendingImageStrip(
    images: List<PendingImageUi>,
    onRemoveImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        images.forEach { image ->
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer),
            ) {
                rememberDataUrlBitmap(image.dataUrl, fallback = image.uri)?.let { bitmap ->
                    ChatClickableImage(
                        source = image.uri,
                        bitmap = bitmap,
                        contentDescription = stringResource(
                            if (image.isVideo) R.string.chat_video_preview else R.string.chat_image_preview,
                        ),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (image.isVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = AgentVideoCodec.formatDuration(image.durationMs ?: 0L),
                            style = MiuixTheme.textStyles.body2,
                            color = Color.White,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(22.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f))
                        .clickable { onRemoveImage(image.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ui_remove_image_089db3),
                        modifier = Modifier.size(11.dp),
                        tint = Color.White,
                    )
                }
            }
        }
    }
}


@Composable
private fun AssistantPickerButton(
    enabled: Boolean,
    selectedAssistantId: String = "",
    onEditAssistant: (String) -> Unit,
    onAssistantSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    overlayMode: Boolean = false,
) {
    val profiles by AssistantRepository.profiles.collectAsState()
    val repositoryActiveId by AssistantRepository.activeId.collectAsState()
    val activeId = selectedAssistantId.ifBlank { repositoryActiveId }
    var showPicker by remember { mutableStateOf(false) }
    val assistant = profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
    LaunchedEffect(enabled) {
        if (!enabled) showPicker = false
    }
    ChatInputNonFocusableIconButton(
        onClick = { if (enabled) showPicker = true },
        contentDescription = stringResource(R.string.assistant_selector),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.size(ThinkingIconSize)) {
            AssistantAvatar(
                assistant = assistant,
                size = ThinkingIconSize,
                modifier = Modifier.graphicsLayer(alpha = if (enabled) 1f else 0.38f),
            )
        }
    }
    if (overlayMode) {
        // 浮窗：无 Activity token，助手选择改走 Popup（①A 裁决）。
        EtaDropdownMenu(
            expanded = showPicker && enabled,
            onDismissRequest = { showPicker = false },
            preferAbove = true,
            minWidth = 0.dp,
            focusable = false,
        ) {
            profiles.forEach { profile ->
                DropdownMenuItem(
                    modifier = Modifier.height(40.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    text = {
                        androidx.compose.material3.Text(
                            text = profile.name,
                            color = if (profile.id == activeId) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    },
                    leadingIcon = {
                        AssistantAvatar(
                            assistant = profile,
                            size = 22.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = {
                        showPicker = false
                        onAssistantSelected(profile.id)
                    },
                )
            }
        }
    } else {
        AssistantPickerDialog(
            show = showPicker && enabled,
            onDismiss = { showPicker = false },
            onSelect = { id ->
                showPicker = false
                onAssistantSelected(id)
            },
            onEdit = { id ->
                showPicker = false
                onEditAssistant(id)
            },
            selectedAssistantId = activeId,
        )
    }
}

internal fun resolveChatComposerSendMode(
    isStreaming: Boolean,
    isPaused: Boolean,
    hasSteerContent: Boolean,
    canStartNewSend: Boolean,
    isCompressingContext: Boolean = false,
    canContinueDisconnected: Boolean = false,
): String = when {
    // 压缩进行中禁止追加/续写：有待发内容时显示灰色发送键，点击只提示。
    // 没有内容时，暂停后显示继续；未暂停的流式仍可停止。
    isCompressingContext && hasSteerContent -> "blocked"
    isCompressingContext && isPaused -> "continue"
    isCompressingContext && isStreaming -> "stop"
    isCompressingContext -> "idle"
    (isStreaming || isPaused) && hasSteerContent -> "send"
    isPaused -> "continue"
    isStreaming -> "stop"
    // Terminal failure: Continue creates a new logical turn, never resumes the failed one.
    canContinueDisconnected && hasSteerContent -> "send"
    canContinueDisconnected -> "continue"
    canStartNewSend -> "send"
    else -> "idle"
}

/**
 * 双态输入框是否展开。
 *
 * 普通输入只由焦点决定：聚焦立即展开，失焦立即收回单行胶囊；草稿文字本身不再决定展开态。
 * 附件、编辑、流式、暂停、断线可继续和压缩中继续强制展开，否则这些状态下的操作入口会随小态消失。
 */
internal fun resolveComposerExpanded(
    inputFocused: Boolean,
    hasPendingImages: Boolean,
    hasPendingFileReferences: Boolean,
    hasPendingMentions: Boolean,
    isEditingMessage: Boolean,
    isStreaming: Boolean,
    isPaused: Boolean,
    canContinueDisconnected: Boolean,
    isCompressingContext: Boolean,
): Boolean = inputFocused ||
    hasPendingImages ||
    hasPendingFileReferences ||
    hasPendingMentions ||
    isEditingMessage ||
    isStreaming ||
    isPaused ||
    canContinueDisconnected ||
    isCompressingContext

@Composable
private fun VoiceEntryButton(
    textFieldState: androidx.compose.foundation.text.input.TextFieldState,
    showGeneration: Boolean,
    interactionBlocked: Boolean,
    resetKey: Any?,
    voiceState: VoiceModeState,
    onStartVoiceMode: (VoiceEntryMode) -> Unit,
    onStopVoiceMode: () -> Unit,
    customVisual: (@Composable (active: Boolean) -> Unit)? = null,
) {
    val view = LocalView.current
    val context = LocalContext.current
    var picker by remember { mutableStateOf(false) }
    var lastSelected by remember { mutableStateOf(Prefs.getString(Prefs.Keys.AGENT_VOICE_LAST_ENTRY)) }
    fun rememberMode(mode: VoiceEntryMode) {
        lastSelected = mode.wireValue
        Prefs.putString(Prefs.Keys.AGENT_VOICE_LAST_ENTRY, mode.wireValue)
    }
    var pendingMode by remember { mutableStateOf<VoiceEntryMode?>(null) }
    // 浮窗（overlay Service）没有 ActivityResultRegistryOwner；rememberLauncherForActivityResult
    // 在组合期就会读取该 Local，缺失即抛 IllegalStateException。因此必须按 owner 是否存在
    // 决定是否创建 launcher，缺失时权限申请改走透明跳板 Activity。
    val registryOwner = androidx.activity.compose.LocalActivityResultRegistryOwner.current
    val permission = if (registryOwner != null) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val mode = pendingMode
            pendingMode = null
            if (granted && mode != null && io.github.mangi.eta.agent.voice.VoiceEntryPolicy.enabled(
                    io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig.state.value, mode)) onStartVoiceMode(mode)
            else if (!granted && mode != null) Toast.makeText(context, R.string.speech_permission_denied, Toast.LENGTH_LONG).show()
        }
    } else null
    fun startMode(mode: VoiceEntryMode) {
        if (!io.github.mangi.eta.agent.voice.VoiceEntryPolicy.enabled(
                io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig.state.value, mode)) return
        rememberMode(mode)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onStartVoiceMode(mode)
        } else {
            pendingMode = mode
            if (permission != null) {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                // 浮窗：借透明 Activity 承载权限请求
                VoicePermissionTrampolineActivity.requestRecordAudio(context) { granted ->
                    val pending = pendingMode
                    pendingMode = null
                    if (granted && pending != null) {
                        onStartVoiceMode(pending)
                    } else if (pending != null) {
                        Toast.makeText(
                            context,
                            R.string.speech_permission_denied,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        }
    }
    val config by io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig.state.collectAsState()
    val modes = io.github.mangi.eta.agent.voice.VoiceEntryPolicy.modes(config)
    val canChoose = io.github.mangi.eta.agent.voice.VoiceEntryPolicy.canChoose(config)
    val directMode = io.github.mangi.eta.agent.voice.VoiceEntryPolicy.directMode(config, lastSelected)
    val directLabel = when (directMode) {
        VoiceEntryMode.DICTATION -> R.string.voice_mode_dictation
        VoiceEntryMode.UNIVERSAL -> R.string.voice_mode_universal
        VoiceEntryMode.DOUBAO_DUPLEX -> R.string.voice_mode_doubao
        null -> R.string.voice_mode_choose
    }
    LaunchedEffect(Unit) { io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig.load(context) }
    LaunchedEffect(modes) {
        if (!canChoose) picker = false
        if (pendingMode !in modes) pendingMode = null
        if (voiceState.mode != null && voiceState.mode !in modes) onStopVoiceMode()
    }
    LaunchedEffect(resetKey, interactionBlocked) {
        pendingMode = null
        picker = false
    }
    val active = voiceState.active || voiceState.error != null
    val choose: (() -> Unit)? = if (canChoose) ({ picker = true }) else null
    Box {
    if (VoiceEntryMode.DICTATION in modes && !active) {
        ChatSpeechIndicator(
            textFieldState = textFieldState,
            showGeneration = showGeneration,
            interactionBlocked = interactionBlocked,
            resetKey = resetKey,
            onLongClick = choose,
            onUnavailableClick = if (canChoose) ({ picker = true }) else null,
            onIdleClick = when (directMode) {
                VoiceEntryMode.DICTATION -> null
                null -> if (canChoose) ({ picker = true }) else null
                else -> ({ startMode(directMode) })
            },
            idleDescription = context.getString(directLabel),
            onStartRequested = { rememberMode(VoiceEntryMode.DICTATION) },
            suspendCapture = picker,
            forceVisible = true,
            customVisual = customVisual,
        )
    } else {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .then(if (modes.isNotEmpty() || active) Modifier.semantics {
                    contentDescription = context.getString(if (active) R.string.voice_mode_stop else directLabel)
                }.combinedClickable(
                    enabled = !interactionBlocked,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    hapticFeedbackEnabled = false,
                    onLongClick = if (!active) choose?.let { callback ->
                        {
                            TouchHaptics.longPress(view)
                            callback()
                        }
                    } else null,
                    onClick = {
                        TouchHaptics.click(view)
                        when {
                            active -> onStopVoiceMode()
                            directMode != null -> startMode(directMode)
                            modes.size > 1 -> picker = true
                        }
                    },
                ) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (customVisual != null) {
                customVisual(showGeneration || active)
            } else {
                ContainedMorphLoadingIndicator(
                    indicatorSize = if (active) 40.dp else 24.dp,
                    animate = showGeneration || active,
                )
            }
        }
    }
    VoiceEntryPickerDialog(
        show = picker && canChoose,
        modes = modes,
        onDismiss = { picker = false },
        onSelect = { mode ->
            picker = false
            pendingMode = null
            if (!interactionBlocked && io.github.mangi.eta.agent.voice.VoiceEntryPolicy.enabled(
                    io.github.mangi.eta.agent.voice.doubao.DoubaoVoiceConfig.state.value, mode)) {
                TouchHaptics.click(view)
                // Choosing changes the default only; a separate tap starts capture or a call.
                rememberMode(mode)
            }
        },
    )
    }
}

@Composable
private fun VoiceEntryPickerDialog(
    show: Boolean,
    modes: List<VoiceEntryMode>,
    onDismiss: () -> Unit,
    onSelect: (VoiceEntryMode) -> Unit,
) {
    EtaDropdownMenu(
        expanded = show,
        onDismissRequest = onDismiss,
        preferAbove = true,
    ) {
        listOf(
            Triple(VoiceEntryMode.DICTATION, Icons.Rounded.KeyboardVoice, R.string.voice_mode_dictation),
            Triple(VoiceEntryMode.UNIVERSAL, Icons.Rounded.RecordVoiceOver, R.string.voice_mode_universal),
            Triple(VoiceEntryMode.DOUBAO_DUPLEX, Icons.Rounded.GraphicEq, R.string.voice_mode_doubao),
        ).filter { it.first in modes }.forEach { (mode, icon, label) ->
            DropdownMenuItem(
                modifier = Modifier.heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                text = { Text(stringResource(label), style = MiuixTheme.textStyles.body2) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                onClick = { onSelect(mode) },
            )
        }
    }
}

