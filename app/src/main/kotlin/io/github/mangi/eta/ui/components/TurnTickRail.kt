package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会话页纵向液态玻璃时间轨（Turn Tick Rail）的一轮刻度。
 *
 * 轮边界与 buildShareTurns 同一语义：遇到下一条用户消息即封上一轮
 *（steer 补充不封轮，仅累加同轮附件信息）。[timelineIndex] 是该轮首条用户消息在
 * 时间线条目里的下标，仅用于跟随换算；跳转一律走 [firstUserMessageId] 经行下标
 * 中转（见 AgentChatBody 的 jumpToTick），不要直接拿它当 LazyColumn 下标。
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

/** 从时间线条目派生刻度数据（含真实附件、工具步数、时间戳与编辑态）；调用方以 remember(timelineEntries) 持有结果。 */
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

/** 轮数下限：少于 3 轮不显示时间轨。 */
internal const val MIN_TURN_TICKS = 3

/** 纵向液态玻璃时间轨标准宽度（按住/展开态，含触控热区）。 */
internal val TurnTickRailWidth = 34.dp

/** 滚动轻显态的窄胶囊宽度。 */
private val TurnTickRailIdleWidth = 26.dp

/** 静读自动收边后的极细贴边拉耳宽度（完全落在正文 16dp 右边距内，0 像素遮挡文字）。 */
internal val TurnTickRailDockedWidth = 5.dp

/** 贴边拉耳高度与触控热区宽度。 */
private val TurnTickRailDockedHeight = 56.dp
private val TurnTickRailDockedHitWidth = 20.dp
private val TurnTickRailExpandedHeight = 312.dp

/** 兼容旧引用。 */
internal val TurnTickRailHeight = TurnTickRailWidth

/** 纵向相邻横向刻度间距（10dp 远大于刻度厚度 2~3.2dp，彻底杜绝粘连重叠）。 */
private val TickSlot = 10.dp

/** 轨首尾各 24dp 的 alpha 渐隐。 */
private val EdgeFadeLength = 24.dp

/** 横向精密游标刻度几何参数（宽 >> 高，与旧版竖画 Bug 彻底区分）。 */
private val ActiveTickLengthIdle = 12.dp
private val ActiveTickLengthScrub = 17.dp
private val ActiveTickThicknessIdle = 2.6.dp
private val ActiveTickThicknessScrub = 3.2.dp

private val MilestoneTickBaseLength = 7.5.dp
private val StandardTickBaseLength = 5.0.dp
private val FisheyeLengthBoost = 6.5.dp
private val BaseTickThickness = 1.9.dp
private val FisheyeThicknessBoost = 0.65.dp

private val SemanticDotRadius = 1.75.dp
private val SemanticDotGap = 4.dp

/** 刮擦中或轻滑触发「时间线目录」的左滑距离阈值。 */
private val SwipeLeftOpenOutlineThreshold = 42.dp

/** 语义色点色值（浅/深主题高可读性校准）。 */
internal val TickSemanticMediaLight = Color(0xFF0891B2)
internal val TickSemanticMediaDark = Color(0xFF22D3EE)
internal val TickSemanticToolLight = Color(0xFFD97706)
internal val TickSemanticToolDark = Color(0xFFFBBF24)

/**
 * 高斯鱼眼权重曲线：[distance] 为刻度到中心轮（浮点）的格数差。
 * 中心处为 1.0，两侧按高斯曲线平滑衰减至 0，形成精密游标波浪手感。
 */
internal fun turnTickFisheyeWeight(distance: Float, sigma: Float = 2.15f): Float {
    val safeSigma = sigma.coerceAtLeast(0.1f)
    val ratio = distance / safeSigma
    return exp(-0.5f * ratio * ratio)
}

/** 格式化 `#08 / 24` 轮次徽标（总数 ≥ 10 时两位补零对齐）。 */
internal fun formatTurnBadge(turnNumber: Int, totalTurns: Int): String {
    val safeTotal = totalTurns.coerceAtLeast(turnNumber.coerceAtLeast(1))
    val numText = if (safeTotal >= 10) turnNumber.toString().padStart(2, '0') else turnNumber.toString()
    return "#$numText / $safeTotal"
}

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
 * 把列表视口位置（首可见行的浮点下标）换算成浮点轮次，用于刻度带跟随屏幕内容整体滑动。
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

