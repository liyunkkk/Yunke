package io.github.mangi.eta.ui.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import io.github.mangi.eta.ui.icons.MenuLines
import io.github.mangi.eta.ui.icons.NewChatComposeIcon
import io.github.mangi.eta.ui.icons.SessionWorkbenchIcon
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.coui.CouiBackButton
import io.github.mangi.eta.ui.components.coui.CouiFastLargeTopAppBar
import io.github.mangi.eta.ui.components.coui.CouiFastScaffold
import io.github.mangi.eta.ui.components.coui.CouiFastTopAppBar
import io.github.mangi.eta.ui.components.coui.CouiTopAppBarIconButton
import io.github.mangi.eta.ui.components.coui.computeCenteredTopBarTitleMaxWidth
import io.github.mangi.eta.ui.components.coui.computeCenteredTopBarTitleX
import io.github.mangi.eta.ui.components.coui.rememberCouiFastCollapsingState
import io.github.mangi.eta.ui.layout.rememberIsWideScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.haptics.TouchHaptics
import io.github.mangi.eta.data.repository.ProviderBalanceStore
import io.github.mangi.eta.ui.pages.providers.ProviderBalanceIndicator
import io.github.mangi.eta.ui.pages.providers.activityLifecycleOwnerOrNull
import io.github.mangi.eta.ui.pages.providers.hasBalanceIndicatorContent
import io.github.mangi.eta.ui.components.AdaptiveTopAppBar
import io.github.mangi.eta.ui.components.ChatHomeTopBarBackdrop
import io.github.mangi.eta.ui.components.ConversationSidePaneScaffold
import io.github.mangi.eta.ui.components.MiuixBackButton
import io.github.mangi.eta.ui.components.TopBarBackdrop
import io.github.mangi.eta.ui.components.captureForTopBar
import io.github.mangi.eta.ui.components.rememberTopBarBackdrop
import io.github.mangi.eta.ui.components.topBarContainerColor
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.agent.delegation.SubAgentContextStats
import io.github.mangi.eta.ui.model.ConversationTokenUsageUi
import io.github.mangi.eta.ui.model.MessageSearchHit
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Agent App 统一壳层。
 *
 * - 负责全局 Scaffold、状态栏/横向安全边距、顶层工具栏。
 * - 首页工具栏只保留历史入口与溢出菜单（新建对话、终端、浏览器），保持聊天舞台干净。
 * - 非首页子路由统一提供返回按钮与标题，避免每个页面各自像独立设置页。
 * - Settings 由标准二级页骨架自己提供 TopAppBar，壳层在此路由不重复绘制。
 */
