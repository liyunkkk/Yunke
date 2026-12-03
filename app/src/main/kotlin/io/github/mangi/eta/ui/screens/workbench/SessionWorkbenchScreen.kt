package io.github.mangi.eta.ui.screens.workbench

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.deliverable.formatDeliverableFileSize
import io.github.mangi.eta.agent.delegation.SubAgentContextStats
import io.github.mangi.eta.data.db.ConversationTodo
import io.github.mangi.eta.data.db.ConversationTodoStatus
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.data.repository.ConversationTodoRepository
import io.github.mangi.eta.ui.app.LocalTintedSurfacePalette
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.app.drawTintedBackdrop
import io.github.mangi.eta.ui.app.WorkspaceEntry
import io.github.mangi.eta.ui.app.WorkspaceFileStore
import io.github.mangi.eta.ui.app.guestWorkspacePath
import io.github.mangi.eta.ui.components.ChatImagePreviewHost
import io.github.mangi.eta.ui.components.LocalOpenChatImagePreview
import io.github.mangi.eta.ui.components.MiuixBackButton
import io.github.mangi.eta.ui.components.contextLabel
import io.github.mangi.eta.ui.components.contextStatusLabel
import io.github.mangi.eta.ui.components.coui.CouiBackButton
import io.github.mangi.eta.ui.components.coui.CouiTopAppBarIconButton
import io.github.mangi.eta.ui.components.isLiquidGlassDark
import io.github.mangi.eta.ui.haptics.TouchHaptics
import io.github.mangi.eta.ui.markdown.openStagedChatFile
import io.github.mangi.eta.ui.markdown.shareStagedChatFile
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class WorkbenchFilesFilter {
    SESSION,
    WORKSPACE,
    DELIVERABLES,
}

private data class WorkbenchPalette(
    val isCoui: Boolean,
    val dark: Boolean,
    val pageBg: Color,
    val cardBg: Color,
    val pillTrackBg: Color,
    val subtleBg: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val green: Color,
    val greenSoft: Color,
    val blue: Color,
    val blueSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val red: Color,
    val redSoft: Color,
    val cardShape: Shape,
    val tileShape: Shape,
)

@Composable
private fun rememberWorkbenchPalette(): WorkbenchPalette {
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val dark = if (isCoui) CouiTheme.isDark else isLiquidGlassDark()
    val tinted = LocalTintedSurfacePalette.current
    val couiColors = CouiPageDefaults.themeColors(dark)
    val miuixColors = MiuixTheme.colorScheme

    val accent = tinted?.accent ?: if (isCoui) CouiTheme.colorScheme.accent else miuixColors.primary
    val pageBg = tinted?.pageBg ?: if (isCoui) couiColors.background else miuixColors.surface
    val cardBg = tinted?.cardBg ?: if (isCoui) couiColors.card else miuixColors.surfaceContainer
    val pillTrackBg = tinted?.subtleBg ?: if (dark) Color(0xFF262532) else Color(0xFFECEAF3)
    val subtleBg = tinted?.subtleBg ?: if (dark) Color(0xFF20202B) else Color(0xFFF3F2F8)
    val border = tinted?.outline?.copy(alpha = if (dark) 0.50f else 0.72f)
        ?: if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    val textPrimary = if (isCoui) couiColors.title else miuixColors.onSurface
    val textSecondary = if (isCoui) couiColors.summary else miuixColors.onSurfaceVariantSummary

    return remember(isCoui, dark, accent, pageBg, cardBg, pillTrackBg, border, textPrimary, textSecondary) {
        WorkbenchPalette(
            isCoui = isCoui,
            dark = dark,
            pageBg = pageBg,
            cardBg = cardBg,
            pillTrackBg = pillTrackBg,
            subtleBg = subtleBg,
            border = border,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            accent = accent,
            accentSoft = accent.copy(alpha = if (dark) 0.22f else 0.13f),
            green = if (dark) Color(0xFF5AD48F) else Color(0xFF229A58),
            greenSoft = if (dark) Color(0x2A5AD48F) else Color(0xFFE0F5E9),
            blue = if (dark) Color(0xFF7AB0FF) else Color(0xFF3A72D6),
            blueSoft = if (dark) Color(0x2A7AB0FF) else Color(0xFFE5EFFF),
            amber = if (dark) Color(0xFFF4B856) else Color(0xFFCD8618),
            amberSoft = if (dark) Color(0x2AF4B856) else Color(0xFFFDF2DE),
            red = if (dark) Color(0xFFFF7A7A) else Color(0xFFDC2626),
            redSoft = if (dark) Color(0x2AFF7A7A) else Color(0xFFFEE2E2),
            cardShape = if (isCoui) CouiShape(22.dp, 2.2f) else RoundedCornerShape(20.dp),
            tileShape = if (isCoui) CouiShape(12.dp, 2.2f) else RoundedCornerShape(11.dp),
        )
    }
}

