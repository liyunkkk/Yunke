package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.isSteerSupplement
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会话目录中的一轮。
 *
 * 轮边界与 buildShareTurns 同一语义：遇到下一条用户消息即封上一轮
 *（steer 补充不封轮，仅累加同轮附件信息）。[timelineIndex] 是该轮首条用户消息在
 * 时间线条目里的下标；跳转走 [firstUserMessageId] 经行下标中转，不直接使用时间线下标。
 */
internal data class TurnTick(
    val timelineIndex: Int,
    val firstUserMessageId: String,
    val inputSummary: String,
    val outputSummary: String,
    /** 1-based 轮次编号（1..total）。 */
    val turnNumber: Int = 1,
    /** 本轮最后一条助手消息的生成时间戳（毫秒）；旧消息缺失时为 null。 */
    val timestampMillis: Long? = null,
    /** 本轮用户消息附带的图片/视频数。 */
    val imageCount: Int = 0,
    /** 本轮用户消息附带的文件引用数。 */
    val fileCount: Int = 0,
    /** 本轮工作过程（思考/工具活动/工具摘要）的步数。 */
    val workStepCount: Int = 0,
    /** 本轮首条用户消息是否被编辑过。 */
    val isEdited: Boolean = false,
    /** 本轮是否存在正在流式生成的助手消息。 */
    val isStreaming: Boolean = false,
) {
    val hasAttachments: Boolean get() = imageCount > 0 || fileCount > 0
    val hasWorkSteps: Boolean get() = workStepCount > 0
}