@Composable
internal fun AgentAppShell(
    currentRoute: AppRoute?,
    isCurrentRoute: Boolean,
    conversationPaneState: ConversationPaneUiState?,
    currentConversationTitle: String? = null,
    isConversationPaneOpen: Boolean,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onDismissConversationPane: () -> Unit,
    onSearchConversations: (String) -> Unit,
    onNewConversation: () -> Unit,
    onOpenWorkbench: () -> Unit = {},
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenWorkspace: () -> Unit,
    autoCompressEnabled: Boolean = false,
    isCompressingContext: Boolean = false,
    onToggleAutoCompress: (Boolean) -> Unit = {},
    onCompressConversation: (
        providerId: String?,
        modelId: String?,
        onFinished: (Boolean) -> Unit,
    ) -> Unit = { _, _, done -> done(false) },
    onSearchHistory: suspend (String) -> List<MessageSearchHit> = { emptyList() },
    onOpenHistoryHit: (MessageSearchHit) -> Unit = {},
    tokenUsage: ConversationTokenUsageUi = ConversationTokenUsageUi(),
    subAgentStatuses: List<SubAgentContextStats> = emptyList(),
    selectedProviderId: String? = null,
    onSelectConversation: (String) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit,
    onConversationDelete: (ConversationSummaryUi) -> Unit,
    onMoveConversationToFolder: (ConversationSummaryUi) -> Unit = {},
    onConversationTogglePin: (ConversationSummaryUi) -> Unit = {},
    onConversationExportMarkdown: (ConversationSummaryUi) -> Unit = {},
    onConversationExport: (ConversationSummaryUi) -> Unit = {},
    onOpenManageChats: () -> Unit = {},
    onSelectFolder: (String?) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    onCreateProject: () -> Unit = {},
    onProjectNewConversation: (String) -> Unit = {},
    onProjectEdit: (String) -> Unit = {},
    onProjectDelete: (String) -> Unit = {},
    onOpenProjectWorkspaceFiles: () -> Unit = {},
    onOpenProjectTerminal: () -> Unit = {},
    onMoveConversationToProject: (ConversationSummaryUi) -> Unit = {},
    onRemoveConversationFromProject: (ConversationSummaryUi) -> Unit = {},
    /** 顶栏新建对话保持当前项目上下文；null 时走普通新建。 */
    onHomeNewConversationInContext: (() -> Unit)? = null,
    onEditCurrentProject: (() -> Unit)? = null,
    selectedAssistantId: String = "",
    onSelectAssistant: (String) -> Unit = {},
    onEditAssistant: (String) -> Unit = {},
    onOpenAssistants: () -> Unit = {},
    onOpenUsageStats: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenScheduledTasks: () -> Unit = {},
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    // App 回到前台时补刷一次余额，并调用 start 以恢复可能已停止的轮询。
    // 这里挂在壳层的 Activity 生命周期上（壳层在每个路由都会组合），
    // 用去抖避免导航导致的观察者重建触发多余请求。
    val balanceContext = LocalContext.current
    val balanceLifecycleOwner = remember(balanceContext) { balanceContext.activityLifecycleOwnerOrNull() }
    val balanceScope = balanceLifecycleOwner?.lifecycleScope
    DisposableEffect(balanceLifecycleOwner) {
        val owner = balanceLifecycleOwner
        val scope = balanceScope
        if (owner == null || scope == null) {
            onDispose { }
        } else {
            ProviderBalanceStore.start(scope)
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastBalanceForegroundRefreshAtMs >= BalanceForegroundRefreshDebounceMs) {
                        lastBalanceForegroundRefreshAtMs = now
                        ProviderBalanceStore.start(scope)
                        ProviderBalanceStore.requestRefresh(scope)
                    }
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
    }

    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    val topBarColor = topBarContainerColor(backdrop)
    val tintedPalette = LocalTintedSurfacePalette.current
    val pageContent: @Composable () -> Unit = {
        if (isCoui) {
            val view = LocalView.current
            val couiDark = CouiTheme.isDark
            val couiPageColors = CouiPageDefaults.themeColors(couiDark)
            val isHome = currentRoute is AppRoute.Home
            val useCompact = isHome || rememberIsWideScreen()
            val collapsingState = if (useCompact || currentRoute is AppRoute.Settings) {
                null
            } else {
                rememberCouiFastCollapsingState()
            }
            val balanceStates by ProviderBalanceStore.states.collectAsState()
            val selectedBalanceState = selectedProviderId?.let(balanceStates::get)
            val routeTitle = titleForRoute(currentRoute, currentConversationTitle)
            val containerColor = tintedPalette?.pageBg
                ?: if (isHome) CouiTheme.colorScheme.surface else couiPageColors.background
            val headerColor = tintedPalette?.backdrop?.top ?: containerColor
            val titleColor = tintedPalette?.ink ?: couiPageColors.title
            val homeBackdrop = if (isHome) rememberTopBarBackdrop(containerColor) else null
            CouiFastScaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {}
                    .then(if (collapsingState != null) Modifier.nestedScroll(collapsingState.nestedScrollConnection) else Modifier),
                containerColor = containerColor,
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
                topBar = {
                    if (currentRoute !is AppRoute.Settings) {
                        val navIcon: @Composable () -> Unit = {
                            if (isHome) {
                                CouiTopAppBarIconButton(
                                    icon = MenuLines,
                                    contentDescription = stringResource(R.string.action_conversation_history),
                                    onClick = {
                                        TouchHaptics.click(view)
                                        onOpenConversationPane()
                                    },
                                    iconSize = 22.dp,
                                    dark = couiDark,
                                    colors = couiPageColors,
                                )
                            } else {
                                CouiBackButton(
                                    onClick = onBack,
                                    dark = couiDark,
                                    colors = couiPageColors,
                                )
                            }
                        }
                        val barActions: @Composable RowScope.() -> Unit = {
                            if (isHome) {
                                if (hasBalanceIndicatorContent(selectedBalanceState)) {
                                    key(selectedProviderId) {
                                        ProviderBalanceIndicator(
                                            state = selectedBalanceState,
                                            modifier = Modifier.padding(end = 6.dp),
                                            animateChanges = true,
                                        )
                                    }
                                }
                                HomeTopBarActionButtons(
                                    onNewConversation = onHomeNewConversationInContext
                                        ?: onNewConversation,
                                    onOpenWorkbench = onOpenWorkbench,
                                    isCoui = true,
                                    couiDark = couiDark,
                                    couiPageColors = couiPageColors,
                                )
                            }
                        }
                        if (isHome && useCompact) {
                            // 聊天首页：标题水平居中 + 顶部渐进毛玻璃模糊（滚过顶栏的消息自然柔化透色）。
                            ChatHomeTopBarBackdrop(
                                backdrop = homeBackdrop,
                                surfaceColor = headerColor,
                                isDark = couiDark,
                            ) {
                                CouiFastTopAppBar(
                                    title = routeTitle,
                                    navigationIcon = navIcon,
                                    actions = barActions,
                                    dark = couiDark,
                                    titleColor = titleColor,
                                    backgroundColor = Color.Transparent,
                                    centerTitle = true,
                                    drawDefaultScrim = false,
                                )
                            }
                        } else if (useCompact) {
                            CouiFastTopAppBar(
                                title = routeTitle,
                                navigationIcon = navIcon,
                                actions = barActions,
                                dark = couiDark,
                                titleColor = titleColor,
                                backgroundColor = headerColor,
                            )
                        } else {
                            CouiFastLargeTopAppBar(
                                title = routeTitle,
                                navigationIcon = navIcon,
                                actions = barActions,
                                collapsingState = collapsingState,
                                dark = couiDark,
                                titleColor = titleColor,
                                backgroundColor = headerColor,
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize()
                    .captureForTopBar(homeBackdrop)
                    .drawTintedBackdrop(tintedPalette?.backdrop)) {
                    content(innerPadding)
                }
            }
        } else {
            val isHomeRoute = currentRoute is AppRoute.Home
            val isDarkTheme = LocalCouiDarkTheme.current ?: false
            Scaffold(
                // Own render node: drawer offset and scrim redraws must not re-record the page.
                modifier = Modifier.fillMaxSize().graphicsLayer {},
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
                topBar = {
                    if (currentRoute !is AppRoute.Settings) {
                        val topBarContent: @Composable () -> Unit = {
                            AgentTopBar(
                                route = currentRoute,
                                scrollBehavior = scrollBehavior,
                                color = if (isHomeRoute) Color.Transparent else topBarColor,
                                onBack = onBack,
                                onOpenConversationPane = onOpenConversationPane,
                                onNewConversation = onHomeNewConversationInContext
                                    ?: onNewConversation,
                                onOpenWorkbench = onOpenWorkbench,
                                onOpenTerminal = onOpenTerminal,
                                onOpenBrowser = onOpenBrowser,
                                onOpenWorkspace = onOpenWorkspace,
                                currentConversationTitle = currentConversationTitle,
                                autoCompressEnabled = autoCompressEnabled,
                                isCompressingContext = isCompressingContext,
                                onToggleAutoCompress = onToggleAutoCompress,
                                onCompressConversation = onCompressConversation,
                                onSearchHistory = onSearchHistory,
                                onOpenHistoryHit = onOpenHistoryHit,
                                tokenUsage = tokenUsage,
                                subAgentStatuses = subAgentStatuses,
                                selectedProviderId = selectedProviderId,
                            )
                        }
                        if (isHomeRoute) {
                            ChatHomeTopBarBackdrop(
                                backdrop = backdrop,
                                surfaceColor = tintedPalette?.backdrop?.top ?: MiuixTheme.colorScheme.surface,
                                isDark = isDarkTheme,
                                content = topBarContent,
                            )
                        } else {
                            TopBarBackdrop(backdrop, content = topBarContent)
                        }
                    }
                },
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .captureForTopBar(backdrop)
                        .drawTintedBackdrop(tintedPalette?.backdrop)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                ) {
                    content(padding)
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (conversationPaneState != null && currentRoute is AppRoute.Home) {
            ConversationSidePaneScaffold(
                state = conversationPaneState,
                visible = isConversationPaneOpen,
                backHandlerEnabled = isCurrentRoute,
                onOpen = onOpenConversationPane,
                onDismiss = onDismissConversationPane,
                onSearchChange = onSearchConversations,
                onConversationSelected = onSelectConversation,
                onConversationRename = onConversationRename,
                onConversationDelete = onConversationDelete,
                onMoveConversationToFolder = onMoveConversationToFolder,
                onNewConversation = onNewConversation,
                onConversationTogglePin = onConversationTogglePin,
                onConversationExportMarkdown = onConversationExportMarkdown,
                onConversationExport = onConversationExport,
                onOpenManageChats = onOpenManageChats,
                onSelectFolder = onSelectFolder,
                onCreateFolder = onCreateFolder,
                onRenameFolder = onRenameFolder,
                onDeleteFolder = onDeleteFolder,
                onCreateProject = onCreateProject,
                onProjectNewConversation = onProjectNewConversation,
                onProjectEdit = onProjectEdit,
                onProjectDelete = onProjectDelete,
                onOpenProjectWorkspaceFiles = onOpenProjectWorkspaceFiles,
                onOpenProjectTerminal = onOpenProjectTerminal,
                onMoveConversationToProject = onMoveConversationToProject,
                onRemoveConversationFromProject = onRemoveConversationFromProject,
                selectedAssistantId = selectedAssistantId,
                onSelectAssistant = onSelectAssistant,
                onEditAssistant = onEditAssistant,
                onOpenAssistants = onOpenAssistants,
                onOpenSettings = onOpenSettings,
                onOpenModelProviders = onOpenModelProviders,
                onOpenUsageStats = onOpenUsageStats,
                onOpenSkills = onOpenSkills,
                onOpenScheduledTasks = onOpenScheduledTasks,
                onOpenPermissions = onOpenPermissions,
            ) {
                pageContent()
            }
        } else {
            pageContent()
        }
    }
}

@Composable
private fun AgentTopBar(
    route: AppRoute?,
    currentConversationTitle: String? = null,
    scrollBehavior: ScrollBehavior,
    color: Color,
    onBack: () -> Unit,
    onOpenConversationPane: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenWorkbench: () -> Unit = {},
    onOpenTerminal: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenWorkspace: () -> Unit,
    autoCompressEnabled: Boolean = false,
    isCompressingContext: Boolean = false,
    onToggleAutoCompress: (Boolean) -> Unit = {},
    onCompressConversation: (
        providerId: String?,
        modelId: String?,
        onFinished: (Boolean) -> Unit,
    ) -> Unit = { _, _, done -> done(false) },
    onSearchHistory: suspend (String) -> List<MessageSearchHit> = { emptyList() },
    onOpenHistoryHit: (MessageSearchHit) -> Unit = {},
    tokenUsage: ConversationTokenUsageUi = ConversationTokenUsageUi(),
    subAgentStatuses: List<SubAgentContextStats> = emptyList(),
    selectedProviderId: String? = null,
) {
    val view = LocalView.current
    val isHome = route is AppRoute.Home
    val navigationIcon: @Composable () -> Unit = {
        if (isHome) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            TouchHaptics.click(view)
                            onOpenConversationPane()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    // 三条左对齐、从上到下变短的横线，高度对齐右上角三点并垂直居中，沿用顶栏的着色。
                    imageVector = MenuLines,
                    contentDescription = stringResource(R.string.action_conversation_history),
                )
            }
        } else {
            MiuixBackButton(onClick = onBack)
        }
    }
    val balanceStates by ProviderBalanceStore.states.collectAsState()
    val selectedBalanceState = selectedProviderId?.let(balanceStates::get)
    val actions: @Composable RowScope.() -> Unit = {
        if (isHome) {
            if (hasBalanceIndicatorContent(selectedBalanceState)) {
                // 按 provider 重建，切换供应商时不会把另一个账号的变化当成新扣费播放。
                key(selectedProviderId) {
                    ProviderBalanceIndicator(
                        state = selectedBalanceState,
                        modifier = Modifier.padding(end = 6.dp),
                        animateChanges = true,
                    )
                }
            }
            HomeTopBarActionButtons(
                onNewConversation = onNewConversation,
                onOpenWorkbench = onOpenWorkbench,
                isCoui = false,
            )
        }
    }

    if (isHome) {
        // 首页聊天舞台：对话名称严格水平居中，左右对称避让按钮。
        MiuixCenteredHomeTopBar(
            title = titleForRoute(route, currentConversationTitle),
            navigationIcon = navigationIcon,
            actions = actions,
        )
    } else {
        AdaptiveTopAppBar(
            title = titleForRoute(route, currentConversationTitle),
            color = color,
            scrollBehavior = scrollBehavior,
            navigationIcon = navigationIcon,
            actions = actions,
        )
    }
}

@Composable
private fun HomeTopBarActionButtons(
    onNewConversation: () -> Unit,
    onOpenWorkbench: () -> Unit,
    isCoui: Boolean,
    couiDark: Boolean = false,
    couiPageColors: com.itos.coui.layout.CouiPageColors = CouiPageDefaults.themeColors(couiDark),
) {
    val view = LocalView.current
    if (isCoui) {
        CouiTopAppBarIconButton(
            icon = NewChatComposeIcon,
            contentDescription = stringResource(R.string.action_new_conversation),
            onClick = {
                TouchHaptics.click(view)
                onNewConversation()
            },
            modifier = Modifier.testTag("home-top-bar-new-conversation"),
            iconSize = 20.dp,
            dark = couiDark,
            colors = couiPageColors,
        )
        CouiTopAppBarIconButton(
            icon = SessionWorkbenchIcon,
            contentDescription = stringResource(R.string.action_session_workbench),
            onClick = {
                TouchHaptics.click(view)
                onOpenWorkbench()
            },
            modifier = Modifier.testTag("home-top-bar-workbench"),
            iconSize = 20.dp,
            dark = couiDark,
            colors = couiPageColors,
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .testTag("home-top-bar-new-conversation")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        TouchHaptics.click(view)
                        onNewConversation()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = NewChatComposeIcon,
                contentDescription = stringResource(R.string.action_new_conversation),
                modifier = Modifier.size(21.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .testTag("home-top-bar-workbench")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        TouchHaptics.click(view)
                        onOpenWorkbench()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SessionWorkbenchIcon,
                contentDescription = stringResource(R.string.action_session_workbench),
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun MiuixCenteredHomeTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val titleStyle = MiuixTheme.textStyles.title4.copy(
        color = MiuixTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
    )
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
        content = {
            Box(contentAlignment = Alignment.Center) { navigationIcon() }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
            Box(Modifier.semantics { heading() }) {
                BasicText(
                    text = title,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) { nodes, constraints ->
        val width = constraints.maxWidth
        val height = 56.dp.roundToPx()
        val padding = 12.dp.roundToPx().coerceAtMost(width / 2)
        val gap = 8.dp.roundToPx()
        val slotWidth = (width - 2 * padding).coerceAtLeast(0)
        val navigation = nodes[0].measure(Constraints(maxWidth = slotWidth, maxHeight = height))
        val action = nodes[1].measure(Constraints(maxWidth = (slotWidth - navigation.width).coerceAtLeast(0), maxHeight = height))
        val startInset = padding + navigation.width + if (navigation.width > 0) gap else 0
        val endInset = padding + action.width + if (action.width > 0) gap else 0
        val titleMaxWidth = computeCenteredTopBarTitleMaxWidth(
            totalWidth = width,
            startInset = startInset,
            endInset = endInset,
        )
        val titleNode = nodes[2].measure(Constraints(maxWidth = titleMaxWidth, maxHeight = height))
        val titleX = computeCenteredTopBarTitleX(
            totalWidth = width,
            startInset = startInset,
            endInset = endInset,
            measuredTitleWidth = titleNode.width,
        )
        layout(width, height) {
            navigation.placeRelative(padding, (height - navigation.height) / 2, zIndex = 1f)
            action.placeRelative(width - padding - action.width, (height - action.height) / 2, zIndex = 1f)
            titleNode.placeRelative(titleX, (height - titleNode.height) / 2)
        }
    }
}

@Composable
private fun titleForRoute(route: AppRoute?, currentConversationTitle: String? = null): String = when (route) {
    is AppRoute.Home -> currentConversationTitle ?: stringResource(R.string.app_name)
    is AppRoute.Chat -> stringResource(R.string.route_chat)
    is AppRoute.Browser -> stringResource(R.string.route_browser)
    is AppRoute.Terminal -> stringResource(R.string.route_terminal)
    is AppRoute.Tools -> stringResource(R.string.route_tools)
    is AppRoute.AgentTaskPreference -> stringResource(R.string.agent_task_surface_title)
    is AppRoute.VirtualDisplayRecovery -> stringResource(R.string.vd_recovery_title)
    is AppRoute.Haptics -> stringResource(R.string.haptics_title)
    is AppRoute.Skills -> stringResource(R.string.route_skills)
    is AppRoute.Permissions -> stringResource(R.string.route_permissions)
    is AppRoute.SystemEnhance -> stringResource(R.string.route_system_enhancements)
    is AppRoute.AssistantTakeover -> stringResource(R.string.ui_system_assistant_takes_over_f46043)
    is AppRoute.Settings -> stringResource(R.string.route_settings)
    is AppRoute.SettingsModel -> stringResource(R.string.settings_category_model_conversation)
    is AppRoute.SettingsExtensions -> stringResource(R.string.settings_category_extensions)
    is AppRoute.SettingsTools -> stringResource(R.string.ui_tool_a72ef1)
    is AppRoute.SettingsGeneral -> stringResource(R.string.settings_general)
    is AppRoute.VoiceSettings -> stringResource(R.string.voice_title)
    is AppRoute.SpeechSettings -> stringResource(R.string.speech_title)
    is AppRoute.AuxiliaryVision -> stringResource(R.string.auxiliary_vision_title)
    is AppRoute.SubAgents -> stringResource(R.string.route_subagents)
    is AppRoute.WebToolsSettings -> "Web 工具"
    is AppRoute.TitleModel -> stringResource(R.string.title_model_title)
    is AppRoute.ErrorReconnectSettings -> stringResource(R.string.error_reconnect_title)
    is AppRoute.TtsSettings -> stringResource(R.string.tts_title)
    is AppRoute.VoiceModeSettings -> stringResource(R.string.voice_mode_title)
    is AppRoute.AppearanceSettings -> stringResource(R.string.appearance_title)
    is AppRoute.DataBackup -> stringResource(R.string.data_backup_title)
    is AppRoute.Memory -> stringResource(R.string.route_memory)
    is AppRoute.LinuxEnvironment -> stringResource(R.string.route_linux_environment)
    is AppRoute.Workspace -> stringResource(R.string.capability_workspace)
    is AppRoute.SessionWorkbench -> stringResource(R.string.action_session_workbench)
    is AppRoute.SharedFolders -> stringResource(R.string.route_shared_folders)
    is AppRoute.LinuxFiles -> stringResource(R.string.route_linux_files)
    is AppRoute.ModelProviders -> stringResource(R.string.route_model_providers)
    is AppRoute.McpServers -> stringResource(R.string.route_mcp_servers)
    is AppRoute.McpServerDetail -> stringResource(R.string.route_mcp_server_detail)
    is AppRoute.McpServerHost -> stringResource(R.string.mcp_host_title)
    is AppRoute.McpServerCalls -> stringResource(R.string.mcp_host_calls)
    is AppRoute.ModelProviderDetail -> stringResource(R.string.route_provider_details)
    is AppRoute.ModelProviderAuthMethod -> stringResource(R.string.provider_auth_method_title)
    is AppRoute.ModelProviderNew -> stringResource(R.string.route_new_provider)
    is AppRoute.ContextCompression -> stringResource(R.string.route_context_compression)
    is AppRoute.UsageStats -> stringResource(R.string.stats_page_title)
    is AppRoute.ManageChats -> stringResource(R.string.history_page_title)
    is AppRoute.Assistants -> stringResource(R.string.assistant_list_title)
    is AppRoute.AssistantEdit -> stringResource(R.string.assistant_edit_title)
    is AppRoute.ImageGenSettings -> stringResource(R.string.image_gen_settings_title)
    is AppRoute.ImageGenGallery -> stringResource(R.string.image_gen_gallery_title)
    is AppRoute.ScheduledTasks -> stringResource(R.string.route_scheduled_tasks)
    is AppRoute.ScheduledTaskDetail -> stringResource(R.string.route_scheduled_task_detail)
    is AppRoute.ScheduledTaskEditor -> stringResource(
        if (route.taskId.isNullOrBlank()) R.string.route_scheduled_task_new else R.string.route_scheduled_task_edit,
    )
    null -> stringResource(R.string.app_name)
}

private const val BalanceForegroundRefreshDebounceMs = 15_000L

private var lastBalanceForegroundRefreshAtMs = 0L