/**
 * 全屏「会话工作台」（对标 DSH Go 规划/轨迹视图）：
 * - 顶栏：左返回，右「浏览器 + 终端」双圆钮；
 * - 会话概览 + 3 列大字 KPI（用时 / 步骤 / 改动文件）；
 * - 4 胶囊分段 Tab：轨迹 / 文件 / 进度 / 子代理；
 * - 双皮肤（COUI / Miuix）+ 主题微染 / 深色 / OLED 纯黑自适应。
 */
@Composable
internal fun SessionWorkbenchScreen(
    conversationId: String?,
    conversationTitle: String,
    messages: List<AgentChatMessageUi>,
    subAgents: List<SubAgentContextStats>,
    onBack: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenWorkspaceScreen: () -> Unit,
    onJumpToMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = rememberWorkbenchPalette()

    val snapshot = remember(conversationTitle, messages) {
        buildSessionWorkbenchSnapshot(
            title = conversationTitle,
            messages = messages,
        )
    }

    val todoRepository = remember(context) { ConversationTodoRepository.getInstance(context) }
    val todos by remember(conversationId, todoRepository) {
        if (conversationId.isNullOrBlank()) {
            flowOf(emptyList<ConversationTodo>())
        } else {
            todoRepository.observe(conversationId)
        }
    }.collectAsState(initial = emptyList())

    var activeTab by rememberSaveable { mutableStateOf(WorkbenchTab.TRACE) }
    var filesFilter by rememberSaveable { mutableStateOf(WorkbenchFilesFilter.SESSION) }

    val imageGallery = remember(snapshot.sessionFiles) {
        snapshot.sessionFiles.filter { it.isImage }.map { it.path }.distinct()
    }

    ChatImagePreviewHost(gallery = imageGallery) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.pageBg)
                .drawTintedBackdrop(LocalTintedSurfacePalette.current?.backdrop)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                    ),
                )
                .testTag("session-workbench-screen"),
        ) {
            WorkbenchTopBar(
                palette = palette,
                onBack = {
                    TouchHaptics.click(view)
                    onBack()
                },
                onOpenBrowser = {
                    TouchHaptics.click(view)
                    onOpenBrowser()
                },
                onOpenTerminal = {
                    TouchHaptics.click(view)
                    onOpenTerminal()
                },
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "workbench-header") {
                    WorkbenchOverviewHeader(
                        snapshot = snapshot,
                        palette = palette,
                    )
                }

                item(key = "workbench-tabs") {
                    WorkbenchSegmentedTabs(
                        activeTab = activeTab,
                        todoCount = todos.size,
                        subAgentCount = subAgents.size,
                        palette = palette,
                        onSelectTab = {
                            TouchHaptics.click(view)
                            activeTab = it
                        },
                    )
                }

                when (activeTab) {
                    WorkbenchTab.TRACE -> {
                        if (snapshot.rounds.isEmpty()) {
                            item(key = "trace-empty") {
                                WorkbenchEmptyCard(
                                    title = "本会话还没有执行轨迹",
                                    subtitle = "发送一条消息后，每轮思考与工具调用都会自动按轮次归档在这里。",
                                    palette = palette,
                                )
                            }
                        } else {
                            items(
                                items = snapshot.rounds,
                                key = { "round-${it.roundNumber}-${it.userMessageId}" },
                            ) { round ->
                                WorkbenchRoundCard(
                                    round = round,
                                    defaultExpanded = round.roundNumber == snapshot.roundCount,
                                    palette = palette,
                                    onJumpToRound = {
                                        TouchHaptics.click(view)
                                        onJumpToMessage(round.userMessageId)
                                    },
                                )
                            }
                        }
                    }

                    WorkbenchTab.FILES -> {
                        item(key = "files-pane") {
                            WorkbenchFilesTabContent(
                                snapshot = snapshot,
                                filter = filesFilter,
                                onFilterChange = {
                                    TouchHaptics.click(view)
                                    filesFilter = it
                                },
                                onOpenFullWorkspace = {
                                    TouchHaptics.click(view)
                                    onOpenWorkspaceScreen()
                                },
                                palette = palette,
                            )
                        }
                    }

                    WorkbenchTab.PROGRESS -> {
                        item(key = "progress-pane") {
                            WorkbenchProgressTabContent(
                                todos = todos,
                                palette = palette,
                            )
                        }
                    }

                    WorkbenchTab.SUBAGENTS -> {
                        if (subAgents.isEmpty()) {
                            item(key = "subagents-empty") {
                                WorkbenchEmptyCard(
                                    title = stringResource(R.string.sub_agent_status_empty),
                                    subtitle = "主代理委派后台子任务时，各子代理状态与上下文占用会实时显示在这里。",
                                    palette = palette,
                                )
                            }
                        } else {
                            val sortedAgents = subAgents.sortedWith(
                                compareBy({ subAgentStatusRank(it.status) }, { it.contextLabel() }),
                            )
                            items(
                                items = sortedAgents,
                                key = { "subagent-${it.taskId}" },
                            ) { agent ->
                                WorkbenchSubAgentCard(
                                    agent = agent,
                                    palette = palette,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchTopBar(
    palette: WorkbenchPalette,
    onBack: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenTerminal: () -> Unit,
) {
    val couiColors = CouiPageDefaults.themeColors(palette.dark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (palette.isCoui) {
            CouiBackButton(
                onClick = onBack,
                dark = palette.dark,
                colors = couiColors,
            )
        } else {
            MiuixBackButton(onClick = onBack)
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WorkbenchTopActionCircle(
                icon = Icons.Rounded.Language,
                contentDescription = stringResource(R.string.action_open_browser),
                testTag = "workbench-top-browser",
                palette = palette,
                onClick = onOpenBrowser,
            )
            WorkbenchTopActionCircle(
                icon = Icons.Rounded.Terminal,
                contentDescription = stringResource(R.string.action_open_terminal),
                testTag = "workbench-top-terminal",
                palette = palette,
                onClick = onOpenTerminal,
            )
        }
    }
}

@Composable
private fun WorkbenchTopActionCircle(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    palette: WorkbenchPalette,
    onClick: () -> Unit,
) {
    if (palette.isCoui) {
        val couiColors = CouiPageDefaults.themeColors(palette.dark)
        CouiTopAppBarIconButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            modifier = Modifier.testTag(testTag),
            dark = palette.dark,
            colors = couiColors,
            iconSize = 21.dp,
        )
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .testTag(testTag)
                .clip(CircleShape)
                .background(palette.cardBg, CircleShape)
                .border(0.6.dp, palette.border, CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = palette.textPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun WorkbenchOverviewHeader(
    snapshot: SessionWorkbenchSnapshot,
    palette: WorkbenchPalette,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(
            text = snapshot.title,
            style = MiuixTheme.textStyles.title2.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 29.sp,
            ),
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "共 ${snapshot.roundCount} 轮 · 交互模式已全局默认启用",
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 13.sp),
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            WorkbenchKpiCell(
                value = formatWorkbenchTotalDuration(snapshot.totalDurationMs),
                label = "用时",
                palette = palette,
                modifier = Modifier.weight(1.35f),
            )
            WorkbenchKpiCell(
                value = snapshot.totalStepCount.toString(),
                label = "步骤",
                palette = palette,
                modifier = Modifier.weight(0.85f),
            )
            WorkbenchKpiCell(
                value = snapshot.changedFileCount.toString(),
                label = "改动文件",
                palette = palette,
                modifier = Modifier.weight(0.9f),
            )
        }
    }
}

@Composable
private fun WorkbenchKpiCell(
    value: String,
    label: String,
    palette: WorkbenchPalette,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MiuixTheme.textStyles.title2.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun WorkbenchSegmentedTabs(
    activeTab: WorkbenchTab,
    todoCount: Int,
    subAgentCount: Int,
    palette: WorkbenchPalette,
    onSelectTab: (WorkbenchTab) -> Unit,
) {
    val trackShape = CircleShape
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(palette.pillTrackBg, trackShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        WorkbenchTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val title = when {
                tab == WorkbenchTab.PROGRESS && todoCount > 0 -> "${tab.label} $todoCount"
                tab == WorkbenchTab.SUBAGENTS && subAgentCount > 0 -> "${tab.label} $subAgentCount"
                else -> tab.label
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .testTag("workbench-tab-${tab.name.lowercase(Locale.ROOT)}")
                    .then(
                        if (selected) {
                            Modifier
                                .shadow(
                                    elevation = if (palette.dark) 2.dp else 3.dp,
                                    shape = CircleShape,
                                    ambientColor = Color.Black.copy(alpha = 0.08f),
                                    spotColor = Color.Black.copy(alpha = 0.10f),
                                )
                                .clip(CircleShape)
                                .background(palette.cardBg, CircleShape)
                        } else {
                            Modifier.clip(CircleShape)
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelectTab(tab) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.5.sp,
                    ),
                    color = if (selected) palette.textPrimary else palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WorkbenchRoundCard(
    round: WorkbenchRoundUi,
    defaultExpanded: Boolean,
    palette: WorkbenchPalette,
    onJumpToRound: () -> Unit,
) {
    val view = LocalView.current
    var expanded by rememberSaveable(round.roundNumber, round.userMessageId) {
        mutableStateOf(defaultExpanded)
    }
    val expandedSteps = remember { mutableStateMapOf<String, Boolean>() }
    val durationText = remember(round.durationMs, round.isStreaming) {
        when {
            round.isStreaming -> "执行中"
            round.durationMs > 0L -> formatRoundDuration(round.durationMs)
            else -> ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(palette.cardShape)
            .background(palette.cardBg, palette.cardShape)
            .border(0.6.dp, palette.border, palette.cardShape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        TouchHaptics.click(view)
                        expanded = !expanded
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "第 ${round.roundNumber} 轮",
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.5.sp,
                ),
                color = palette.textSecondary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (durationText.isNotEmpty()) {
                    Text(
                        text = durationText,
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                        color = if (round.isStreaming) palette.accent else palette.textSecondary,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = round.promptTitle,
            style = MiuixTheme.textStyles.body1.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                lineHeight = 22.sp,
            ),
            color = palette.textPrimary,
            maxLines = if (expanded) 3 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onJumpToRound),
        )

        Spacer(Modifier.height(5.dp))
        val metaParts = buildList {
            add("${round.stepCount} 步")
            if (round.toolCallCount > 0) add("${round.toolCallCount} 次工具调用")
            if (round.deliveredFileCount > 0) add("${round.deliveredFileCount} 个交付文件")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = metaParts.joinToString(" · "),
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                color = palette.textSecondary,
            )
            Text(
                text = "定位对话 >",
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = palette.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onJumpToRound)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded && round.steps.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                round.steps.forEach { step ->
                    val stepExpanded = expandedSteps[step.id] == true
                    WorkbenchStepRow(
                        step = step,
                        expanded = stepExpanded,
                        palette = palette,
                        onToggle = {
                            if (!step.detail.isNullOrBlank()) {
                                TouchHaptics.click(view)
                                expandedSteps[step.id] = !stepExpanded
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkbenchStepRow(
    step: WorkbenchStepUi,
    expanded: Boolean,
    palette: WorkbenchPalette,
    onToggle: () -> Unit,
) {
    val (tileBg, tileFg) = when {
        step.status == ToolActivityStatusUi.Failed -> palette.redSoft to palette.red
        else -> when (step.kind) {
            WorkbenchStepKind.THINKING, WorkbenchStepKind.DELIVER -> palette.accentSoft to palette.accent
            WorkbenchStepKind.READ, WorkbenchStepKind.BROWSER -> palette.blueSoft to palette.blue
            WorkbenchStepKind.TERMINAL, WorkbenchStepKind.DEVICE -> palette.greenSoft to palette.green
            WorkbenchStepKind.WRITE, WorkbenchStepKind.SUBAGENT -> palette.amberSoft to palette.amber
            WorkbenchStepKind.OTHER -> palette.pillTrackBg to palette.textSecondary
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !step.detail.isNullOrBlank(), onClick = onToggle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(palette.tileShape)
                    .background(tileBg, palette.tileShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = step.kind.badge,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    ),
                    color = tileFg,
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = step.kind.label,
                            style = MiuixTheme.textStyles.body2.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            ),
                            color = palette.textPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = step.summary,
                            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 13.sp),
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = step.durationLabel,
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                        color = if (step.status == ToolActivityStatusUi.Failed) palette.red else palette.textSecondary,
                    )
                }

                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.pillTrackBg, CircleShape),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(step.barFraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(tileFg, CircleShape),
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded && !step.detail.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 44.dp, top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.subtleBg, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = step.detail.orEmpty().take(600),
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    ),
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun WorkbenchFilesTabContent(
    snapshot: SessionWorkbenchSnapshot,
    filter: WorkbenchFilesFilter,
    onFilterChange: (WorkbenchFilesFilter) -> Unit,
    onOpenFullWorkspace: () -> Unit,
    palette: WorkbenchPalette,
) {
    val context = LocalContext.current
    val store = remember(context) { WorkspaceFileStore(context) }
    var workspaceSubPath by rememberSaveable { mutableStateOf("") }
    var workspaceEntries by remember { mutableStateOf<List<WorkspaceEntry>>(emptyList()) }
    var workspaceError by remember { mutableStateOf<String?>(null) }
    var loadingWorkspace by remember { mutableStateOf(false) }

    LaunchedEffect(filter, workspaceSubPath) {
        if (filter != WorkbenchFilesFilter.WORKSPACE) return@LaunchedEffect
        loadingWorkspace = true
        workspaceError = null
        try {
            workspaceEntries = store.list(workspaceSubPath)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            workspaceEntries = emptyList()
            workspaceError = e.message ?: "无法读取工作区目录"
        } finally {
            loadingWorkspace = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WorkbenchFilterChip(
                label = "本会话改动 (${snapshot.sessionFiles.size})",
                selected = filter == WorkbenchFilesFilter.SESSION,
                palette = palette,
                onClick = { onFilterChange(WorkbenchFilesFilter.SESSION) },
            )
            WorkbenchFilterChip(
                label = "全部工作区",
                selected = filter == WorkbenchFilesFilter.WORKSPACE,
                palette = palette,
                onClick = { onFilterChange(WorkbenchFilesFilter.WORKSPACE) },
            )
            WorkbenchFilterChip(
                label = "交付物 (${snapshot.deliverableFiles.size})",
                selected = filter == WorkbenchFilesFilter.DELIVERABLES,
                palette = palette,
                onClick = { onFilterChange(WorkbenchFilesFilter.DELIVERABLES) },
            )
        }

        when (filter) {
            WorkbenchFilesFilter.SESSION, WorkbenchFilesFilter.DELIVERABLES -> {
                val list = if (filter == WorkbenchFilesFilter.DELIVERABLES) {
                    snapshot.deliverableFiles
                } else {
                    snapshot.sessionFiles
                }
                if (list.isEmpty()) {
                    WorkbenchEmptyCard(
                        title = if (filter == WorkbenchFilesFilter.DELIVERABLES) "暂无会话交付物" else "本会话暂无文件记录",
                        subtitle = "模型生成图片、编辑代码或通过交付卡片输出 APK / HTML / 文档后，会集中展示在这里。",
                        palette = palette,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(palette.cardShape)
                            .background(palette.cardBg, palette.cardShape)
                            .border(0.6.dp, palette.border, palette.cardShape)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        list.forEachIndexed { index, fileItem ->
                            WorkbenchSessionFileRow(
                                item = fileItem,
                                palette = palette,
                            )
                            if (index < list.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 52.dp)
                                        .height(0.6.dp)
                                        .background(palette.border),
                                )
                            }
                        }
                    }
                }
            }

            WorkbenchFilesFilter.WORKSPACE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(palette.cardShape)
                        .background(palette.cardBg, palette.cardShape)
                        .border(0.6.dp, palette.border, palette.cardShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = workspaceSubPath.isNotEmpty()) {
                                    workspaceSubPath = File(workspaceSubPath).parent.orEmpty()
                                },
                        ) {
                            if (workspaceSubPath.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronLeft,
                                    contentDescription = "返回上级",
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = "/workspace" + if (workspaceSubPath.isNotEmpty()) "/$workspaceSubPath" else "",
                                style = MiuixTheme.textStyles.footnote1.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "完整管理 >",
                            style = MiuixTheme.textStyles.footnote1.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                            ),
                            color = palette.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenFullWorkspace)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }

                    when {
                        loadingWorkspace -> {
                            Text(
                                text = "正在读取工作区目录…",
                                style = MiuixTheme.textStyles.footnote1,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }

                        workspaceError != null -> {
                            Text(
                                text = workspaceError.orEmpty(),
                                style = MiuixTheme.textStyles.footnote1,
                                color = palette.red,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }

                        workspaceEntries.isEmpty() -> {
                            Text(
                                text = "该目录为空",
                                style = MiuixTheme.textStyles.footnote1,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }

                        else -> {
                            workspaceEntries.forEachIndexed { index, entry ->
                                WorkbenchWorkspaceEntryRow(
                                    entry = entry,
                                    palette = palette,
                                    onEnterDir = { workspaceSubPath = entry.path },
                                )
                                if (index < workspaceEntries.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 52.dp)
                                            .height(0.6.dp)
                                            .background(palette.border),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部直达完整工作区（导入/导出/删除/授权）入口条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(palette.cardShape)
                .background(palette.cardBg, palette.cardShape)
                .border(0.6.dp, palette.border, palette.cardShape)
                .clickable(onClick = onOpenFullWorkspace)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(palette.tileShape)
                    .background(palette.pillTrackBg, palette.tileShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_browse_workspace_files),
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                    ),
                    color = palette.textPrimary,
                )
                Text(
                    text = "打开完整工作区目录树（导入 / 导出 / 删除 / 共享目录）",
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun WorkbenchFilterChip(
    label: String,
    selected: Boolean,
    palette: WorkbenchPalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) palette.accent else palette.cardBg, CircleShape)
            .then(
                if (selected) Modifier else Modifier.border(0.6.dp, palette.border, CircleShape),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
            ),
            color = if (selected) Color.White else palette.textSecondary,
        )
    }
}

@Composable
private fun WorkbenchSessionFileRow(
    item: WorkbenchSessionFileUi,
    palette: WorkbenchPalette,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val openImagePreview = LocalOpenChatImagePreview.current
    var menuExpanded by remember { mutableStateOf(false) }

    val (badgeBg, badgeFg, badgeText) = fileBadgeStyle(item.extension, palette)
    val (tagBg, tagFg) = when (item.source) {
        WorkbenchFileSource.DELIVERABLE -> palette.greenSoft to palette.green
        WorkbenchFileSource.GENERATED_IMAGE -> palette.accentSoft to palette.accent
        WorkbenchFileSource.EDITED -> palette.blueSoft to palette.blue
        WorkbenchFileSource.ATTACHMENT -> palette.amberSoft to palette.amber
        WorkbenchFileSource.REFERENCED -> palette.pillTrackBg to palette.textSecondary
    }
    val sizeText = remember(item.sizeBytes) { formatDeliverableFileSize(item.sizeBytes) }
    val subtitle = remember(item.description, sizeText, item.displayPath) {
        when {
            sizeText.isNotBlank() && item.description.isNotBlank() -> "$sizeText · ${item.description}"
            sizeText.isNotBlank() -> "$sizeText · ${item.displayPath}"
            item.description.isNotBlank() -> item.description
            else -> item.displayPath
        }
    }

    fun openFile() {
        TouchHaptics.click(view)
        if (item.isImage) {
            openImagePreview(item.path)
            return
        }
        scope.launch {
            try {
                openStagedChatFile(context, item.path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "无法打开文件：${e.message ?: "未找到匹配应用"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun shareFile() {
        TouchHaptics.click(view)
        scope.launch {
            try {
                shareStagedChatFile(context, item.path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "分享失败：${e.message ?: "无法读取文件"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun copyPath() {
        TouchHaptics.click(view)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("file_path", item.path))
        Toast.makeText(context, "已复制路径", Toast.LENGTH_SHORT).show()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = ::openFile)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(palette.tileShape)
                .background(badgeBg, palette.tileShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badgeText,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                ),
                color = badgeFg,
                maxLines = 1,
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.fileName,
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(tagBg, CircleShape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = item.source.tag,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                ),
                color = tagFg,
            )
        }

        Box {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable {
                        TouchHaptics.click(view)
                        menuExpanded = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "文件操作",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            when {
                                item.extension == "apk" -> "安装应用"
                                item.isImage -> "全屏预览"
                                else -> "打开文件"
                            },
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        openFile()
                    },
                )
                DropdownMenuItem(
                    text = { Text("分享文件") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        shareFile()
                    },
                )
                DropdownMenuItem(
                    text = { Text("复制路径") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        copyPath()
                    },
                )
            }
        }
    }
}

@Composable
private fun WorkbenchWorkspaceEntryRow(
    entry: WorkspaceEntry,
    palette: WorkbenchPalette,
    onEnterDir: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val openImagePreview = LocalOpenChatImagePreview.current
    val ext = remember(entry.name) { File(entry.name).extension.lowercase(Locale.ROOT) }
    val isImage = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    val (badgeBg, badgeFg, badgeText) = if (entry.directory) {
        Triple(palette.pillTrackBg, palette.textSecondary, "DIR")
    } else {
        fileBadgeStyle(ext, palette)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                TouchHaptics.click(view)
                if (entry.directory) {
                    onEnterDir()
                } else {
                    val guestPath = runCatching { guestWorkspacePath(entry.path) }.getOrNull() ?: return@clickable
                    if (isImage) {
                        openImagePreview(guestPath)
                    } else {
                        scope.launch {
                            try {
                                openStagedChatFile(context, guestPath)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    "无法打开：${e.message ?: "未找到匹配应用"}",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                }
            }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(palette.tileShape)
                .background(badgeBg, palette.tileShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badgeText,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                ),
                color = badgeFg,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (entry.directory) "文件夹" else formatDeliverableFileSize(entry.size).ifBlank { "文件" },
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                color = palette.textSecondary,
            )
        }
        if (entry.directory) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun WorkbenchProgressTabContent(
    todos: List<ConversationTodo>,
    palette: WorkbenchPalette,
) {
    if (todos.isEmpty()) {
        WorkbenchEmptyCard(
            title = "当前会话还没有任务清单",
            subtitle = "当模型拆解多步骤任务并写入 Todo 清单时，这里会实时同步每一步进度。",
            palette = palette,
        )
        return
    }

    val completedCount = todos.count { it.status == ConversationTodoStatus.COMPLETED }
    val inProgressCount = todos.count { it.status == ConversationTodoStatus.IN_PROGRESS }
    val fraction = (completedCount.toFloat() / todos.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val percent = (fraction * 100f).toInt()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(palette.cardShape)
                .background(palette.cardBg, palette.cardShape)
                .border(0.6.dp, palette.border, palette.cardShape)
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "当前任务清单（Todo 实时同步）",
                        style = MiuixTheme.textStyles.body1.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                        ),
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "已完成 $completedCount / ${todos.size} 项" +
                            if (inProgressCount > 0) " · $inProgressCount 项进行中" else "",
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                        color = palette.textSecondary,
                    )
                }
                Text(
                    text = "$percent%",
                    style = MiuixTheme.textStyles.body1.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    ),
                    color = palette.accent,
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(palette.pillTrackBg, CircleShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(palette.accent, CircleShape),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(palette.cardShape)
                .background(palette.cardBg, palette.cardShape)
                .border(0.6.dp, palette.border, palette.cardShape)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            todos.forEachIndexed { index, todo ->
                WorkbenchTodoRow(todo = todo, palette = palette)
                if (index < todos.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 34.dp)
                            .height(0.6.dp)
                            .background(palette.border),
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkbenchTodoRow(
    todo: ConversationTodo,
    palette: WorkbenchPalette,
) {
    val (tagText, tagBg, tagFg) = when (todo.status) {
        ConversationTodoStatus.COMPLETED -> Triple("已完成", palette.greenSoft, palette.green)
        ConversationTodoStatus.IN_PROGRESS -> Triple("进行中", palette.accentSoft, palette.accent)
        ConversationTodoStatus.PENDING -> Triple("待处理", palette.pillTrackBg, palette.textSecondary)
        ConversationTodoStatus.CANCELLED -> Triple("已取消", palette.pillTrackBg, palette.textSecondary)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        when (todo.status) {
            ConversationTodoStatus.COMPLETED -> {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(palette.green, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            ConversationTodoStatus.IN_PROGRESS -> {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(21.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft, CircleShape)
                        .border(2.dp, palette.accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(palette.accent, CircleShape),
                    )
                }
            }

            ConversationTodoStatus.PENDING, ConversationTodoStatus.CANCELLED -> {
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(21.dp)
                        .clip(CircleShape)
                        .border(1.8.dp, palette.textSecondary.copy(alpha = 0.45f), CircleShape),
                )
            }
        }

        Text(
            text = todo.content,
            style = MiuixTheme.textStyles.body2.copy(
                fontWeight = if (todo.status == ConversationTodoStatus.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textDecoration = if (todo.status == ConversationTodoStatus.CANCELLED) TextDecoration.LineThrough else null,
            ),
            color = if (todo.status == ConversationTodoStatus.COMPLETED || todo.status == ConversationTodoStatus.CANCELLED) {
                palette.textSecondary
            } else {
                palette.textPrimary
            },
            modifier = Modifier.weight(1f),
        )

        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(tagBg, CircleShape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = tagText,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                ),
                color = tagFg,
            )
        }
    }
}

@Composable
private fun WorkbenchSubAgentCard(
    agent: SubAgentContextStats,
    palette: WorkbenchPalette,
) {
    val status = agent.status.lowercase(Locale.ROOT)
    val (statusBg, statusFg) = when (status) {
        "running", "awaiting_decision" -> palette.accentSoft to palette.accent
        "completed" -> palette.greenSoft to palette.green
        "failed" -> palette.redSoft to palette.red
        "queued", "pausing" -> palette.amberSoft to palette.amber
        else -> palette.pillTrackBg to palette.textSecondary
    }
    val modelLine = buildList {
        agent.modelName.ifBlank { agent.model }.takeIf { it.isNotBlank() }?.let { add(it) }
        agent.providerName.takeIf { it.isNotBlank() }?.let { add(it) }
    }.joinToString(" · ")

    val ctxTokens = agent.contextTokens
    val ctxWindow = agent.contextWindow
    val hasWindow = ctxTokens != null && ctxWindow != null && ctxWindow > 0
    val ratio = if (hasWindow) {
        (ctxTokens!!.toFloat() / ctxWindow!!.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0f
    }
    val ctxSummary = when {
        hasWindow -> "${formatCompactTokenCount(ctxTokens!!.toLong())} / ${formatCompactTokenCount(ctxWindow!!.toLong())}"
        agent.inputTokens > 0L || agent.outputTokens > 0L ->
            "输入 ${formatCompactTokenCount(agent.inputTokens)} · 输出 ${formatCompactTokenCount(agent.outputTokens)}"
        else -> "等待首次用量回报"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(palette.cardShape)
            .background(palette.cardBg, palette.cardShape)
            .border(0.6.dp, palette.border, palette.cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = agent.contextLabel(),
                style = MiuixTheme.textStyles.body1.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp,
                ),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(statusBg, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = agent.contextStatusLabel(),
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                    ),
                    color = statusFg,
                )
            }
        }

        if (modelLine.isNotBlank()) {
            Text(
                text = "模型：$modelLine",
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val roleInfo = buildList {
            if (agent.role.isNotBlank()) add("角色：${agent.role}")
            if (agent.compactionCount > 0) add("已压缩 ${agent.compactionCount} 次")
            if (agent.isCompacting) add("正在压缩上下文…")
        }.joinToString(" · ")
        if (roleInfo.isNotBlank()) {
            Text(
                text = roleInfo,
                style = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp),
                color = palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "子代理上下文",
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    color = palette.textSecondary,
                )
                Text(
                    text = ctxSummary,
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    color = palette.textSecondary,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(palette.pillTrackBg, CircleShape),
            ) {
                if (hasWindow) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(statusFg, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkbenchEmptyCard(
    title: String,
    subtitle: String,
    palette: WorkbenchPalette,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(palette.cardShape)
            .background(palette.cardBg, palette.cardShape)
            .border(0.6.dp, palette.border, palette.cardShape)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            ),
            color = palette.textPrimary,
        )
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = 13.sp,
                lineHeight = 19.sp,
            ),
            color = palette.textSecondary,
        )
    }
}

private fun fileBadgeStyle(ext: String, palette: WorkbenchPalette): Triple<Color, Color, String> =
    when (ext.lowercase(Locale.ROOT)) {
        "apk" -> Triple(palette.greenSoft, palette.green, "APK")
        "kt", "java", "py", "ts", "js", "rs", "go", "c", "cpp", "sh" ->
            Triple(palette.blueSoft, palette.blue, ext.uppercase(Locale.ROOT).take(3))
        "png", "jpg", "jpeg", "webp", "gif", "bmp" ->
            Triple(palette.accentSoft, palette.accent, "IMG")
        "html", "htm" -> Triple(palette.amberSoft, palette.amber, "WEB")
        "md", "txt", "json", "yml", "yaml", "xml" ->
            Triple(palette.amberSoft, palette.amber, ext.uppercase(Locale.ROOT).take(3))
        "zip", "tar", "gz", "7z" -> Triple(palette.greenSoft, palette.green, "ZIP")
        "pdf" -> Triple(palette.redSoft, palette.red, "PDF")
        else -> Triple(
            palette.pillTrackBg,
            palette.textSecondary,
            ext.uppercase(Locale.ROOT).take(3).ifBlank { "DOC" },
        )
    }

private fun subAgentStatusRank(status: String): Int = when (status.lowercase(Locale.ROOT)) {
    "running", "awaiting_decision" -> 0
    "queued", "pausing" -> 1
    "completed" -> 2
    "failed" -> 3
    "cancelled" -> 4
    else -> 5
}

private fun formatCompactTokenCount(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(Locale.US, "%.0fK", tokens / 1_000.0)
    else -> tokens.toString()
}
