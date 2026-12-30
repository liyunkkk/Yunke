package io.github.mangi.eta.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiModalSheet
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class TurnOutlineFilter {
    All,
    Media,
    Tools,
    Edited,
}

/** 按筛选标签与关键词过滤对话轮次（纯函数，便于单元测试）。 */
internal fun filterTurnTicks(
    ticks: List<TurnTick>,
    filter: TurnOutlineFilter,
    query: String,
): List<TurnTick> {
    val trimmed = query.trim()
    return ticks.filter { tick ->
        val matchesFilter = when (filter) {
            TurnOutlineFilter.All -> true
            TurnOutlineFilter.Media -> tick.hasAttachments
            TurnOutlineFilter.Tools -> tick.hasWorkSteps
            TurnOutlineFilter.Edited -> tick.isEdited
        }
        if (!matchesFilter) return@filter false
        if (trimmed.isEmpty()) return@filter true
        tick.inputSummary.contains(trimmed, ignoreCase = true) ||
            tick.outputSummary.contains(trimmed, ignoreCase = true) ||
            "#${tick.turnNumber}".contains(trimmed, ignoreCase = true)
    }
}

/**
 * 对话时间线总览目录弹层（State 03）：
 * - 适配 COUI（CouiModalSheet 毛玻璃面板）与 Miuix（ModalBottomSheet）双皮肤，兼容浅/深/OLED 纯黑主题；
 * - 支持按全部 / 含附件 / 工具 / 已编辑快速筛选与实时关键词检索；
 * - 倒序时间轴呈现，打开时自动定位并高亮当前所在轮次，点击任意轮次即平滑直达。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TurnTimelineOutlineSheet(
    ticks: List<TurnTick>,
    activeTurnIndex: Int,
    onSelectTick: (TurnTick) -> Unit,
    onJumpToBottom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetBody: @Composable ColumnScope.() -> Unit = {
        TurnTimelineOutlineContent(
            ticks = ticks,
            activeTurnIndex = activeTurnIndex,
            onSelectTick = { tick ->
                onSelectTick(tick)
                onDismiss()
            },
            onJumpToBottom = {
                onJumpToBottom()
                onDismiss()
            },
        )
    }

    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        CouiModalSheet(
            onDismiss = onDismiss,
            scrollableContent = false,
            content = sheetBody,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MiuixTheme.colorScheme.surface,
            contentColor = MiuixTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            content = sheetBody,
        )
    }
}

@Composable
private fun TurnTimelineOutlineContent(
    ticks: List<TurnTick>,
    activeTurnIndex: Int,
    onSelectTick: (TurnTick) -> Unit,
    onJumpToBottom: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val dark = isLiquidGlassDark()
    val haptics = LocalHapticFeedback.current

    var selectedFilter by remember { mutableStateOf(TurnOutlineFilter.All) }
    var searchQuery by remember { mutableStateOf("") }

    val mediaCount = remember(ticks) { ticks.count { it.hasAttachments } }
    val toolCount = remember(ticks) { ticks.count { it.hasWorkSteps } }
    val editedCount = remember(ticks) { ticks.count { it.isEdited } }

    val activeTickId = ticks.getOrNull(activeTurnIndex.coerceIn(0, (ticks.size - 1).coerceAtLeast(0)))
        ?.firstUserMessageId

    // 倒序呈现（最新轮在上），方便长对话秒级回溯近期轮次。
    val displayTicks = remember(ticks, selectedFilter, searchQuery) {
        filterTurnTicks(ticks, selectedFilter, searchQuery).asReversed()
    }

    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val targetIdx = displayTicks.indexOfFirst { it.firstUserMessageId == activeTickId }
        if (targetIdx > 1) {
            listState.scrollToItem((targetIdx - 1).coerceAtLeast(0))
        }
    }

    val chipInactiveBg = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.055f)
    val searchBg = if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.048f)
    val axisColor = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val mediaColor = if (dark) TickSemanticMediaDark else TickSemanticMediaLight
    val toolColor = if (dark) TickSemanticToolDark else TickSemanticToolLight

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 580.dp)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 14.dp)
            .semantics { contentDescription = "对话时间线目录" },
    ) {
        // 顶栏：标题 + 总轮次胶囊 + 回到底部快捷操作
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "对话时间线目录",
                style = MiuixTheme.textStyles.title3.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primary.copy(alpha = if (dark) 0.22f else 0.11f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "共 ${ticks.size} 轮",
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = colors.primary,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(chipInactiveBg)
                    .clickable(
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                        onJumpToBottom()
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "回底",
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 筛选标签条：全部 / 含附件 / 工具 / 已编辑
        val filters = remember(ticks.size, mediaCount, toolCount, editedCount) {
            listOf(
                Triple(TurnOutlineFilter.All, "全部 ${ticks.size}", true),
                Triple(TurnOutlineFilter.Media, "含附件 $mediaCount", mediaCount > 0),
                Triple(TurnOutlineFilter.Tools, "工具 $toolCount", toolCount > 0),
                Triple(TurnOutlineFilter.Edited, "已编辑 $editedCount", editedCount > 0),
            )
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            itemsIndexed(filters) { _, (filterKey, label, hasMatches) ->
                val selected = selectedFilter == filterKey
                val enabled = hasMatches || selected
                val bg = if (selected) colors.primary else chipInactiveBg
                val fg = when {
                    selected -> colors.onPrimary
                    enabled -> colors.onSurface
                    else -> colors.onSurfaceVariantSummary.copy(alpha = 0.5f)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            selectedFilter = filterKey
                        }
                        .padding(horizontal = 11.dp, vertical = 5.5.dp),
                ) {
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.footnote1.copy(
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 搜索框：支持按提问、回复关键词或 #轮次号 检索
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(searchBg)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariantSummary,
                modifier = Modifier.size(16.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "搜索任意轮次的提问或回复…",
                        style = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp),
                        color = colors.onSurfaceVariantSummary.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = MiuixTheme.textStyles.body2.copy(
                        fontSize = 13.sp,
                        color = colors.onSurface,
                    ),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空搜索",
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { searchQuery = "" },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 时间轴列表 / 空筛选提示
        if (displayTicks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "没有匹配的对话轮次",
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantSummary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = if (dark) 0.20f else 0.12f))
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            selectedFilter = TurnOutlineFilter.All
                            searchQuery = ""
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "重置筛选条件",
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                        color = colors.primary,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                itemsIndexed(
                    items = displayTicks,
                    key = { _, item -> item.firstUserMessageId },
                ) { index, tick ->
                    val isCurrent = tick.firstUserMessageId == activeTickId
                    val isFirst = index == 0
                    val isLast = index == displayTicks.lastIndex
                    TurnTimelineOutlineRow(
                        tick = tick,
                        totalTurns = ticks.size,
                        isCurrent = isCurrent,
                        connectTop = !isFirst,
                        connectBottom = !isLast,
                        dark = dark,
                        axisColor = axisColor,
                        mediaColor = mediaColor,
                        toolColor = toolColor,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                            onSelectTick(tick)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TurnTimelineOutlineRow(
    tick: TurnTick,
    totalTurns: Int,
    isCurrent: Boolean,
    connectTop: Boolean,
    connectBottom: Boolean,
    dark: Boolean,
    axisColor: Color,
    mediaColor: Color,
    toolColor: Color,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val timeText = remember(tick.timestampMillis) { formatTurnTimestamp(tick.timestampMillis) }
    val numText = remember(tick.turnNumber, totalTurns) {
        if (totalTurns >= 10) "#${tick.turnNumber.toString().padStart(2, '0')}" else "#${tick.turnNumber}"
    }

    val nodeColor = when {
        isCurrent -> colors.primary
        tick.hasAttachments -> mediaColor
        tick.hasWorkSteps -> toolColor
        else -> colors.onSurfaceVariantSummary.copy(alpha = 0.58f)
    }

    val cardShape = RoundedCornerShape(14.dp)
    val cardBg = when {
        isCurrent -> colors.primary.copy(alpha = if (dark) 0.16f else 0.08f)
        dark -> Color.White.copy(alpha = 0.04f)
        else -> Color.Black.copy(alpha = 0.028f)
    }
    val cardBorder = if (isCurrent) {
        colors.primary.copy(alpha = if (dark) 0.42f else 0.28f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        // 左侧贯通时间轴线 + 节点圆点
        Canvas(
            modifier = Modifier
                .width(22.dp)
                .fillMaxHeight(),
        ) {
            val cx = size.width / 2f
            val dotCy = 20.dp.toPx()
            val stroke = 1.6.dp.toPx()
            if (connectTop) {
                drawLine(
                    color = axisColor,
                    start = Offset(cx, 0f),
                    end = Offset(cx, dotCy - 6.dp.toPx()),
                    strokeWidth = stroke,
                )
            }
            if (connectBottom) {
                drawLine(
                    color = axisColor,
                    start = Offset(cx, dotCy + 6.dp.toPx()),
                    end = Offset(cx, size.height),
                    strokeWidth = stroke,
                )
            }
            if (isCurrent) {
                drawCircle(
                    color = colors.primary.copy(alpha = 0.24f),
                    radius = 7.dp.toPx(),
                    center = Offset(cx, dotCy),
                )
                drawCircle(
                    color = colors.primary,
                    radius = 4.2.dp.toPx(),
                    center = Offset(cx, dotCy),
                )
            } else {
                drawCircle(
                    color = nodeColor,
                    radius = 3.2.dp.toPx(),
                    center = Offset(cx, dotCy),
                )
            }
        }

        // 右侧轮次摘要卡片
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, bottom = 8.dp)
                .clip(cardShape)
                .background(cardBg, cardShape)
                .then(
                    if (isCurrent) Modifier.border(1.dp, cardBorder, cardShape) else Modifier,
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (timeText != null) "$numText · $timeText" else numText,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = if (isCurrent) colors.primary else colors.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                if (tick.imageCount > 0) {
                    TurnSemanticBadge(
                        text = if (tick.imageCount > 1) "图 ×${tick.imageCount}" else "图",
                        tint = mediaColor,
                        dark = dark,
                    )
                }
                if (tick.fileCount > 0) {
                    TurnSemanticBadge(
                        text = if (tick.fileCount > 1) "文件 ×${tick.fileCount}" else "文件",
                        tint = mediaColor,
                        dark = dark,
                    )
                }
                if (tick.workStepCount > 0) {
                    TurnSemanticBadge(
                        text = "工具 ${tick.workStepCount}步",
                        tint = toolColor,
                        dark = dark,
                    )
                }
                if (tick.isEdited) {
                    TurnSemanticBadge(
                        text = "已编辑",
                        tint = colors.onSurfaceVariantSummary,
                        dark = dark,
                    )
                }
                if (tick.isStreaming) {
                    TurnSemanticBadge(
                        text = "生成中",
                        tint = colors.primary,
                        dark = dark,
                    )
                }
            }

            if (tick.inputSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = tick.inputSummary,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 19.sp,
                    ),
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val replyPreview = when {
                tick.outputSummary.isNotBlank() -> tick.outputSummary
                tick.isStreaming -> "正在生成回复…"
                else -> ""
            }
            if (replyPreview.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = replyPreview,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
