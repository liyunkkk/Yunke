package io.github.mangi.eta.ui.app

import androidx.compose.runtime.CompositionLocalProvider
import io.github.mangi.eta.ui.components.StreamingMarkdownCache
import io.github.mangi.eta.ui.components.LocalStreamingMarkdownStates
import io.github.mangi.eta.ui.components.LocalChatRouteCovered
import io.github.mangi.eta.ui.components.LocalChatTransitionActive
import io.github.mangi.eta.ui.components.LocalChatUiActive
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceLocationProvider
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.AppUpdateOffer
import io.github.mangi.eta.data.repository.AppUpdateRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.AgentTaskPreferenceScreen
import io.github.mangi.eta.ui.AgentTaskSurfacePrompt
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import io.github.mangi.eta.ui.HapticsSettingsScreen
import io.github.mangi.eta.ui.ErrorReconnectSettingsScreen
import io.github.mangi.eta.ui.CompressConversationDialog
import io.github.mangi.eta.ui.ContextCompressionSettingsScreen
import io.github.mangi.eta.ui.SettingsScreen
import io.github.mangi.eta.ui.SystemTakeoverSettingsScreen
import io.github.mangi.eta.ui.SettingsModelScreen
import io.github.mangi.eta.ui.SettingsExtensionsScreen
import io.github.mangi.eta.ui.SettingsToolsScreen
import io.github.mangi.eta.ui.SettingsGeneralScreen
import io.github.mangi.eta.ui.components.AppUpdateDialog
import io.github.mangi.eta.ui.components.AgentPendingChildStopDialog
import io.github.mangi.eta.ui.model.AgentChatAction
import io.github.mangi.eta.ui.model.AgentHomeAction
import io.github.mangi.eta.ui.model.AgentMemoryAction
import io.github.mangi.eta.ui.model.AgentSkillsAction
import io.github.mangi.eta.ui.model.AgentSystemEnhanceAction
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.PermissionHealthAction
import io.github.mangi.eta.ui.model.SlashCommandId
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.pages.providers.ModelProviderDetailScreen
import io.github.mangi.eta.ui.pages.providers.ProviderAuthMethodScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderListScreen
import io.github.mangi.eta.ui.screens.assistants.AssistantEditScreen
import io.github.mangi.eta.ui.screens.assistants.AssistantsScreen
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import io.github.mangi.eta.ui.screens.browser.AgentBrowserScreen
import io.github.mangi.eta.ui.screens.chat.AgentChatScreen
import io.github.mangi.eta.ui.screens.chat.ManageChatsScreen
import io.github.mangi.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.mangi.eta.ui.screens.home.AgentHomeScreen
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.ui.screens.projects.MoveToProjectSheet
import io.github.mangi.eta.ui.screens.projects.ProjectEditorSheet
import io.github.mangi.eta.ui.screens.projects.ProjectEmptyChatState
import io.github.mangi.eta.ui.screens.mcp.McpServerDetailScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerCallsScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerHostScreen
import io.github.mangi.eta.ui.screens.mcp.McpServersScreen
import io.github.mangi.eta.ui.screens.memory.AgentMemoryScreen
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import io.github.mangi.eta.ui.screens.skills.AgentSkillsScreen
import io.github.mangi.eta.ui.screens.stats.UsageStatsScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxEnvironmentScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxFilesScreen
import io.github.mangi.eta.ui.screens.terminal.SharedFoldersScreen
import io.github.mangi.eta.ui.screens.terminal.TerminalEntryScreen
import io.github.mangi.eta.ui.screens.terminal.WorkspaceScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenGalleryScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenSettingsScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskDetailScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskEditorScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTasksScreen
import io.github.mangi.eta.ui.screens.tools.AgentToolsScreen
import io.github.mangi.eta.ui.ArchivedConversationLaunchRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import io.github.mangi.eta.ui.components.TextField
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import io.github.mangi.eta.ui.components.WindowDialog
import io.github.mangi.eta.ui.components.AdaptiveConfirmDialog

/**
 * Agent App 根组件：持有本地导航栈，并把 Screen actions 交给 [AgentAppState]。
 */