/** 从时间线条目派生目录数据（含真实附件、工具步数、时间戳与编辑态）；调用方以 remember(timelineEntries) 持有结果。 */
internal fun buildTurnTicks(entries: List<AgentTimelineEntry>): List<TurnTick> {
    val ticks = ArrayList<TurnTick>()
    var pendingIndex = -1
    var pendingUserId = ""
    var pendingInput = ""
    var pendingImageCount = 0
    var pendingFileCount = 0
    var pendingWorkSteps = 0
    var pendingEdited = false
    var lastOutput = ""
    var lastTimestampMillis: Long? = null
    var pendingStreaming = false

    fun closeTurn() {
        if (pendingIndex >= 0) {
            ticks += TurnTick(
                timelineIndex = pendingIndex,
                firstUserMessageId = pendingUserId,
                inputSummary = pendingInput,
                outputSummary = lastOutput,
                turnNumber = ticks.size + 1,
                timestampMillis = lastTimestampMillis,
                imageCount = pendingImageCount,
                fileCount = pendingFileCount,
                workStepCount = pendingWorkSteps,
                isEdited = pendingEdited,
                isStreaming = pendingStreaming,
            )
        }
    }

    entries.forEachIndexed { index, entry ->
        when (entry) {
            is AgentTimelineEntry.WorkProcess -> {
                if (pendingIndex >= 0) {
                    pendingWorkSteps += entry.messages.size
                }
            }
            is AgentTimelineEntry.Message -> {
                when (val message = entry.message) {
                    is UserMessageUi -> {
                        val parsed = AgentFileReferencePromptCodec.parse(message.content)
                        // steer 补充是同一轮续跑，不封轮、不改主标题，但累加同轮附件计数。
                        if (message.isSteerSupplement()) {
                            if (pendingIndex >= 0) {
                                pendingImageCount += message.images.size
                                pendingFileCount += parsed.references.size
                            }
                            return@forEachIndexed
                        }
                        closeTurn()
                        pendingIndex = index
                        pendingUserId = message.id
                        pendingInput = AgentFileReferencePolicy.titleSource(parsed.request, parsed.references)
                            .ifBlank { message.content.trim() }
                            .collapseSummaryWhitespace(MAX_SUMMARY_CHARS)
                        pendingImageCount = message.images.size
                        pendingFileCount = parsed.references.size
                        pendingWorkSteps = 0
                        pendingEdited = message.isEdited
                        lastOutput = ""
                        lastTimestampMillis = null
                        pendingStreaming = false
                    }
                    is AgentMessageUi -> {
                        if (pendingIndex >= 0) {
                            if (message.content.isNotBlank()) {
                                lastOutput = message.content.collapseSummaryWhitespace(MAX_SUMMARY_CHARS)
                            }
                            if (message.generatedAtMillis != null) {
                                lastTimestampMillis = message.generatedAtMillis
                            }
                            if (message.isStreaming) {
                                pendingStreaming = true
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
    closeTurn()
    return ticks
}

private fun String.collapseSummaryWhitespace(maxChars: Int): String =
    lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .let { if (it.length > maxChars) it.take(maxChars) + "…" else it }

private const val MAX_SUMMARY_CHARS = 160

/** 轮数下限：少于 3 轮不显示边缘短柄。 */
internal const val MIN_TURN_TICKS = 3

internal val TickSemanticMediaLight = Color(0xFF0891B2)
internal val TickSemanticMediaDark = Color(0xFF22D3EE)
internal val TickSemanticToolLight = Color(0xFFD97706)
internal val TickSemanticToolDark = Color(0xFFFBBF24)

private val sameDayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val otherDayTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)

/** 格式化轮次时间标签：当日仅显示 HH:mm，跨日显示 MM-dd HH:mm。 */
internal fun formatTurnTimestamp(
    timestampMillis: Long?,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
): String? {
    val millis = timestampMillis ?: return null
    if (millis <= 0L) return null
    val zoned = Instant.ofEpochMilli(millis).atZone(zone)
    val formatter = if (zoned.toLocalDate() == today) sameDayTimeFormatter else otherDayTimeFormatter
    return formatter.format(zoned)
}

/**
 * 把列表视口位置（首可见行的浮点下标）换算成浮点轮次，用于短柄进度与目录定位。
 * 轮边界是该轮首条用户消息在行下标空间里的下标（调用方用消息 id 经 timelineRows 换算后传入）；
 * 行位置在相邻边界间线性插值。
 */
internal fun resolveVisibleTurn(
    itemPosition: Float,
    turnBoundaries: List<Int>,
    totalItems: Int,
): Float {
    if (turnBoundaries.isEmpty()) return -1f
    val lastTurn = (turnBoundaries.size - 1).toFloat()
    if (itemPosition <= turnBoundaries.first()) return 0f
    for (i in 0 until turnBoundaries.size - 1) {
        val start = turnBoundaries[i]
        val end = turnBoundaries[i + 1]
        if (itemPosition < end) {
            return i + (itemPosition - start) / (end - start)
        }
    }
    val lastSpan = (totalItems - turnBoundaries.last()).coerceAtLeast(1)
    return (lastTurn + (itemPosition - turnBoundaries.last()) / lastSpan).coerceAtMost(lastTurn)
}

/** 固定尺寸的会话目录入口：滚动只改变短柄内的进度，点按直接打开目录。 */
@Composable
internal fun TurnTickRail(
    turnCount: Int,
    currentTurn: () -> Float,
    isStreaming: Boolean,
    onOpenOutline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (turnCount < MIN_TURN_TICKS) return

    val colors = MiuixTheme.colorScheme // App 主题已把 COUI 与自定义色映射到此色板。
    val trackAlpha = if (isLiquidGlassDark()) 0.22f else 0.16f
    val label = stringResource(R.string.chat_open_turn_outline)
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val streamAlpha = if (isStreaming) {
        rememberInfiniteTransition(label = "turnHandleStreamPulse").animateFloat(
            initialValue = 0.70f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "turnHandleThumbAlpha",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(width = 20.dp, height = 56.dp)
            .semantics { contentDescription = label }
            // 短柄与消息列表是兄弟节点，列表不会替按钮取消手势；在此区分拖动与轻点。
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var dragged = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        dragged = dragged || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        if (dragged) change.consume()
                        if (!change.pressed) break
                    }
                }
            }
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                onOpenOutline()
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Canvas(
            modifier = Modifier
                .padding(end = 3.dp)
                .width(5.dp)
                .fillMaxHeight(),
        ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val active = focused || pressed
            val trackColor = if (active) colors.primary.copy(alpha = 0.36f)
                else colors.onSurface.copy(alpha = trackAlpha)
            drawRoundRect(
                color = trackColor,
                cornerRadius = CornerRadius(minOf(size.width, size.height) / 2f),
            )
            // 在绘制阶段读滚动与流式动画状态，不随进度重组或重测消息列表。
            val turn = currentTurn()
            val fraction = if (turn < 0f) 1f else (turn / (turnCount - 1)).coerceIn(0f, 1f)
            val thumbHeight = minOf(14.dp.toPx(), size.height * 0.45f)
            val thumbWidth = size.width * 0.62f
            val gap = minOf(4.dp.toPx(), (size.height - thumbHeight) / 2f)
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(
                    x = (size.width - thumbWidth) / 2f,
                    y = gap + (size.height - thumbHeight - 2 * gap) * fraction,
                ),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = CornerRadius(minOf(thumbWidth, thumbHeight) / 2f),
                alpha = if (active) 1f else streamAlpha?.value ?: 0.85f,
            )
        }
    }
}

@Composable
internal fun TurnSemanticBadge(
    text: String,
    tint: Color,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(tint.copy(alpha = if (dark) 0.22f else 0.13f))
            .padding(horizontal = 5.5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
        )
    }
}

/**
 * State 04：流式输出期间用户上翻查看旧消息时的底部液态玻璃「生成中 · 回到最新 ↓」追尾胶囊。
 */
@Composable
internal fun StreamingJumpToBottomPill(
    visible: Boolean,
    backdrop: LayerBackdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(200), initialScale = 0.90f),
        exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f),
        modifier = modifier,
    ) {
        val dark = isLiquidGlassDark()
        val primaryColor = MiuixTheme.colorScheme.primary
        val haptics = LocalHapticFeedback.current
        val pillShape = RoundedCornerShape(18.dp)
        val transition = rememberInfiniteTransition(label = "streamingJumpPulse")
        val dotAlpha by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "streamingJumpDotAlpha",
        )

        Row(
            modifier = Modifier
                .liquidGlassSurface(
                    shape = pillShape,
                    backdrop = backdrop,
                    surfaceAlpha = if (dark) 0.68f else 0.74f,
                    elevation = 8.dp,
                )
                .clickable(
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                    onClick()
                }
                .padding(horizontal = 13.dp, vertical = 7.dp)
                .semantics { contentDescription = "生成中，点击回到底部最新消息" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(primaryColor),
            )
            Text(
                text = "生成中 · 回到最新",
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = primaryColor,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = primaryColor,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}