/**
 * 方案 A + C 融合版纵向液态玻璃时间轨：
 * - 无色液态玻璃游标胶囊外壳（复用 VoiceGlassTokens / miuix textureBlur，常温 0 离屏采样）
 * - 横向精密游标刻度 + 高斯鱼眼波浪放大 + 主色发光指针，彻底解决旧版竖条粘连重叠
 * - 刻度旁微语义色点（青点 = 含图/文件附件，琥珀 = 多步工具/思考，末轮蓝点呼吸 = 流式生成中）
 * - 轨顶一键展开「对话时间线目录」、轨底一键「回到底部」、刮擦左滑亦可无缝唤出目录
 * - 轻显态顶部附带极小「8/24」计数微标，按住刮擦时交由左侧液态玻璃富预览卡接管
 */
@Composable
internal fun TurnTickRail(
    ticks: List<TurnTick>,
    currentTurn: State<Float>,
    onTap: (TurnTick) -> Unit,
    onScrubStart: () -> Unit,
    onScrubTick: (TurnTick) -> Unit,
    onScrubEnd: (atLatest: Boolean) -> Unit,
    onBubbleChanged: (TurnTick?) -> Unit,
    visible: Boolean = true,
    docked: Boolean = false,
    isStreaming: Boolean = false,
    backdrop: LayerBackdrop? = null,
    onOpenOutline: (() -> Unit)? = null,
    onJumpToBottom: (() -> Unit)? = null,
    onWakeRail: (() -> Unit)? = null,
    onScrubYFractionChanged: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (ticks.size < MIN_TURN_TICKS) return

    val railAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "turnTickRailAlpha",
    )

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val dark = isLiquidGlassDark()

    val slotPx = with(density) { TickSlot.toPx() }
    val edgeFadePx = with(density) { EdgeFadeLength.toPx() }
    val activeLenIdlePx = with(density) { ActiveTickLengthIdle.toPx() }
    val activeLenScrubPx = with(density) { ActiveTickLengthScrub.toPx() }
    val activeThickIdlePx = with(density) { ActiveTickThicknessIdle.toPx() }
    val activeThickScrubPx = with(density) { ActiveTickThicknessScrub.toPx() }
    val milestoneLenPx = with(density) { MilestoneTickBaseLength.toPx() }
    val standardLenPx = with(density) { StandardTickBaseLength.toPx() }
    val fisheyeLenBoostPx = with(density) { FisheyeLengthBoost.toPx() }
    val baseThickPx = with(density) { BaseTickThickness.toPx() }
    val fisheyeThickBoostPx = with(density) { FisheyeThicknessBoost.toPx() }
    val dotRadiusPx = with(density) { SemanticDotRadius.toPx() }
    val dotGapPx = with(density) { SemanticDotGap.toPx() }
    val swipeLeftThresholdPx = with(density) { SwipeLeftOpenOutlineThreshold.toPx() }

    var railLengthPx by remember { mutableFloatStateOf(0f) }
    var scrubTurn by remember { mutableFloatStateOf(-1f) }
    var scrubTarget by remember { mutableIntStateOf(-1) }
    var touching by remember { mutableStateOf(false) }

    val effectiveDocked = docked && !touching
    val touchAnim by animateFloatAsState(
        targetValue = if (touching) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "turnTickTouch",
    )
    val expandAnim by animateFloatAsState(
        targetValue = if (effectiveDocked) 0f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.86f),
        label = "turnTickExpand",
    )
    val capsuleWidth by animateDpAsState(
        targetValue = when {
            effectiveDocked -> TurnTickRailDockedWidth
            touching -> TurnTickRailWidth
            else -> TurnTickRailIdleWidth
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.86f),
        label = "turnTickCapsuleWidth",
    )
    val capsuleHeight by animateDpAsState(
        targetValue = if (effectiveDocked) TurnTickRailDockedHeight else TurnTickRailExpandedHeight,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.86f),
        label = "turnTickCapsuleHeight",
    )
    val edgePadding by animateDpAsState(
        targetValue = if (effectiveDocked) 2.dp else 6.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.86f),
        label = "turnTickEdgePadding",
    )

    val currentTicks by rememberUpdatedState(ticks)
    val currentEffectiveDocked by rememberUpdatedState(effectiveDocked)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubTick by rememberUpdatedState(onScrubTick)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentOnBubbleChanged by rememberUpdatedState(onBubbleChanged)
    val currentOnOpenOutline by rememberUpdatedState(onOpenOutline)
    val currentOnJumpToBottom by rememberUpdatedState(onJumpToBottom)
    val currentOnWakeRail by rememberUpdatedState(onWakeRail)
    val currentOnScrubYFractionChanged by rememberUpdatedState(onScrubYFractionChanged)

    fun displayTurn(): Float = when {
        scrubTurn >= 0f -> scrubTurn
        currentTurn.value >= 0f -> currentTurn.value.coerceIn(0f, currentTicks.lastIndex.toFloat())
        else -> currentTicks.lastIndex.toFloat()
    }

    fun fireScrubTarget() {
        val index = scrubTurn.roundToInt().coerceIn(0, currentTicks.lastIndex)
        if (index == scrubTarget) return
        scrubTarget = index
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        currentOnScrubTick(currentTicks[index])
        currentOnBubbleChanged(currentTicks[index])
    }

    val primaryColor = MiuixTheme.colorScheme.primary
    val tickBaseColor = if (dark) Color(0xFFD5DCE8) else Color(0xFF475266)
    val mediaDotColor = if (dark) TickSemanticMediaDark else TickSemanticMediaLight
    val toolDotColor = if (dark) TickSemanticToolDark else TickSemanticToolLight
    val dividerColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    // 仅在轨道可见且末轮正在流式生成时运行呼吸动画，平时 0 动画开销。
    val hasStreamingTail = isStreaming || ticks.lastOrNull()?.isStreaming == true
    val pulsePhase = if (visible && hasStreamingTail) {
        val transition = rememberInfiniteTransition(label = "turnTickStreamPulse")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "turnTickStreamPulseAlpha",
        )
        value
    } else {
        0f
    }

    val activeDisplayIndex by remember(ticks.size) {
        derivedStateOf { displayTurn().roundToInt().coerceIn(0, (currentTicks.size - 1).coerceAtLeast(0)) }
    }
    val capsuleShape = RoundedCornerShape(17.dp)
    val dockedHandleBg = if (dark) Color.White.copy(alpha = 0.22f) else Color(0xFF1E293B).copy(alpha = 0.14f)
    val hitWidth = if (capsuleWidth < TurnTickRailDockedHitWidth) TurnTickRailDockedHitWidth else capsuleWidth

    Column(
        modifier = modifier
            .padding(end = edgePadding)
            .graphicsLayer { alpha = railAlpha },
        horizontalAlignment = Alignment.End,
    ) {
        // 滚动轻显态：极小浮标「8/24」，静读收边态和按住刮擦态均隐藏，绝不遮挡正文。
        AnimatedVisibility(
            visible = visible && !effectiveDocked && !touching,
            enter = fadeIn(tween(140)) + scaleIn(tween(160), initialScale = 0.88f),
            exit = fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.88f),
        ) {
            val counterShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .liquidGlassSurface(
                        shape = counterShape,
                        backdrop = backdrop,
                        surfaceAlpha = if (dark) 0.62f else 0.66f,
                        elevation = 4.dp,
                    )
                    .then(
                        if (visible && currentOnOpenOutline != null) {
                            Modifier.clickable(
                                role = Role.Button,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                currentOnOpenOutline?.invoke()
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${activeDisplayIndex + 1}/${ticks.size}",
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = primaryColor,
                    maxLines = 1,
                )
            }
        }

        // 外层稳定热区：停靠拉耳态视觉仅 5dp（0 遮挡正文），触控热区始终保持 ≥20dp 方便大拇指一键拉出。
        Box(
            modifier = Modifier
                .width(hitWidth)
                .height(capsuleHeight)
                .semantics {
                    if (effectiveDocked) {
                        contentDescription = "时间轨贴边拉耳，点按展开，上下拖动切换轮次，左滑打开目录"
                    }
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            // 视觉载体层（贴紧右缘）：静读为 5dp 极细拉耳（0 模糊开销），展开为无色液态玻璃胶囊。
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(capsuleWidth)
                    .height(capsuleHeight)
                    .then(
                        if (expandAnim > 0.08f) {
                            Modifier.liquidGlassSurface(
                                shape = capsuleShape,
                                backdrop = backdrop,
                                surfaceAlpha = if (dark) 0.56f else 0.52f,
                                elevation = (10f * expandAnim).dp,
                            )
                        } else {
                            Modifier
                                .clip(CircleShape)
                                .background(dockedHandleBg, CircleShape)
                        },
                    ),
            )

            // 交互与刻度内容层：宽度随 hitWidth，保证停靠态也能轻松抓到 Canvas 连续拖动展开。
            Column(
                modifier = Modifier
                    .width(hitWidth)
                    .height(capsuleHeight)
                    .padding(vertical = if (expandAnim > 0.35f) 4.dp else 0.dp),
                horizontalAlignment = Alignment.End,
            ) {
                // 轨顶：一键打开「对话时间线目录」（仅展开态显示）
                if (currentOnOpenOutline != null && expandAnim > 0.55f) {
                    val buttonAlpha = ((expandAnim - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .width(capsuleWidth)
                            .graphicsLayer { alpha = buttonAlpha },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(width = 22.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        primaryColor.copy(alpha = if (dark) 0.22f else 0.12f),
                                    )
                                    .then(
                                        if (visible && !effectiveDocked) {
                                            Modifier.clickable(
                                                role = Role.Button,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                                currentOnOpenOutline?.invoke()
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics { contentDescription = "打开对话时间线目录" },
                                contentAlignment = Alignment.Center,
                            ) {
                                OutlineMiniIcon(
                                    color = primaryColor,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.56f)
                                    .height(0.5.dp)
                                    .background(dividerColor),
                            )
                        }
                    }
                }

                // 中段：静读态在右缘 5dp 内绘制贴边进度微游标，展开态绘制横向精密游标刻度 + 高斯鱼眼波浪 + 语义微色点
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { railLengthPx = it.height.toFloat() }
                        .pointerInput(slotPx, visible, swipeLeftThresholdPx) {
                            // 隐藏时不接手势，绝不拦截消息区右侧点击与文本选择。
                            if (!visible) return@pointerInput
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startedDocked = currentEffectiveDocked
                                touching = true
                                val startTurn = displayTurn()
                                var totalDx = 0f
                                var totalDy = 0f
                                var scrubbing = false
                                var openedOutline = false

                                fun reportPointerFraction(yPx: Float) {
                                    if (railLengthPx > 0f) {
                                        currentOnScrubYFractionChanged((yPx / railLengthPx).coerceIn(0f, 1f))
                                    }
                                }
                                reportPointerFraction(down.position.y)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                            if (!scrubbing && !openedOutline) {
                                                touching = false
                                                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                                if (startedDocked && currentOnWakeRail != null) {
                                                    // 轻点贴边拉耳：唤醒完整时间轨，方便点击目录/回底或看清刻度。
                                                    currentOnWakeRail?.invoke()
                                                } else {
                                                    // 展开态未越过滑动阈值：轻点直接跳转到对应轮次。
                                                    val center = railLengthPx / 2f
                                                    val index = (displayTurn() + (down.position.y - center) / slotPx)
                                                        .roundToInt()
                                                        .coerceIn(0, currentTicks.lastIndex)
                                                    currentOnTap(currentTicks[index])
                                                }
                                            }
                                            break
                                        }

                                        val delta = change.positionChange()
                                        totalDx += delta.x
                                        totalDy += delta.y

                                        // 刮擦中或直接向左推越过阈值：顺滑唤出「时间线目录」。
                                        val canOpenOutline = currentOnOpenOutline != null
                                        val effectiveLeftThreshold = if (startedDocked) {
                                            swipeLeftThresholdPx * 0.8f
                                        } else {
                                            swipeLeftThresholdPx
                                        }
                                        val triggerOutlineDirect = !scrubbing && canOpenOutline &&
                                            -totalDx >= effectiveLeftThreshold &&
                                            abs(totalDx) > abs(totalDy) * 1.15f
                                        val triggerOutlineFromScrub = scrubbing && canOpenOutline &&
                                            -totalDx >= swipeLeftThresholdPx

                                        if (triggerOutlineDirect || triggerOutlineFromScrub) {
                                            openedOutline = true
                                            change.consume()
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            touching = false
                                            scrubTarget = -1
                                            scrubTurn = -1f
                                            currentOnBubbleChanged(null)
                                            if (scrubbing) {
                                                currentOnScrubEnd(false)
                                            }
                                            currentOnOpenOutline?.invoke()
                                            break
                                        }

                                        if (!scrubbing && abs(totalDy) >= touchSlop) {
                                            scrubbing = true
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            currentOnScrubStart()
                                        }

                                        if (scrubbing) {
                                            change.consume()
                                            reportPointerFraction(change.position.y)
                                            scrubTurn = (startTurn - totalDy / slotPx)
                                                .coerceIn(0f, currentTicks.lastIndex.toFloat())
                                            fireScrubTarget()
                                        }
                                    }
                                } finally {
                                    if (scrubbing && !openedOutline) {
                                        val atLatest = scrubTarget == currentTicks.lastIndex
                                        touching = false
                                        scrubTarget = -1
                                        scrubTurn = -1f
                                        currentOnBubbleChanged(null)
                                        currentOnScrubEnd(atLatest)
                                    } else if (!openedOutline) {
                                        touching = false
                                        scrubTarget = -1
                                        scrubTurn = -1f
                                    }
                                }
                            }
                        },
                ) {
                    val count = currentTicks.size
                    if (count == 0 || size.height <= 0f) return@Canvas

                    val turn = when {
                        scrubTurn >= 0f -> scrubTurn
                        currentTurn.value >= 0f -> currentTurn.value.coerceIn(0f, (count - 1).toFloat())
                        else -> (count - 1).toFloat()
                    }
                    val visualWidthPx = capsuleWidth.toPx().coerceAtMost(size.width)
                    val visualLeftPx = size.width - visualWidthPx

                    // 静读收边态：极简贴边拉耳上的主色进度小游标（紧贴最右 5dp 内，0 遮挡正文）
                    val handleFade = (1f - expandAnim * 2.2f).coerceIn(0f, 1f)
                    if (handleFade > 0.01f) {
                        val frac = if (count > 1) (turn / (count - 1).toFloat()).coerceIn(0f, 1f) else 1f
                        val thumbH = 14.dp.toPx().coerceAtMost(size.height * 0.45f)
                        val thumbW = (visualWidthPx * 0.62f).coerceAtLeast(2.2.dp.toPx())
                        val padY = 4.dp.toPx()
                        val travel = (size.height - thumbH - padY * 2f).coerceAtLeast(0f)
                        val thumbTop = padY + travel * frac
                        val thumbLeft = visualLeftPx + (visualWidthPx - thumbW) / 2f
                        drawRoundRect(
                            color = primaryColor,
                            topLeft = Offset(thumbLeft, thumbTop),
                            size = Size(thumbW, thumbH),
                            cornerRadius = CornerRadius(thumbW / 2f),
                            alpha = (if (hasStreamingTail && pulsePhase > 0f) 0.55f + 0.45f * pulsePhase else 0.85f) * handleFade,
                        )
                    }

                    val tickReveal = ((expandAnim - 0.30f) / 0.70f).coerceIn(0f, 1f)
                    if (tickReveal <= 0.01f) return@Canvas

                    val centerY = size.height / 2f
                    // 略微偏右留出左侧语义微色点的呼吸空间
                    val barCenterX = visualLeftPx + visualWidthPx * 0.56f
                    val highlight = turn.roundToInt().coerceIn(0, count - 1)
                    val maxBarWidth = (visualWidthPx - dotGapPx * 2f).coerceAtLeast(activeLenIdlePx * 0.75f)

                    for (i in 0 until count) {
                        val y = centerY + (i - turn) * slotPx
                        if (y < -slotPx || y > size.height + slotPx) continue

                        val topFade = (y / edgeFadePx).coerceIn(0f, 1f)
                        val bottomFade = ((size.height - y) / edgeFadePx).coerceIn(0f, 1f)
                        val edgeFade = minOf(topFade, bottomFade) * tickReveal
                        if (edgeFade <= 0.01f) continue

                        val tick = currentTicks[i]
                        val isActive = i == highlight
                        val isMilestone = (i == 0 || i == count - 1 || (i + 1) % 5 == 0)
                        val dist = abs(i - turn)
                        val gauss = turnTickFisheyeWeight(dist) * touchAnim

                        val barLength = if (isActive) {
                            (activeLenIdlePx + (activeLenScrubPx - activeLenIdlePx) * touchAnim)
                                .coerceAtMost(maxBarWidth)
                        } else {
                            val baseLen = if (isMilestone) milestoneLenPx else standardLenPx
                            (baseLen + fisheyeLenBoostPx * gauss).coerceAtMost(maxBarWidth * 0.88f)
                        }

                        val barThickness = if (isActive) {
                            activeThickIdlePx + (activeThickScrubPx - activeThickIdlePx) * touchAnim
                        } else {
                            baseThickPx + fisheyeThickBoostPx * gauss
                        }

                        val baseAlpha = when {
                            isActive -> 1f
                            isMilestone -> 0.68f + 0.24f * gauss
                            else -> 0.36f + 0.44f * gauss
                        }.coerceAtMost(1f)
                        val alpha = baseAlpha * edgeFade

                        val barLeft = barCenterX - barLength / 2f
                        val barTop = y - barThickness / 2f

                        // 中心当前轮在刮擦态附加克制的主色光晕
                        if (isActive && touchAnim > 0.05f) {
                            val haloPad = 2.dp.toPx() * touchAnim
                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(barLeft - haloPad, barTop - haloPad),
                                size = Size(barLength + haloPad * 2f, barThickness + haloPad * 2f),
                                cornerRadius = CornerRadius((barThickness + haloPad * 2f) / 2f),
                                alpha = 0.22f * touchAnim * edgeFade,
                            )
                        }

                        drawRoundRect(
                            color = if (isActive) primaryColor else tickBaseColor,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barLength, barThickness),
                            cornerRadius = CornerRadius(barThickness / 2f),
                            alpha = alpha,
                        )

                        // 语义微色点（方案 C）：青色 = 含图/文件附件，琥珀 = 多步工具/思考
                        if (!isActive && (tick.hasAttachments || tick.hasWorkSteps)) {
                            val dotColor = if (tick.hasAttachments) mediaDotColor else toolDotColor
                            val dotX = (barLeft - dotGapPx).coerceAtLeast(visualLeftPx + dotRadiusPx + 2.dp.toPx())
                            drawCircle(
                                color = dotColor,
                                radius = dotRadiusPx * (0.9f + 0.22f * gauss),
                                center = Offset(dotX, y),
                                alpha = (0.82f + 0.18f * gauss) * edgeFade,
                            )
                        }

                        // 末轮流式生成呼吸脉动指示（State 04）
                        if (hasStreamingTail && i == count - 1 && pulsePhase > 0f) {
                            val pulseX = (barLeft - dotGapPx).coerceAtLeast(visualLeftPx + dotRadiusPx + 2.5.dp.toPx())
                            drawCircle(
                                color = primaryColor,
                                radius = dotRadiusPx * 2.1f,
                                center = Offset(pulseX, y),
                                alpha = 0.28f * pulsePhase * edgeFade,
                            )
                            drawCircle(
                                color = primaryColor,
                                radius = dotRadiusPx * 1.1f,
                                center = Offset(pulseX, y),
                                alpha = pulsePhase * edgeFade,
                            )
                        }
                    }
                }

                // 轨底：一键回到底部最新消息（仅展开态显示）
                if (currentOnJumpToBottom != null && expandAnim > 0.55f) {
                    val buttonAlpha = ((expandAnim - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .width(capsuleWidth)
                            .graphicsLayer { alpha = buttonAlpha },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.56f)
                                    .height(0.5.dp)
                                    .background(dividerColor),
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(width = 22.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
                                    )
                                    .then(
                                        if (visible && !effectiveDocked) {
                                            Modifier.clickable(
                                                role = Role.Button,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                                currentOnJumpToBottom?.invoke()
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics { contentDescription = "回到底部最新消息" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    tint = if (dark) LiquidGlassInkSecondaryDark else LiquidGlassInkSecondaryLight,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 轨顶目录按钮使用的极锐利 3 行圆点目录矢量图标（13dp 下零像素发虚）。 */
@Composable
private fun OutlineMiniIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        val dotR = 1.05.dp.toPx()
        val ys = floatArrayOf(size.height * 0.22f, size.height * 0.50f, size.height * 0.78f)
        val dotX = dotR + 0.5.dp.toPx()
        val lineStart = dotX + dotR + 2.2.dp.toPx()
        val lineEnd = size.width - 0.5.dp.toPx()
        for (y in ys) {
            drawCircle(color = color, radius = dotR, center = Offset(dotX, y))
            drawLine(
                color = color,
                start = Offset(lineStart, y),
                end = Offset(lineEnd, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 拖动专属液态玻璃富预览卡片：
 * - 顶栏：#08 / 24 轮次徽标 + 回复时间戳 + 含图/文件/工具/已编辑语义标签
 * - 正文：加粗用户提问摘要（≤2 行）+ 次级 AI 回复预览（≤2 行）
 * - 底栏：「← 左滑展开全部目录」与「松手直达」交互引导
 * - 右侧主色尖角指向当前激活刻度
 */
@Composable
internal fun TurnTickBubble(
    tick: TurnTick,
    totalTurns: Int = tick.turnNumber,
    backdrop: LayerBackdrop? = null,
    onOpenOutline: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val dark = isLiquidGlassDark()
    val primaryColor = MiuixTheme.colorScheme.primary
    val primaryInk = if (dark) LiquidGlassInkDark else LiquidGlassInkLight
    val secondaryInk = if (dark) LiquidGlassInkSecondaryDark else LiquidGlassInkSecondaryLight
    val dividerColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val mediaColor = if (dark) TickSemanticMediaDark else TickSemanticMediaLight
    val toolColor = if (dark) TickSemanticToolDark else TickSemanticToolLight

    val cardShape = RoundedCornerShape(18.dp)
    val timeText = remember(tick.timestampMillis) { formatTurnTimestamp(tick.timestampMillis) }
    val turnBadge = remember(tick.turnNumber, totalTurns) { formatTurnBadge(tick.turnNumber, totalTurns) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 216.dp, max = 264.dp)
                .liquidGlassSurface(
                    shape = cardShape,
                    backdrop = backdrop,
                    surfaceAlpha = if (dark) 0.68f else 0.72f,
                    elevation = 12.dp,
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            // 顶行：#08 / 24 + 时间戳 + 语义微徽章（最多展示 2 个避免拥挤）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(primaryColor.copy(alpha = if (dark) 0.24f else 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = turnBadge,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = primaryColor,
                        maxLines = 1,
                    )
                }

                if (timeText != null) {
                    Text(
                        text = timeText,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = secondaryInk,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                var shownBadges = 0
                if (tick.imageCount > 0) {
                    TurnSemanticBadge(
                        text = if (tick.imageCount > 1) "图 ×${tick.imageCount}" else "图",
                        tint = mediaColor,
                        dark = dark,
                    )
                    shownBadges++
                } else if (tick.fileCount > 0) {
                    TurnSemanticBadge(
                        text = if (tick.fileCount > 1) "文件 ×${tick.fileCount}" else "文件",
                        tint = mediaColor,
                        dark = dark,
                    )
                    shownBadges++
                }
                if (tick.workStepCount > 0 && shownBadges < 2) {
                    TurnSemanticBadge(
                        text = "工具 ${tick.workStepCount}步",
                        tint = toolColor,
                        dark = dark,
                    )
                    shownBadges++
                }
                if (tick.isEdited && shownBadges < 2) {
                    TurnSemanticBadge(
                        text = "已编辑",
                        tint = secondaryInk,
                        dark = dark,
                    )
                }
            }

            if (tick.inputSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = tick.inputSummary,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp,
                    ),
                    color = primaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val previewBody = when {
                tick.outputSummary.isNotBlank() -> tick.outputSummary
                tick.isStreaming -> "正在生成回复…"
                else -> ""
            }
            if (previewBody.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = previewBody,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    ),
                    color = secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (onOpenOutline != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(dividerColor),
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "← 左滑展开全部目录",
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = primaryColor,
                        maxLines = 1,
                    )
                    Text(
                        text = "松手直达",
                        style = MiuixTheme.textStyles.footnote2.copy(fontSize = 10.sp),
                        color = secondaryInk,
                        maxLines = 1,
                    )
                }
            }
        }

        // 右侧主色微三角指针，指向当前激活刻度
        Canvas(
            modifier = Modifier
                .width(6.dp)
                .height(12.dp),
        ) {
            val path = Path().apply {
                moveTo(0f, 1.dp.toPx())
                lineTo(size.width, size.height / 2f)
                lineTo(0f, size.height - 1.dp.toPx())
                close()
            }
            drawPath(path = path, color = primaryColor)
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