@Composable
internal fun AgentAppRoot(
    assistantConversationKey: String? = null,
    requestedScheduledTaskId: String? = null,
    onScheduledTaskOpened: () -> Unit = {},
    openMcpServerHost: Boolean = false,
    onMcpServerHostOpened: () -> Unit = {},
    archivedConversationRequest: ArchivedConversationLaunchRequest? = null,
    onArchivedConversationOpened: () -> Unit = {},
    inboundShareUris: List<String> = emptyList(),
    onAssistantConversationOpened: (Boolean) -> Unit = {},
    onInboundShareConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val backStack = rememberNavBackStack<AppRoute>(AppRoute.Home)
    LaunchedEffect(openMcpServerHost) {
        if (openMcpServerHost) {
            if (backStack.lastOrNull() != AppRoute.McpServerHost) backStack.add(AppRoute.McpServerHost)
            onMcpServerHostOpened()
        }
    }
    val navigator = remember(backStack) { AgentNavigator(backStack) }
    val appViewModel = viewModel<AgentAppViewModel>(factory = AgentAppViewModel.Factory)
    val agentState = appViewModel.state
    val subAgentOwner = agentState.subAgentConfigOwner
    val subAgentEditor = remember(agentState, subAgentOwner) { agentState.subAgentEditor(subAgentOwner) }
    fun stopMainReply() {
        val captured = agentState.captureStopRequest() ?: return
        if (!agentState.stopMainReply(captured)) {
            Toast.makeText(context, "任务状态已变化，请重新选择要停止的任务。", Toast.LENGTH_SHORT).show()
        }
    }
    val usageConversationId = agentState.conversationPaneState.selectedConversationId
    val recordedUsageState by remember(usageConversationId) {
        io.github.mangi.eta.data.repository.UsageStatsRepository.conversationUsageFlow(usageConversationId)
            .map { usageConversationId to it }
    }.collectAsState(initial = null)
    val recordedUsage = recordedUsageState?.takeIf { it.first == usageConversationId }?.second
    // 输出中每条增量都会换成新的 homeState。侧边栏只需要压缩状态、子任务和累计用量，
    // 这些没变时不能跟着消息重组。
    val shellTokenUsage = remember { io.github.mangi.eta.ui.model.ConversationTokenUsageProjection() }
    val shellHomeState by remember {
        derivedStateOf {
            val state = agentState.homeState
            ShellHomeState(
                selectedContextTaskId = state.selectedContextTaskId,
                isCompressingContext = state.isCompressingContext,
                isWaitingForCompression = state.isWaitingForCompression,
                childContexts = state.childContexts,
                childStatusRoster = state.childStatusRoster,
                providerId = state.providerId,
                modelId = state.modelId,
                assistantId = state.assistantId,
                pendingConversationMentions = state.pendingConversationMentions,
                tokenUsage = shellTokenUsage.project(state.messages),
            )
        }
    }
    val cumulativeUsage = recordedUsage?.let {
        io.github.mangi.eta.ui.model.ConversationTokenUsageUi(it.input, it.output, it.cached, it.cacheCreation)
    } ?: shellHomeState.tokenUsage

    DisposableEffect(backStack.lastOrNull(), agentState.conversationPaneState.selectedConversationId) {
        onDispose { io.github.mangi.eta.agent.voice.tts.SpeechPlayback.stopUiBound("route_change") }
    }
    val speechPlayback by io.github.mangi.eta.agent.voice.tts.SpeechPlayback.state.collectAsState()
    AgentTaskSurfacePrompt()
    LaunchedEffect(speechPlayback.error) {
        speechPlayback.error?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
    }
    val streamingMarkdownCache = remember { StreamingMarkdownCache() }
    val requestExecutionNotifications = rememberExecutionNotificationRequest()
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        agentState.refreshPermissionHealth()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var updateOffer by remember { mutableStateOf<AppUpdateOffer?>(null) }
    // 浮窗删除会话后立刻对齐本体内存快照，避免本体把已删会话又写回库。
    val externalConversationRevision = io.github.mangi.eta.ui.app.AgentConversationStore.externalRevision
    LaunchedEffect(externalConversationRevision) {
        if (externalConversationRevision > 0) agentState.syncExternalConversationChanges()
    }
    val currentVersion = remember { AppUpdateRepository.currentVersionName(context) }
    DisposableEffect(lifecycleOwner, focusManager, keyboard) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    io.github.mangi.eta.agent.voice.tts.SpeechPlayback.stopUiBound("pause")
                }
                Lifecycle.Event.ON_STOP -> {
                    // 键盘收起与焦点清理延后到退场动画完成后的 ON_STOP，
                    // 避免任务进行中上滑回桌面时在 ON_PAUSE 触发焦点重组与 IME 过渡卡顿。
                    keyboard?.hide()
                    focusManager.clearFocus(force = true)
                }
                Lifecycle.Event.ON_RESUME -> {
                    RootAccess.refresh(context)
                    agentState.refreshPermissionHealth()
                    agentState.refreshRuntimeResults()
                    agentState.refreshRequestOverhead()
                    uiScope.launch { agentState.syncExternalConversationChanges() }
                    uiScope.launch {
                        AppUpdateRepository.checkForUpdate(context, force = false)
                            .getOrNull()
                            ?.let { updateOffer = it }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }


    var conversationPaneOpen by remember { mutableStateOf(false) }
    var browserSheetVisible by rememberSaveable { mutableStateOf(false) }
    val diagnosticLoggingEnabled by remember {
        io.github.mangi.eta.data.datastore.SettingsDataStore.fileLoggingEnabledFlow()
    }.collectAsState(initial = false)
    io.github.mangi.eta.ui.components.StreamPerformanceMonitor(
        loggingEnabled = diagnosticLoggingEnabled,
        page = when {
            browserSheetVisible -> io.github.mangi.eta.ui.components.FrameDiagnosticPage.BrowserOverlay
            conversationPaneOpen -> io.github.mangi.eta.ui.components.FrameDiagnosticPage.ConversationDrawer
            else -> (backStack.lastOrNull() as? AppRoute)?.frameDiagnosticPage()
                ?: io.github.mangi.eta.ui.components.FrameDiagnosticPage.Unknown
        },
    )
    var conversationRenameTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var conversationDeleteTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var conversationMoveTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var projectEditorRequest by remember { mutableStateOf<ProjectEditorRequest?>(null) }
    var moveToProjectRequest by remember { mutableStateOf<MoveToProjectRequest?>(null) }
    var projectDeleteTarget by remember { mutableStateOf<Project?>(null) }
    var conversationExportId by rememberSaveable { mutableStateOf<String?>(null) }
    var conversationExportTitle by rememberSaveable { mutableStateOf("") }
    var conversationExportBusy by remember { mutableStateOf(false) }
    var conversationExportConfirmation by rememberSaveable { mutableStateOf(false) }
    var conversationExportMarkdownId by rememberSaveable { mutableStateOf<String?>(null) }
    var conversationExportMarkdownTitle by rememberSaveable { mutableStateOf("") }
    var conversationExportMarkdownConfirmation by rememberSaveable { mutableStateOf(false) }
    var showSlashCompressDialog by remember { mutableStateOf(false) }

    val conversationExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        val id = conversationExportId
        val title = conversationExportTitle
        conversationExportId = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (id == null) {
            Toast.makeText(context, "导出目标已丢失，未写入文件，请重新选择会话。", Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        uiScope.launch {
            conversationExportBusy = true
            var touchedDestination = false
            val temporary = java.io.File(context.cacheDir, "conversation-export-${java.util.UUID.randomUUID()}.zip")
            val validation = java.io.File(context.cacheDir, "conversation-export-check-${java.util.UUID.randomUUID()}")
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    temporary.outputStream().use { agentState.exportConversation(id, it) }
                    io.github.mangi.eta.data.repository.BackupArchiveSafety.stageZip(temporary, validation)
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    touchedDestination = true
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error(context.getString(R.string.data_backup_file_open_failed))
                    output.use { sink -> temporary.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            sink.write(buffer, 0, count)
                        }
                    } }
                }
                Toast.makeText(context, context.getString(R.string.conversation_exported, title), Toast.LENGTH_SHORT).show()
            } catch (failure: Throwable) {
                val cleaned = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)
                }
                if (failure is kotlinx.coroutines.CancellationException) {
                    if (!cleaned && touchedDestination) Toast.makeText(context, "导出已取消，目标文件可能不完整，请删除后重试。", Toast.LENGTH_LONG).show()
                    throw failure
                }
                val detail = failure.message ?: context.getString(R.string.conversation_export_failed)
                Toast.makeText(context, detail + if (!cleaned) {
                    if (touchedDestination) "\n目标文件可能不完整，请删除后重试。" else "\n未写入备份；文件选择器创建的空文件可能仍保留。"
                } else "", Toast.LENGTH_LONG).show()
            } finally {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    temporary.delete()
                    validation.deleteRecursively()
                }
                conversationExportBusy = false
            }
        }
    }

    val conversationExportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val id = conversationExportMarkdownId
        conversationExportMarkdownId = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (id == null) {
            Toast.makeText(context, "导出目标已丢失，未写入文件，请重新选择会话。", Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        val markdown = agentState.exportConversationMarkdown(id)
        if (markdown == null) {
            Toast.makeText(context, context.getString(R.string.conversation_export_markdown_failed), Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        val title = conversationExportMarkdownTitle
        uiScope.launch {
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error(context.getString(R.string.data_backup_file_open_failed))
                    output.use { sink -> sink.write(markdown.toByteArray(Charsets.UTF_8)) }
                }
                Toast.makeText(context, context.getString(R.string.conversation_export_markdown_done, title), Toast.LENGTH_SHORT).show()
            } catch (failure: Throwable) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                Toast.makeText(context, context.getString(R.string.conversation_export_markdown_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    var messageDeleteTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    var messageRegenerateTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    LaunchedEffect(Unit) {
        delay(800)
        AppUpdateRepository.checkForUpdate(context, force = true)
            .onFailure { failure ->
                AndroidAgentLogger.warn(
                    "App update check failed: type=${failure.safeLogType()}",
                )
            }
            .getOrNull()
            ?.let { updateOffer = it }
    }

    LaunchedEffect(archivedConversationRequest) {
        val request = archivedConversationRequest ?: return@LaunchedEffect
        val opened = agentState.openArchivedConversation(request.source, request.conversationKey)
        if (opened) {
            focusManager.clearFocus(force = true)
            conversationPaneOpen = false
            navigator.popToHome()
        }
        onArchivedConversationOpened()
    }

    LaunchedEffect(requestedScheduledTaskId) {
        val taskId = requestedScheduledTaskId ?: return@LaunchedEffect
        conversationPaneOpen = false
        navigator.push(AppRoute.ScheduledTaskDetail(taskId))
        onScheduledTaskOpened()
    }

    LaunchedEffect(assistantConversationKey) {
        val conversationKey = assistantConversationKey ?: return@LaunchedEffect
        val opened = agentState.openAssistantConversation(conversationKey)
        if (opened) {
            // 用 popToHome 而不是 replace(Chat)：replace 会把整个导航栈换成一个孤立的
            // Chat 页，冷启动（点完成通知/点图标）时栈里只剩这一页——没有抽屉、返回键
            // 出不去、退出后也回不到本体。popToHome 收敛回 Home，会话仍由上面
            // openAssistantConversation 选中，展示效果一致但导航是完整的。
            navigator.popToHome()
        }
        onAssistantConversationOpened(opened)
    }

    LaunchedEffect(inboundShareUris) {
        if (inboundShareUris.isEmpty()) return@LaunchedEffect
        agentState.attachSharedUris(inboundShareUris)
        navigator.popToHome()
        onInboundShareConsumed()
    }

    fun pushRoute(route: AppRoute) {
        if (route == AppRoute.Browser) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            conversationPaneOpen = false
            browserSheetVisible = true
        } else {
            navigator.push(route)
        }
    }

    // 斜杠面板内置命令：全部复用现有动作入口，不新写动作逻辑。
    fun handleSlashCommand(id: SlashCommandId) {
        when (id) {
            SlashCommandId.STOP -> agentState.pauseCurrentRun()
            SlashCommandId.COMPACT -> showSlashCompressDialog = true
            SlashCommandId.TERMINAL -> pushRoute(AppRoute.Terminal)
            SlashCommandId.BROWSER -> pushRoute(AppRoute.Browser)
            SlashCommandId.EXPORT -> {
                val conversationId = agentState.conversationPaneState.selectedConversationId
                if (conversationId == null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.slash_command_export_unavailable),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else if (conversationExportMarkdownId != null) {
                    Toast.makeText(context, "已有会话导出任务，请等待完成。", Toast.LENGTH_SHORT).show()
                } else {
                    conversationExportMarkdownId = conversationId
                    conversationExportMarkdownTitle = agentState.conversationPaneState.conversations
                        .find { it.id == conversationId }?.title
                        ?.ifBlank { context.getString(R.string.conversation_unnamed) }
                        ?: context.getString(R.string.conversation_unnamed)
                    conversationExportMarkdownConfirmation = true
                }
            }
        }
    }

    fun pushFromDrawer(route: AppRoute) {
        // 先收起抽屉再入栈：NavDisplay 若带着打开的侧栏+聊天页一起转场，底部按钮会顿一下。
        conversationPaneOpen = false
        pushRoute(route)
    }

    val exitGuard = remember { DoublePressExitGuard() }

    fun popRoute() {
        if (navigator.pop()) {
            exitGuard.reset()
            return
        }
        if (exitGuard.consume()) {
            (context as? Activity)?.finish()
            return
        }
        Toast.makeText(
            context.applicationContext,
            context.getString(R.string.app_press_back_again_to_exit),
            Toast.LENGTH_SHORT,
        ).show()
    }

    // NavDisplay 只在还能出栈时拦截返回；根页面必须自己接住，否则系统会直接 finish Activity。
    val interceptExitBack = backStack.size <= 1 && !conversationPaneOpen && !browserSheetVisible
    val exitBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = exitBackState,
        isBackEnabled = interceptExitBack,
        onBackCompleted = { popRoute() },
    )

    fun selectConversation(conversationId: String) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        agentState.selectConversation(conversationId)
    }

    fun createConversation(projectId: String? = null) {
        focusManager.clearFocus()
        agentState.createConversation(projectId = projectId)
        conversationPaneOpen = false
    }

    fun removeConversationFromProject(conversation: ConversationSummaryUi) {
        agentState.moveConversationsToProject(listOf(conversation.id), null)
        Toast.makeText(
            context,
            context.getString(R.string.project_removed_toast),
            Toast.LENGTH_SHORT,
        ).show()
    }

    @Composable
    fun RoutedShell(
        route: AppRoute,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            // Covered entries can stay composed for swipe-back. Keep the exposed chat live
            // during motion; settled coverage parks chat UI clocks without disposing its state.
            LocalChatUiActive provides true,
            LocalChatRouteCovered provides (backStack.lastOrNull() != route),
        ) {
        AgentAppShell(
            currentRoute = route,
            isCurrentRoute = backStack.lastOrNull() == route,
            conversationPaneState = agentState.conversationPaneState,
            currentConversationTitle = agentState.conversationPaneState.selectedConversationId?.let { id ->
                agentState.conversationPaneState.conversations.find { it.id == id }?.title
            },
            isConversationPaneOpen = conversationPaneOpen,
            onBack = { popRoute() },
            onOpenConversationPane = { conversationPaneOpen = true },
            onDismissConversationPane = { conversationPaneOpen = false },
            onSearchConversations = { query -> agentState.updateSearchQuery(query) },
            onNewConversation = { createConversation() },
            onOpenWorkbench = { pushRoute(AppRoute.SessionWorkbench) },
            onOpenTerminal = { pushRoute(AppRoute.Terminal) },
            onOpenBrowser = { pushRoute(AppRoute.Browser) },
            onOpenWorkspace = { pushRoute(AppRoute.Workspace) },
            autoCompressEnabled = agentState.autoCompressEnabled,
            isCompressingContext = if (shellHomeState.selectedContextTaskId == null)
                shellHomeState.isCompressingContext || shellHomeState.isWaitingForCompression
            else shellHomeState.childContexts.any { it.taskId == shellHomeState.selectedContextTaskId &&
                (it.isCompacting || it.manualCompactionState == "pending") },
            onToggleAutoCompress = { agentState.updateAutoCompressEnabled(it) },
            onCompressConversation = { providerId, modelId, onFinished ->
                agentState.compressCurrentConversation(
                    providerId,
                    modelId,
                    onFinished,
                )
            },
            onSearchHistory = { query ->
                agentState.searchHistory(query, currentConversationOnly = true)
            },
            onOpenHistoryHit = { hit ->
                conversationPaneOpen = false
                agentState.openHistorySearchHit(hit)
            },
            tokenUsage = cumulativeUsage,
            subAgentStatuses = shellHomeState.childStatusRoster,
            selectedProviderId = agentState.modelPickerState.selectedModel?.providerId,
            onSelectConversation = { conversationId -> selectConversation(conversationId) },
            onConversationRename = { conversation ->
                conversationRenameTarget = conversation
            },
            onConversationDelete = { conversation ->
                conversationDeleteTarget = conversation
            },
            onMoveConversationToFolder = { conversation ->
                conversationMoveTarget = conversation
            },
            onConversationTogglePin = { conversation ->
                agentState.toggleConversationPinned(conversation.id)
            },
            onConversationExport = { conversation ->
                if (conversationExportBusy || conversationExportId != null) {
                    Toast.makeText(context, "已有会话导出任务，请等待完成。", Toast.LENGTH_SHORT).show()
                } else {
                    conversationExportId = conversation.id
                    conversationExportTitle = conversation.title.ifBlank { context.getString(R.string.conversation_unnamed) }
                    conversationExportConfirmation = true
                }
            },
            onConversationExportMarkdown = { conversation ->
                if (conversationExportMarkdownId != null) {
                    Toast.makeText(context, "已有会话导出任务，请等待完成。", Toast.LENGTH_SHORT).show()
                } else {
                    conversationExportMarkdownId = conversation.id
                    conversationExportMarkdownTitle = conversation.title.ifBlank { context.getString(R.string.conversation_unnamed) }
                    conversationExportMarkdownConfirmation = true
                }
            },
            onOpenManageChats = { pushFromDrawer(AppRoute.ManageChats) },
            onSelectFolder = { folderId -> agentState.selectFolder(folderId) },
            onCreateFolder = { name -> agentState.createFolder(name) },
            onRenameFolder = { folderId, name -> agentState.renameFolder(folderId, name) },
            onDeleteFolder = { folderId -> agentState.deleteFolder(folderId) },
            onCreateProject = {
                projectEditorRequest = ProjectEditorRequest(editingProject = null)
            },
            onProjectNewConversation = { projectId ->
                createConversation(projectId = projectId)
            },
            onProjectEdit = { projectId ->
                agentState.projects.firstOrNull { it.id == projectId }?.let { project ->
                    projectEditorRequest = ProjectEditorRequest(editingProject = project)
                }
            },
            onProjectDelete = { projectId ->
                agentState.projects.firstOrNull { it.id == projectId }?.let { project ->
                    projectDeleteTarget = project
                }
            },
            onOpenProjectWorkspaceFiles = { pushFromDrawer(AppRoute.Workspace) },
            onOpenProjectTerminal = { pushFromDrawer(AppRoute.Terminal) },
            onMoveConversationToProject = { conversation ->
                moveToProjectRequest = MoveToProjectRequest(listOf(conversation))
            },
            onRemoveConversationFromProject = { conversation ->
                removeConversationFromProject(conversation)
            },
            onHomeNewConversationInContext = agentState.currentConversationProject?.let { project ->
                { createConversation(projectId = project.id) }
            },
            onEditCurrentProject = agentState.currentConversationProject?.let { project ->
                {
                    projectEditorRequest = ProjectEditorRequest(editingProject = project)
                }
            },
            onSelectAssistant = { id -> agentState.selectAssistant(id) },
            onEditAssistant = { id -> pushFromDrawer(AppRoute.AssistantEdit(id)) },
            onOpenAssistants = { pushFromDrawer(AppRoute.Assistants()) },
            onOpenUsageStats = { pushFromDrawer(AppRoute.UsageStats) },
            onOpenSkills = { pushFromDrawer(AppRoute.Skills) },
            onOpenScheduledTasks = { pushFromDrawer(AppRoute.ScheduledTasks) },
            onOpenPermissions = { pushFromDrawer(AppRoute.Permissions) },
            onOpenSettings = { pushFromDrawer(AppRoute.Settings) },
            onOpenModelProviders = { pushFromDrawer(AppRoute.ModelProviders) },
        ) { padding ->
            val layoutDirection = LocalLayoutDirection.current
            val isHomeRoute = route is AppRoute.Home
            val homeTopInset = if (isHomeRoute) padding.calculateTopPadding() else 0.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isHomeRoute) {
                            // 聊天首页保留顶部延伸区，让消息滚进顶栏后方呈现渐进毛玻璃模糊；
                            // 顶栏高度经 LocalChatHomeTopBarInset 下发给列表 contentPadding.top。
                            Modifier.padding(
                                start = padding.calculateStartPadding(layoutDirection),
                                end = padding.calculateEndPadding(layoutDirection),
                                bottom = padding.calculateBottomPadding(),
                            )
                        } else {
                            Modifier.padding(padding)
                        },
                    ),
            ) {
                CompositionLocalProvider(
                    LocalChatHomeTopBarInset provides homeTopInset,
                    LocalStreamingMarkdownStates provides streamingMarkdownCache.forConversation(
                        agentState.conversationPaneState.selectedConversationId ?: "new-conversation",
                    ),
                ) {
                    content()
                }
            }
        }
        }
    }

    val swipeBackDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        NavSwipeDirection.RightToLeft
    } else {
        NavSwipeDirection.LeftToRight
    }
    val swipeDismiss = swipeBackDirection.takeIf {
        LocalAppearanceSettings.current.swipeDismissEnabled
    }
    // 副屏恢复进行中不能被滑走；其余时间任务偏好页跟其他设置页一样可以横滑返回。
    var taskRecoveryWorking by remember { mutableStateOf(false) }
    val taskPreferenceSwipeDismiss = if (taskRecoveryWorking) NavSwipeDirection.None else swipeDismiss
    // Draw-phase atomics only. The boolean is published on a later frame, and only when it changes,
    // so a swipe cannot write snapshot state from the graphics layer on every sampled frame.
    val navigationActive = remember { mutableStateOf(false) }
    val navigationTransition = remember {
        chatNavigationActivityTransition { active ->
            if (navigationActive.value != active) navigationActive.value = active
        }
    }
    DisposableEffect(navigationTransition) {
        onDispose { navigationTransition.cancel() }
    }
    CompositionLocalProvider(
        io.github.mangi.eta.ui.components.LocalConversationSubAgentEditor provides subAgentEditor,
        LocalChatTransitionActive provides navigationActive.value,
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
    NavDisplay(
        backStack = backStack,
        onBack = { popRoute() },
        transition = navigationTransition.transition,
        effects = NavDisplayEffects(
            cornerClipRadius = rememberNavSystemCornerRadius(),
        ),
    ) {
            entry<AppRoute.Home>(swipeDismiss = swipeDismiss) {
                RoutedShell(route = AppRoute.Home) {
                    AgentHomeScreen(
                        stateProvider = { agentState.homeState },
                        conversationMentions = io.github.mangi.eta.ui.model.ConversationMentionInputUi(
                            conversations = agentState.conversationPaneState.historyConversations,
                            currentConversationId = agentState.conversationPaneState.selectedConversationId,
                            pending = shellHomeState.pendingConversationMentions,
                            onAttach = agentState::attachConversationMention,
                            onRemove = agentState::removeConversationMention,
                        ),
                        modelPickerState = agentState.modelPickerState,
                        autoCompressEnabled = agentState.autoCompressEnabled,
                        requestOverheadTokens = agentState.requestOverheadTokens,
                        measuredContextTokens = { agentState.measuredContextTokens },
                        billedOverheadTokens = agentState.billedOverheadTokens,
                        conversationKey = agentState.conversationPaneState.selectedConversationId,
                        draftField = agentState.currentDraftField(),
                        onAction = { action ->
                            when (action) {
                                AgentHomeAction.CycleGptSpeedMode -> agentState.cycleGptSpeedMode()
                                is AgentHomeAction.ReasoningEffortChanged ->
                                    agentState.updateReasoningEffort(action.effort)
                                is AgentHomeAction.ContextTaskSelected -> agentState.selectContextTask(action.taskId, usageConversationId)
                                is AgentHomeAction.ModelSelected -> agentState.selectModel(action.modelId, action.providerId)
                                is AgentHomeAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                AgentHomeAction.StopRun -> agentState.pauseCurrentRun()
                                AgentHomeAction.ContinueRun -> agentState.continuePausedGeneration()
                                AgentHomeAction.AbortPausedRun -> stopMainReply()
                                is AgentHomeAction.AssistantSelected -> agentState.selectAssistant(action.id)
                                is AgentHomeAction.ImageAttached -> agentState.attachImage(action.uri)
                                is AgentHomeAction.VideoAttached -> agentState.attachVideo(action.uri)
                                is AgentHomeAction.RemoveImage -> agentState.removePendingImage(action.id)
                                is AgentHomeAction.FilesAttached -> agentState.attachFiles(action.uris)
                                is AgentHomeAction.FolderAttached -> agentState.attachFolder(action.uri)
                                is AgentHomeAction.FilePathAttached -> agentState.attachFilePath(action.path)
                                is AgentHomeAction.RemoveFileReference ->
                                    agentState.removePendingFileReference(action.id)
                                is AgentHomeAction.EditMessage -> agentState.beginMessageEdit(action.id)
                                AgentHomeAction.CancelMessageEdit -> agentState.cancelMessageEdit()
                                is AgentHomeAction.DeleteMessage -> {
                                    agentState.messageDeleteImpact(action.id)?.let { impact ->
                                        messageDeleteTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentHomeAction.RegenerateMessage -> {
                                    val impact = agentState.messageRevisionImpact(action.id)
                                    if (impact?.laterTurnCount == 0) {
                                        agentState.regenerateMessage(action.id)
                                    } else if (impact != null) {
                                        messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentHomeAction.BranchMessage -> agentState.branchConversation(action.id)
                                is AgentHomeAction.QuestionDraftChanged -> agentState.updateQuestionDraft(action.conversationId, action.questionId, action.answer)
                                is AgentHomeAction.SubmitQuestionAnswer -> agentState.submitQuestionAnswer(action.conversationId, action.questionId)
                                AgentHomeAction.OpenTools -> pushRoute(AppRoute.Tools)
                                AgentHomeAction.OpenSkills -> pushRoute(AppRoute.Skills)
                                AgentHomeAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                AgentHomeAction.OpenSystemEnhance -> pushRoute(AppRoute.SystemEnhance)
                                AgentHomeAction.OpenSettings -> pushRoute(AppRoute.Settings)
                                AgentHomeAction.OpenBrowser -> pushRoute(AppRoute.Browser)
                                is AgentHomeAction.SlashCommand -> handleSlashCommand(action.id)
                                is AgentHomeAction.EditAssistant -> pushRoute(AppRoute.AssistantEdit(action.id))
                                AgentHomeAction.ExpandRunTrace -> Unit
                            }
                        },
                        isDrawerOpen = conversationPaneOpen,
                        scrollToMessageId = agentState.pendingScrollToMessageId,
                        onScrollToMessageConsumed = agentState::consumePendingScrollToMessage,
                        emptyContent = agentState.currentConversationProject?.let { project ->
                            { modifier ->
                                ProjectEmptyChatState(
                                    project = project,
                                    onEditProject = {
                                        projectEditorRequest =
                                            ProjectEditorRequest(editingProject = project)
                                    },
                                    onOpenWorkspaceFiles = { pushRoute(AppRoute.Workspace) },
                                    onOpenTerminal = { pushRoute(AppRoute.Terminal) },
                                    modifier = modifier,
                                )
                            }
                        },
                        inputPlaceholderOverride =
                            if (agentState.conversationPaneState.selectedConversationId == null) {
                                agentState.currentConversationProject?.let { project ->
                                    stringResource(
                                        R.string.project_hub_input_placeholder,
                                        project.name,
                                    )
                                }
                            } else {
                                null
                            },
                    )
                }
            }
            entry<AppRoute.Chat>(swipeDismiss = swipeDismiss) {
                RoutedShell(route = AppRoute.Chat) {
                    AgentChatScreen(
                        stateProvider = { agentState.homeState },
                        conversationMentions = io.github.mangi.eta.ui.model.ConversationMentionInputUi(
                            conversations = agentState.conversationPaneState.historyConversations,
                            currentConversationId = agentState.conversationPaneState.selectedConversationId,
                            pending = shellHomeState.pendingConversationMentions,
                            onAttach = agentState::attachConversationMention,
                            onRemove = agentState::removeConversationMention,
                        ),
                        modelPickerState = agentState.modelPickerState,
                        autoCompressEnabled = agentState.autoCompressEnabled,
                        requestOverheadTokens = agentState.requestOverheadTokens,
                        measuredContextTokens = { agentState.measuredContextTokens },
                        billedOverheadTokens = agentState.billedOverheadTokens,
                        conversationKey = agentState.conversationPaneState.selectedConversationId,
                        draftField = agentState.currentDraftField(),
                        onAction = { action ->
                            when (action) {
                                AgentChatAction.NavigateBack -> popRoute()
                                AgentChatAction.CycleGptSpeedMode -> agentState.cycleGptSpeedMode()
                                is AgentChatAction.ReasoningEffortChanged ->
                                    agentState.updateReasoningEffort(action.effort)
                                is AgentChatAction.ContextTaskSelected -> agentState.selectContextTask(action.taskId, usageConversationId)
                                is AgentChatAction.ModelSelected -> agentState.selectModel(action.modelId, action.providerId)
                                is AgentChatAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                AgentChatAction.StopRun -> agentState.pauseCurrentRun()
                                AgentChatAction.ContinueRun -> agentState.continuePausedGeneration()
                                AgentChatAction.AbortPausedRun -> stopMainReply()
                                is AgentChatAction.AssistantSelected -> agentState.selectAssistant(action.id)
                                AgentChatAction.OpenBrowser -> pushRoute(AppRoute.Browser)
                                is AgentChatAction.SlashCommand -> handleSlashCommand(action.id)
                                is AgentChatAction.EditAssistant -> pushRoute(AppRoute.AssistantEdit(action.id))
                                is AgentChatAction.ImageAttached -> agentState.attachImage(action.uri)
                                is AgentChatAction.VideoAttached -> agentState.attachVideo(action.uri)
                                is AgentChatAction.RemoveImage -> agentState.removePendingImage(action.id)
                                is AgentChatAction.FilesAttached -> agentState.attachFiles(action.uris)
                                is AgentChatAction.FolderAttached -> agentState.attachFolder(action.uri)
                                is AgentChatAction.FilePathAttached -> agentState.attachFilePath(action.path)
                                is AgentChatAction.RemoveFileReference ->
                                    agentState.removePendingFileReference(action.id)
                                is AgentChatAction.EditMessage -> agentState.beginMessageEdit(action.id)
                                AgentChatAction.CancelMessageEdit -> agentState.cancelMessageEdit()
                                is AgentChatAction.DeleteMessage -> {
                                    agentState.messageDeleteImpact(action.id)?.let { impact ->
                                        messageDeleteTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentChatAction.RegenerateMessage -> {
                                    val impact = agentState.messageRevisionImpact(action.id)
                                    if (impact?.laterTurnCount == 0) {
                                        agentState.regenerateMessage(action.id)
                                    } else if (impact != null) {
                                        messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentChatAction.BranchMessage -> agentState.branchConversation(action.id)
                                is AgentChatAction.QuestionDraftChanged -> agentState.updateQuestionDraft(action.conversationId, action.questionId, action.answer)
                                is AgentChatAction.SubmitQuestionAnswer -> agentState.submitQuestionAnswer(action.conversationId, action.questionId)
                            }
                        },
                    )
                }
            }
            entry<AppRoute.Browser>(swipeDismiss = swipeDismiss) {
                // Migrate a restored legacy route to a modal over the preceding screen.
                LaunchedEffect(Unit) {
                    navigator.pop()
                    browserSheetVisible = true
                }
            }
            entry<AppRoute.Terminal>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) { requestExecutionNotifications() }
                RoutedShell(route = AppRoute.Terminal) {
                    TerminalEntryScreen(
                        terminalStore = appViewModel.terminalStore,
                        consoleStore = appViewModel.consoleStore,
                        onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                    )
                }
            }
            entry<AppRoute.Haptics>(swipeDismiss = swipeDismiss) {
                HapticsSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.AgentTaskPreference>(swipeDismiss = taskPreferenceSwipeDismiss) {
                AgentTaskPreferenceScreen(
                    onBack = ::popRoute,
                    onRecoveryWorkingChanged = { taskRecoveryWorking = it },
                )
            }
            // Compatibility alias for a restored old back stack; there is no separate recovery page.
            entry<AppRoute.VirtualDisplayRecovery>(swipeDismiss = taskPreferenceSwipeDismiss) {
                AgentTaskPreferenceScreen(
                    onBack = ::popRoute,
                    onRecoveryWorkingChanged = { taskRecoveryWorking = it },
                )
            }
            entry<AppRoute.Tools>(swipeDismiss = swipeDismiss) {
                AgentToolsScreen(
                    state = agentState.toolsState,
                    onAction = { action ->
                        when (action) {
                            AgentToolsAction.NavigateBack -> popRoute()
                            AgentToolsAction.OpenBrowser -> pushRoute(AppRoute.Browser)
                            AgentToolsAction.OpenImageGenSettings -> pushRoute(AppRoute.ImageGenSettings)
                            AgentToolsAction.OpenEnhancements -> pushRoute(AppRoute.SystemEnhance)
                            AgentToolsAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                        }
                    },
                )
            }
            entry<AppRoute.Skills>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    agentState.refreshSkills()
                }
                AgentSkillsScreen(
                    state = agentState.skillsState,
                    onAction = { action ->
                        when (action) {
                            AgentSkillsAction.NavigateBack -> popRoute()
                            is AgentSkillsAction.ImportZip -> agentState.importSkillZip(action.uri)
                            AgentSkillsAction.ConfirmZipReplacement -> agentState.confirmSkillZipReplacement()
                            AgentSkillsAction.CancelZipReplacement -> agentState.cancelSkillZipReplacement()
                            AgentSkillsAction.DismissNotice -> agentState.dismissSkillNotice()
                            is AgentSkillsAction.ToggleSkill -> agentState.toggleSkill(action.skillId, action.enabled)
                            is AgentSkillsAction.DeleteSkill -> agentState.deleteSkill(action.skillId)
                            is AgentSkillsAction.ReinstallBuiltin -> agentState.reinstallBuiltin(action.skillId)
                        }
                    },
                )
            }
            entry<AppRoute.Permissions>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    agentState.refreshPermissionHealth()
                }
                // 保护开关请求进行中守卫：照旧开关写法，回调里复位。setEnabled 回调在主线程
                // （AccessibilityProtectionClient 用 mainHandler 做广播调度），
                // 回调里直接 Toast / refresh，无需切线程。
                var protectionPending by remember { mutableStateOf(false) }
                PermissionHealthScreen(
                    state = agentState.permissionHealthState,
                    protectionPending = protectionPending,
                    onAction = { action ->
                        when (action) {
                            PermissionHealthAction.NavigateBack -> popRoute()
                            is PermissionHealthAction.ToggleAccessibilityProtection -> {
                                if (!protectionPending) {
                                    protectionPending = true
                                    AccessibilityProtectionClient.setEnabled(
                                        context = context,
                                        enabled = action.enabled,
                                    ) { result ->
                                        protectionPending = false
                                        val failureMessage = when (result.status) {
                                            AccessibilityProtectionClient.ControlStatus.APPLIED -> null
                                            AccessibilityProtectionClient.ControlStatus.UNAVAILABLE ->
                                                context.getString(R.string.accessibility_protection_unavailable)
                                            AccessibilityProtectionClient.ControlStatus.REJECTED ->
                                                context.getString(R.string.accessibility_protection_rejected)
                                        }
                                        if (failureMessage != null) {
                                            Toast.makeText(
                                                context.applicationContext,
                                                failureMessage,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        // 无论成功失败都重读：成功后保护状态与
                                        // accessibilityGranted 一起刷新；失败后读回真实值，
                                        // 开关回弹，不停在拨动后的假状态上。
                                        agentState.refreshPermissionHealth()
                                    }
                                }
                            }
                            is PermissionHealthAction.OpenItemAction -> {
                                when (action.itemId) {
                                    "accessibility" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        }
                                    }
                                    "overlay" -> {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                    "background" -> {
                                        if (RootAccess.isGranted && Build.MANUFACTURER.lowercase() in setOf("oppo", "realme", "oneplus")) {
                                            uiScope.launch(Dispatchers.IO) {
                                                BoundedRootCommandExecutor(AndroidAgentLogger).use {
                                                    it.execute(
                                                        "am start --user current -n " +
                                                            "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity " +
                                                            "--es title YUNKe --es pkgName io.github.mangi.eta --es drainType APP",
                                                    )
                                                }
                                            }
                                        } else {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                            }
                                        }
                                    }
                                    "app_list" -> {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                    "location" -> {
                                        when (DeviceLocationProvider.accessState(context)) {
                                            DeviceLocationProvider.AccessState.DENIED -> {
                                                locationPermissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                    )
                                                )
                                            }
                                            DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            DeviceLocationProvider.AccessState.DISABLED -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                                    )
                                                }
                                            }
                                            DeviceLocationProvider.AccessState.AVAILABLE -> {
                                                agentState.refreshPermissionHealth()
                                            }
                                        }
                                    }
                                    "notification_history" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    }
                                    "usage_access" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                        }
                                    }
                                    "notifications" -> {
                                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                                    }
                                    "root" -> pushRoute(AppRoute.SystemEnhance)
                                }
                            }
                        }
                    },
                )
            }
            entry<AppRoute.AssistantTakeover>(swipeDismiss = swipeDismiss) {
                SystemTakeoverSettingsScreen(
                    onBack = ::popRoute,
                    onNavigate = ::pushRoute,
                )
            }
            entry<AppRoute.SystemEnhance>(swipeDismiss = swipeDismiss) {
                SystemEnhanceScreen(
                    onAction = { action ->
                        when (action) {
                            AgentSystemEnhanceAction.NavigateBack -> popRoute()
                            AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                            AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                        }
                    },
                )
            }
            entry<AppRoute.Workspace>(swipeDismiss = swipeDismiss) {
                WorkspaceScreen(onBack = ::popRoute)
            }
            entry<AppRoute.SessionWorkbench>(swipeDismiss = swipeDismiss) {
                val selectedConversationId = agentState.conversationPaneState.selectedConversationId
                val conversationTitle = selectedConversationId?.let { id ->
                    agentState.conversationPaneState.conversations.find { it.id == id }?.title
                }.orEmpty().ifBlank { context.getString(R.string.app_name) }
                io.github.mangi.eta.ui.screens.workbench.SessionWorkbenchScreen(
                    conversationId = selectedConversationId,
                    conversationTitle = conversationTitle,
                    messages = agentState.homeState.messages,
                    subAgents = shellHomeState.childStatusRoster,
                    onBack = ::popRoute,
                    onOpenBrowser = { pushRoute(AppRoute.Browser) },
                    onOpenTerminal = { pushRoute(AppRoute.Terminal) },
                    onOpenWorkspaceScreen = { pushRoute(AppRoute.Workspace) },
                    onJumpToMessage = { messageId ->
                        agentState.openHistorySearchHit(
                            io.github.mangi.eta.ui.model.MessageSearchHit(
                                conversationId = selectedConversationId.orEmpty(),
                                conversationTitle = conversationTitle,
                                messageId = messageId,
                                snippet = "",
                                roleLabel = "",
                            ),
                        )
                        popRoute()
                    },
                )
            }
            entry<AppRoute.UsageStats>(swipeDismiss = swipeDismiss) {
                UsageStatsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ManageChats>(swipeDismiss = swipeDismiss) {
                ManageChatsScreen(
                    conversations = agentState.conversationPaneState.historyConversations,
                    onBack = ::popRoute,
                    onOpenConversation = { conversationId ->
                        selectConversation(conversationId)
                        popRoute()
                    },
                    onTogglePin = { conversationId ->
                        agentState.toggleConversationPinned(conversationId)
                    },
                    onDeleteConversation = { conversation ->
                        agentState.deleteConversation(conversation.id)
                    },
                    onDeleteAll = { agentState.deleteAllConversations() },
                    onSearchHistory = { query -> agentState.searchHistory(query) },
                    onOpenHistoryHit = { hit ->
                        agentState.openHistorySearchHit(hit)
                        popRoute()
                    },
                )
            }
            entry<AppRoute.Settings>(swipeDismiss = swipeDismiss) {
                SettingsScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                    currentProviderId = shellHomeState.providerId,
                    currentModelId = shellHomeState.modelId,
                )
            }
            entry<AppRoute.SettingsModel>(swipeDismiss = swipeDismiss) {
                SettingsModelScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                    currentProviderId = shellHomeState.providerId,
                    currentModelId = shellHomeState.modelId,
                )
            }
            entry<AppRoute.SettingsExtensions>(swipeDismiss = swipeDismiss) {
                SettingsExtensionsScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.SettingsTools>(swipeDismiss = swipeDismiss) {
                SettingsToolsScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.SettingsGeneral>(swipeDismiss = swipeDismiss) {
                SettingsGeneralScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.AuxiliaryVision>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.ModelFeatureSettingsScreen(
                    feature = io.github.mangi.eta.agent.model.ModelFeature.VISION, onBack = ::popRoute)
            }
            entry<AppRoute.SubAgents>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.SubAgentSettingsScreen(onBack = ::popRoute,
                    isCurrentRoute = backStack.lastOrNull() == AppRoute.SubAgents)
            }
            entry<AppRoute.TitleModel>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.IndependentModelSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.WebToolsSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.tools.WebToolsSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ImageGenSettings>(swipeDismiss = swipeDismiss) {
                ImageGenSettingsScreen(
                    onBack = ::popRoute,
                    onOpenGallery = { pushRoute(AppRoute.ImageGenGallery) },
                )
            }
            entry<AppRoute.ImageGenGallery>(swipeDismiss = swipeDismiss) {
                ImageGenGalleryScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ScheduledTasks>(swipeDismiss = swipeDismiss) {
                ScheduledTasksScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ScheduledTaskDetail>(swipeDismiss = swipeDismiss) { route ->
                ScheduledTaskDetailScreen(
                    taskId = route.taskId,
                    onNavigate = { target -> pushRoute(target) },
                    onOpenRun = { run, task, isLive ->
                        val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
                            ?: return@ScheduledTaskDetailScreen
                        uiScope.launch {
                            val opened = agentState.openScheduledTaskRun(
                                runId = run.id,
                                archiveConversationKey = archiveKey,
                                taskTitle = task.name,
                                taskPrompt = task.prompt,
                                isRunning = isLive,
                            )
                            if (opened) {
                                focusManager.clearFocus()
                                conversationPaneOpen = false
                                navigator.popToHome()
                            } else {
                                Toast.makeText(
                                    context,
                                    "该次运行暂无可查看的对话记录",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ScheduledTaskEditor>(swipeDismiss = swipeDismiss) { route ->
                ScheduledTaskEditorScreen(
                    taskId = route.taskId,
                    presetId = route.presetId,
                    onSaved = { savedId ->
                        if (route.taskId.isNullOrBlank()) {
                            navigator.replace(AppRoute.ScheduledTaskDetail(savedId))
                        } else {
                            popRoute()
                        }
                    },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ErrorReconnectSettings>(swipeDismiss = swipeDismiss) {
                ErrorReconnectSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.VoiceSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.VoiceSettingsScreen(onBack = ::popRoute)
            }
            // Retain serialized legacy routes, but show the same unified voice surface.
            entry<AppRoute.TtsSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.VoiceSettingsScreen(onBack = ::popRoute,
                    initialSection = io.github.mangi.eta.ui.VoiceSettingsSection.READ_ALOUD)
            }
            entry<AppRoute.SpeechSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.VoiceSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.VoiceModeSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.VoiceSettingsScreen(onBack = ::popRoute,
                    initialSection = io.github.mangi.eta.ui.VoiceSettingsSection.CONVERSATION)
            }
            entry<AppRoute.AppearanceSettings>(swipeDismiss = swipeDismiss) {
                AppearanceSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.DataBackup>(swipeDismiss = swipeDismiss) {
                DataBackupScreen(
                    context = context,
                    onBack = ::popRoute,
                    onExport = agentState::exportBackup,
                    onImport = { input ->
                        val summary = agentState.importBackup(input)
                            summary
                    },
                )
            }
            entry<AppRoute.Memory>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    agentState.refreshMemory()
                }
                AgentMemoryScreen(
                    state = agentState.memoryState,
                    onAction = { action ->
                        when (action) {
                            AgentMemoryAction.NavigateBack -> popRoute()
                            is AgentMemoryAction.ToggleEnabled -> agentState.setMemoryEnabled(action.enabled)
                            is AgentMemoryAction.DraftChanged -> agentState.updateMemoryDraft(action.content)
                            AgentMemoryAction.Save -> agentState.saveMemory()
                            AgentMemoryAction.Clear -> agentState.clearMemory()
                            AgentMemoryAction.DismissNotice -> agentState.dismissMemoryNotice()
                        }
                    },
                )
            }
            entry<AppRoute.LinuxEnvironment>(swipeDismiss = swipeDismiss) {
                LinuxEnvironmentScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.SharedFolders>(swipeDismiss = swipeDismiss) {
                SharedFoldersScreen(
                    context = context,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.LinuxFiles>(swipeDismiss = swipeDismiss) { route ->
                LinuxFilesScreen(
                    context = context,
                    distribution = route.distribution,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ModelProviders>(swipeDismiss = swipeDismiss) {
                ModelProviderListScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                    currentProviderId = shellHomeState.providerId,
                )
            }
            entry<AppRoute.McpServers>(swipeDismiss = swipeDismiss) {
                McpServersScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.McpServerHost>(swipeDismiss = swipeDismiss) {
                McpServerHostScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.McpServerCalls>(swipeDismiss = swipeDismiss) {
                McpServerCallsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.McpServerDetail>(swipeDismiss = swipeDismiss) { route ->
                McpServerDetailScreen(
                    serverId = route.serverId,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ModelProviderDetail>(swipeDismiss = swipeDismiss) { route ->
                ModelProviderDetailScreen(
                    providerId = route.providerId,
                    onBack = ::popRoute,
                    currentModelId = shellHomeState.modelId,
                    onSelectCurrentModel = { modelId ->
                        agentState.selectModel(modelId, route.providerId)
                    },
                )
            }
            entry<AppRoute.ContextCompression>(swipeDismiss = swipeDismiss) {
                ContextCompressionSettingsScreen(
                    context = context,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.Assistants>(swipeDismiss = swipeDismiss) { route ->
                AssistantsScreen(
                    picker = route.picker,
                    onNavigate = { destination -> pushRoute(destination) },
                    onBack = ::popRoute,
                    selectedAssistantId = shellHomeState.assistantId.ifBlank { null },
                    onSelectAssistant = agentState::selectAssistant,
                )
            }
            entry<AppRoute.AssistantEdit>(swipeDismiss = swipeDismiss) { route ->
                AssistantEditScreen(
                    assistantId = route.assistantId,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ModelProviderAuthMethod>(swipeDismiss = swipeDismiss) { route ->
                ProviderAuthMethodScreen(
                    providerType = route.providerType,
                    onNavigate = { destination -> pushRoute(destination) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ModelProviderNew>(swipeDismiss = swipeDismiss) { route ->
                ModelProviderDetailScreen(
                    newType = route.providerType,
                    authMode = route.authMode,
                    onBack = ::popRoute
                )
            }
    }

    AgentPendingChildStopDialog(agentState.conversationPaneState.selectedConversationId)

    if (browserSheetVisible) {
        AgentBrowserScreen(onDismiss = { browserSheetVisible = false }, conversationId = agentState.conversationPaneState.selectedConversationId)
    }

    conversationRenameTarget?.let { conversation ->
        var renameInput by remember(conversation.id) { mutableStateOf(conversation.title) }
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_rename_title),
            onDismissRequest = { conversationRenameTarget = null },
            confirmText = stringResource(R.string.action_save),
            confirmEnabled = renameInput.isNotBlank(),
            onCancel = { conversationRenameTarget = null },
            onConfirm = {
                        agentState.renameConversation(conversation.id, renameInput)
                        conversationRenameTarget = null
                    },
        ) {
                TextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = stringResource(R.string.conversation_rename_hint),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
        }
    }

    agentState.contextBudgetPrompt?.takeIf {
        it.conversationId == agentState.conversationPaneState.selectedConversationId
    }?.let { prompt ->
        ContextBudgetPromptDialog(
            reason = prompt.reason,
            onDismiss = agentState::dismissContextBudgetPrompt,
            onCompactThisRun = { agentState.allowCurrentRunCompaction(prompt.runId) },
            onStop = { stopMainReply() },
        )
    }

    if (conversationExportConfirmation) {
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_export_title),
            summary = stringResource(R.string.conversation_export_summary),
            onDismissRequest = {
                conversationExportConfirmation = false
                conversationExportId = null
            },
            confirmText = stringResource(R.string.conversation_export_choose_location),
            onCancel = {
                conversationExportConfirmation = false
                conversationExportId = null
            },
            onConfirm = {
                conversationExportConfirmation = false
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                val title = conversationExportTitle.replace(Regex("""[\\/:*?"<>|]"""), "_").take(40)
                conversationExportLauncher.launch("YUNKe-$title-$stamp.zip")
            },
        )
    }

    CompressConversationDialog(
        show = showSlashCompressDialog,
        isCompressing = shellHomeState.isCompressingContext || shellHomeState.isWaitingForCompression,
        onDismiss = { showSlashCompressDialog = false },
        onConfirm = { providerId, modelId, onFinished ->
            agentState.compressCurrentConversation(providerId, modelId, onFinished)
        },
    )

    if (conversationExportMarkdownConfirmation) {
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_export_markdown_title),
            summary = stringResource(R.string.conversation_export_markdown_summary),
            onDismissRequest = {
                conversationExportMarkdownConfirmation = false
                conversationExportMarkdownId = null
            },
            confirmText = stringResource(R.string.conversation_export_markdown_choose_location),
            onCancel = {
                conversationExportMarkdownConfirmation = false
                conversationExportMarkdownId = null
            },
            onConfirm = {
                conversationExportMarkdownConfirmation = false
                conversationExportMarkdownLauncher.launch(
                    ConversationMarkdownExporter.defaultFileName(
                        title = conversationExportMarkdownTitle,
                        fallback = context.getString(R.string.conversation_export_default_name),
                    )
                )
            },
        )
    }

    conversationDeleteTarget?.let { conversation ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_delete_title),
            summary = stringResource(R.string.conversation_delete_message),
            onDismissRequest = { conversationDeleteTarget = null },
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onCancel = { conversationDeleteTarget = null },
            onConfirm = {
                agentState.deleteConversation(conversation.id)
                conversationDeleteTarget = null
            },
        )
    }

    conversationMoveTarget?.let { conversation ->
        WindowDialog(
            show = true,
            title = stringResource(R.string.drawer_move_to_folder),
            onDismissRequest = { conversationMoveTarget = null },
        ) {
            Column {
                val folders = agentState.conversationPaneState.folders
                MoveFolderOption(
                    label = stringResource(R.string.drawer_chats_chip),
                    selected = conversation.folderId.isNullOrBlank(),
                    onClick = {
                        agentState.moveConversationToFolder(conversation.id, null)
                        conversationMoveTarget = null
                    },
                )
                folders.forEach { folder ->
                    MoveFolderOption(
                        label = folder.name,
                        selected = conversation.folderId == folder.id,
                        onClick = {
                            agentState.moveConversationToFolder(conversation.id, folder.id)
                            conversationMoveTarget = null
                        },
                    )
                }
            }
        }
    }

    val activeEditor = projectEditorRequest
    ProjectEditorSheet(
        show = activeEditor != null,
        editingProject = activeEditor?.editingProject,
        onDismiss = { projectEditorRequest = null },
        onSave = { draft ->
            val request = projectEditorRequest
            projectEditorRequest = null
            if (request != null) {
                val editing = request.editingProject
                if (editing == null) {
                    agentState.createProject(
                        name = draft.name,
                        workingDirKind = draft.workingDirKind,
                        workingDirPath = draft.workingDirPath,
                        createWorkspaceDirIfMissing = draft.createWorkspaceDirIfMissing,
                        openAfterCreate = request.moveConversationIds.isEmpty(),
                        moveConversationIds = request.moveConversationIds,
                        onCreated = { created ->
                            if (request.moveConversationIds.isNotEmpty()) {
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.project_moved_toast,
                                        created.name,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                } else {
                    agentState.updateProject(
                        project = editing.copy(
                            name = draft.name,
                            workingDirKind = draft.workingDirKind,
                            workingDirPath = draft.workingDirPath,
                        ),
                        createWorkspaceDirIfMissing = draft.createWorkspaceDirIfMissing,
                    )
                }
            }
        },
    )

    val activeMove = moveToProjectRequest
    MoveToProjectSheet(
        show = activeMove != null,
        projects = agentState.conversationPaneState.projects,
        currentProjectId = activeMove?.conversations
            ?.map { it.projectId }
            ?.distinct()
            ?.singleOrNull(),
        canRemoveFromProject = activeMove?.conversations?.any { it.projectId != null } == true,
        onDismiss = { moveToProjectRequest = null },
        onSelectProject = { targetProjectId ->
            val request = moveToProjectRequest
            moveToProjectRequest = null
            if (request != null) {
                agentState.moveConversationsToProject(
                    request.conversations.map { it.id },
                    targetProjectId,
                )
                agentState.projects.firstOrNull { it.id == targetProjectId }?.let { target ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.project_moved_toast, target.name),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onRemoveFromProject = {
            val request = moveToProjectRequest
            moveToProjectRequest = null
            if (request != null) {
                agentState.moveConversationsToProject(
                    request.conversations.map { it.id },
                    null,
                )
                Toast.makeText(
                    context,
                    context.getString(R.string.project_removed_toast),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        },
        onCreateProjectAndMove = {
            val request = moveToProjectRequest
            moveToProjectRequest = null
            if (request != null) {
                projectEditorRequest = ProjectEditorRequest(
                    editingProject = null,
                    moveConversationIds = request.conversations.map { it.id },
                )
            }
        },
    )

    projectDeleteTarget?.let { project ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.project_delete_confirm_title, project.name),
            summary = stringResource(R.string.project_delete_confirm_message),
            onDismissRequest = { projectDeleteTarget = null },
            confirmText = stringResource(R.string.project_delete),
            destructive = true,
            onCancel = { projectDeleteTarget = null },
            onConfirm = {
                agentState.deleteProject(project.id)
                projectDeleteTarget = null
            },
        )
    }

    messageDeleteTarget?.let { target ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_delete_message_title),
            summary = if (target.laterTurnCount == 0) {
                stringResource(R.string.conversation_delete_message_body)
            } else {
                pluralStringResource(
                    R.plurals.conversation_delete_later_turns,
                    target.laterTurnCount,
                    target.laterTurnCount,
                )
            },
            onDismissRequest = { messageDeleteTarget = null },
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onCancel = { messageDeleteTarget = null },
            onConfirm = {
                agentState.deleteMessageTurn(target.messageId)
                messageDeleteTarget = null
            },
        )
    }

    AppUpdateDialog(
        offer = updateOffer,
        currentVersion = currentVersion,
        onDismiss = { updateOffer = null },
    )

    messageRegenerateTarget?.let { target ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.conversation_regenerate_title),
            summary = if (target.laterTurnCount == 0) {
                stringResource(R.string.conversation_regenerate_current_turn)
            } else {
                pluralStringResource(
                    R.plurals.conversation_regenerate_later_turns,
                    target.laterTurnCount,
                    target.laterTurnCount,
                )
            },
            onDismissRequest = { messageRegenerateTarget = null },
            confirmText = stringResource(R.string.action_regenerate),
            destructive = true,
            onCancel = { messageRegenerateTarget = null },
            onConfirm = {
                agentState.regenerateMessage(target.messageId)
                messageRegenerateTarget = null
            },
        )
    }
    } // task controls overlay
    } // selected conversation settings context
}

private data class ProjectEditorRequest(
    val editingProject: Project?,
    val moveConversationIds: List<String> = emptyList(),
)

private data class MoveToProjectRequest(
    val conversations: List<ConversationSummaryUi>,
)

private data class MessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
)

private data class ShellHomeState(
    val selectedContextTaskId: String?,
    val isCompressingContext: Boolean,
    val isWaitingForCompression: Boolean,
    val childContexts: List<io.github.mangi.eta.agent.delegation.SubAgentContextStats>,
    val childStatusRoster: List<io.github.mangi.eta.agent.delegation.SubAgentContextStats>,
    val providerId: String,
    val modelId: String,
    val assistantId: String,
    val pendingConversationMentions: List<io.github.mangi.eta.ui.model.PendingConversationMentionUi>,
    val tokenUsage: io.github.mangi.eta.ui.model.ConversationTokenUsageUi,
)
