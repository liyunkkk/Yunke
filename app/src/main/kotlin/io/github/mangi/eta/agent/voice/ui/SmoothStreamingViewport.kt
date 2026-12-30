// 移植自上游 Mangi-11/Eta：47a43243 的 AssistantReplyCard.kt 中 SmoothStreamingViewport 部分，
// 并含 2ae9ca67 键盘二次抖动修复的 viewport 部分（preferredMax/layoutMax 两层边界，
// 即上游 HEAD 0cc7e12c 的最终形态）。算法与状态机逐字保留，仅做以下适配：
// - smoothStreamingViewport / reportViewportContentHeight 由 private 改 internal，供主面板接入；
// - 新增 rememberSmoothStreamingViewportState 与 Dp 重载（文件末尾，标注「YuNke 适配新增」）；
// - 不依赖上游独有状态（EtaVoicePhase、卡片入场/拖拽、Miuix folmeSpring 均未移植）。
package io.github.mangi.eta.agent.voice.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

private const val ViewportSpringResponseSeconds = 0.30f
private const val ViewportSettledEpsilonPx = 0.5f

internal data class SmoothHeightStep(
    val heightPx: Float,
    val velocityPxPerSec: Float,
    val settled: Boolean,
)

/**
 * 临界阻尼二阶弹簧（ζ = 1）的解析步进：无条件数值稳定、严格无过冲，
 * 且在流式文本连续换行时自然承接已有速度，把离散的行高跳变转化为连续丝滑的视口生长。
 */
internal fun advanceCriticallyDampedHeight(
    currentPx: Float,
    velocityPxPerSec: Float,
    targetPx: Float,
    elapsedSeconds: Float,
    responseSeconds: Float = ViewportSpringResponseSeconds,
): SmoothHeightStep {
    val dt = elapsedSeconds.coerceIn(0f, 0.05f)
    val displacement = currentPx - targetPx
    if (abs(displacement) <= ViewportSettledEpsilonPx) {
        return SmoothHeightStep(heightPx = targetPx, velocityPxPerSec = 0f, settled = true)
    }
    if (dt <= 0f) {
        return SmoothHeightStep(heightPx = currentPx, velocityPxPerSec = velocityPxPerSec, settled = false)
    }
    val omega = (2.0 * PI / responseSeconds).toFloat()
    // 限制朝目标方向的速度不超过临界包络，数学上杜绝目标连续跳动后的过冲回弹。
    val clampedVelocity = if (displacement < 0f) {
        velocityPxPerSec.coerceIn(0f, -omega * displacement)
    } else {
        velocityPxPerSec.coerceIn(-omega * displacement, 0f)
    }
    val decay = exp(-omega * dt)
    val b = clampedVelocity + omega * displacement
    val nextDisplacement = (displacement + b * dt) * decay
    val nextVelocity = (clampedVelocity - omega * b * dt) * decay
    val rawNext = targetPx + nextDisplacement
    val boundedNext = if (displacement < 0f) {
        rawNext.coerceIn(currentPx, targetPx)
    } else {
        rawNext.coerceIn(targetPx, currentPx)
    }
    val settled = abs(targetPx - boundedNext) <= ViewportSettledEpsilonPx
    return if (settled) {
        SmoothHeightStep(heightPx = targetPx, velocityPxPerSec = 0f, settled = true)
    } else {
        SmoothHeightStep(heightPx = boundedNext, velocityPxPerSec = nextVelocity, settled = false)
    }
}

/**
 * 悬浮卡片正文视口的平滑高度控制器。
 *
 * - 首帧直接以真实内容高度落地，绝不从 0dp 弹出放大；
 * - 生长阶段由临界阻尼弹簧平滑推进外框高度；
 * - 触达最大高度上限后外框完全静止，视口保持固定交由用户自行滚动。
 */
@Stable
internal class SmoothStreamingViewportState {
    private val wakeups = Channel<Unit>(capacity = Channel.CONFLATED)
    private var viewportNode: SmoothStreamingViewportNode? = null

    internal var initialized: Boolean = false
        private set
    internal var latestContentPx: Int = 0
    internal var currentHeightPx: Float = 0f
        private set
    private var velocityPxPerSec: Float = 0f
    private var targetHeightPx: Float = 0f
    private var highWaterPx: Float = 0f
    private var settledContentPx: Int = -1
    private var minHeightPx: Int = 0
    private var maxHeightPx: Int = 0
    private var monotonic: Boolean = false

    private val growingState = mutableStateOf(false)

    val isGrowing: Boolean get() = growingState.value

    internal fun attach(node: SmoothStreamingViewportNode) {
        viewportNode = node
        if (abs(targetHeightPx - currentHeightPx) > ViewportSettledEpsilonPx) {
            wakeups.trySend(Unit)
        }
    }

    internal fun detach(node: SmoothStreamingViewportNode) {
        if (viewportNode === node) viewportNode = null
    }

    /**
     * 喂入内容自然高度（px，未夹紧）。非 Lazy 内容由 [reportViewportContentHeight] 自动调用；
     * LazyColumn 内容（如 AgentConversationMessages）量不到总高，由接入方估算后手动调用，
     * 例如按可见条目平均高 × 总条目数，或按流式文本行数估算。值变化且已初始化时自动重算目标。
     */
    internal fun onContentMeasured(heightPx: Int) {
        val changed = latestContentPx != heightPx
        latestContentPx = heightPx
        if (changed && initialized) {
            syncTarget(minHeightPx = minHeightPx, maxHeightPx = maxHeightPx, monotonic = monotonic)
        }
    }

    internal fun initialize(
        initialHeightPx: Int,
        minHeightPx: Int,
        maxHeightPx: Int,
        monotonic: Boolean,
    ) {
        this.minHeightPx = minHeightPx
        this.maxHeightPx = maxHeightPx
        this.monotonic = monotonic
        val height = initialHeightPx.toFloat()
        initialized = true
        currentHeightPx = height
        targetHeightPx = height
        velocityPxPerSec = 0f
        highWaterPx = if (monotonic) height else 0f
        settledContentPx = if (monotonic) -1 else latestContentPx
        updateDerivedFlags()
    }

    internal fun syncTarget(
        minHeightPx: Int,
        maxHeightPx: Int,
        monotonic: Boolean,
    ) {
        this.minHeightPx = minHeightPx
        this.maxHeightPx = maxHeightPx
        this.monotonic = monotonic
        if (!initialized) return

        // 自然高度上限收紧（如窗口尺寸变化）时立即夹紧当前高度。
        val maxFloat = maxHeightPx.toFloat()
        val minFloat = minHeightPx.toFloat()
        if (currentHeightPx > maxFloat) {
            currentHeightPx = maxFloat
            if (velocityPxPerSec > 0f) velocityPxPerSec = 0f
        } else if (currentHeightPx < minFloat) {
            currentHeightPx = minFloat
            if (velocityPxPerSec < 0f) velocityPxPerSec = 0f
        }

        val desired = latestContentPx.coerceIn(minHeightPx, maxHeightPx).toFloat()
        val effectiveTarget = if (monotonic) {
            highWaterPx = maxOf(highWaterPx, desired)
            settledContentPx = -1
            highWaterPx.coerceIn(minFloat, maxFloat)
        } else {
            if (settledContentPx < 0) {
                settledContentPx = latestContentPx
            } else if (latestContentPx != settledContentPx) {
                // 流式完全稳定后若内容主动变化（如手动折叠/展开思考过程），释放单调下限以平滑伸缩。
                highWaterPx = 0f
                settledContentPx = latestContentPx
            }
            maxOf(desired, highWaterPx).coerceIn(minFloat, maxFloat)
        }

        targetHeightPx = effectiveTarget
        updateDerivedFlags()
        if (abs(targetHeightPx - currentHeightPx) > ViewportSettledEpsilonPx) {
            wakeups.trySend(Unit)
        }
    }

    suspend fun runFrameClock() {
        while (currentCoroutineContext().isActive) {
            if (!initialized || abs(targetHeightPx - currentHeightPx) <= ViewportSettledEpsilonPx) {
                if (initialized && currentHeightPx != targetHeightPx) {
                    currentHeightPx = targetHeightPx
                    velocityPxPerSec = 0f
                    updateDerivedFlags()
                    viewportNode?.invalidateMeasurement()
                }
                wakeups.receive()
                continue
            }

            var previousFrameNanos = withFrameNanos { it }
            while (currentCoroutineContext().isActive) {
                if (!initialized || abs(targetHeightPx - currentHeightPx) <= ViewportSettledEpsilonPx) {
                    currentHeightPx = targetHeightPx
                    velocityPxPerSec = 0f
                    updateDerivedFlags()
                    viewportNode?.invalidateMeasurement()
                    break
                }
                val frameNanos = withFrameNanos { it }
                val elapsed = ((frameNanos - previousFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                previousFrameNanos = frameNanos
                val step = advanceCriticallyDampedHeight(
                    currentPx = currentHeightPx,
                    velocityPxPerSec = velocityPxPerSec,
                    targetPx = targetHeightPx,
                    elapsedSeconds = elapsed,
                )
                currentHeightPx = step.heightPx.coerceIn(minHeightPx.toFloat(), maxHeightPx.toFloat())
                velocityPxPerSec = step.velocityPxPerSec
                updateDerivedFlags()
                viewportNode?.invalidateMeasurement()
                if (step.settled) break
            }
        }
    }

    private fun updateDerivedFlags() {
        val nextGrowing = initialized && (targetHeightPx - currentHeightPx) > 1f
        if (growingState.value != nextGrowing) {
            growingState.value = nextGrowing
        }
    }
}

/**
 * 把容器高度交给 [state] 的临界阻尼弹簧平滑推进：内容长高时外框丝滑生长，
 * 触达 [maxHeightPx] 后外框与视口完全固定（不再随流式增高），内部滚动交由子内容自己处理。
 *
 * 两层边界（2ae9ca67）：[maxHeightPx] 是自然高度上限（preferredMax，如 56% 屏高），
 * 弹簧只追踪这一层，不被软键盘临时压扁篡改；本帧实际剩余空间（layoutMax，来自
 * 父约束 constraints.maxHeight，同步响应 IME 与多行输入）在同一 Measure Pass 直接
 * 夹紧输出高度，键盘升降只夹紧渲染、不回写弹簧状态，消除二次抖动。
 *
 * 接入方式（主面板容器）：
 * ```
 * val viewportState = rememberSmoothStreamingViewportState()
 * Box(
 *     Modifier
 *         .weight(1f, fill = false)   // 关键：weight(fill=false) 让 layoutMax 随 IME/输入行数变化
 *         .fillMaxWidth()
 *         .smoothStreamingViewport(viewportState, minHeightPx, maxHeightPx, monotonic = isStreaming)
 * ) {
 *     AgentConversationMessages(..., modifier = Modifier.fillMaxSize())
 * }
 * ```
 * 内容自然高度的来源二选一：
 * - 非 Lazy 内容：给内容根节点加 [reportViewportContentHeight]（上游原用法）；
 * - LazyColumn（如 AgentConversationMessages）：无法直接量到总内容高，由接入方估算后
 *   调用 [SmoothStreamingViewportState.onContentMeasured] 喂入。
 *
 * [monotonic] 为 true（流式中）时高度只增不减（高水位），避免分拍提交/重排时的回缩抖动；
 * 流式结束后置 false，内容主动变化（折叠/展开）时释放高水位平滑伸缩。
 */
internal fun Modifier.smoothStreamingViewport(
    state: SmoothStreamingViewportState,
    minHeightPx: Int,
    maxHeightPx: Int,
    monotonic: Boolean,
): Modifier = this then SmoothStreamingViewportElement(
    state = state,
    minHeightPx = minHeightPx,
    maxHeightPx = maxHeightPx,
    monotonic = monotonic,
)

private data class SmoothStreamingViewportElement(
    val state: SmoothStreamingViewportState,
    val minHeightPx: Int,
    val maxHeightPx: Int,
    val monotonic: Boolean,
) : ModifierNodeElement<SmoothStreamingViewportNode>() {
    override fun create(): SmoothStreamingViewportNode = SmoothStreamingViewportNode(
        state = state,
        minHeightPx = minHeightPx,
        maxHeightPx = maxHeightPx,
        monotonic = monotonic,
    )

    override fun update(node: SmoothStreamingViewportNode) {
        node.updateParams(state, minHeightPx, maxHeightPx, monotonic)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "smoothStreamingViewport"
    }
}

internal class SmoothStreamingViewportNode(
    private var state: SmoothStreamingViewportState,
    private var minHeightPx: Int,
    private var maxHeightPx: Int,
    private var monotonic: Boolean,
) : Modifier.Node(), LayoutModifierNode {
    override fun onAttach() {
        state.attach(this)
    }

    override fun onDetach() {
        state.detach(this)
    }

    fun updateParams(
        nextState: SmoothStreamingViewportState,
        nextMinHeightPx: Int,
        nextMaxHeightPx: Int,
        nextMonotonic: Boolean,
    ) {
        val stateChanged = state !== nextState
        val boundsChanged = minHeightPx != nextMinHeightPx || maxHeightPx != nextMaxHeightPx
        val policyChanged = monotonic != nextMonotonic
        if (stateChanged && isAttached) state.detach(this)
        state = nextState
        minHeightPx = nextMinHeightPx
        maxHeightPx = nextMaxHeightPx
        monotonic = nextMonotonic
        if (stateChanged && isAttached) state.attach(this)
        if (boundsChanged || policyChanged) {
            state.syncTarget(minHeightPx, maxHeightPx, monotonic)
            if (boundsChanged && isAttached) invalidateMeasurement()
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        // 区分两层边界：
        // - preferredMax：自然内容高度上限（如 56% 屏高），由流式弹簧追踪，不被软键盘临时压扁篡改；
        // - layoutMax：本帧实际剩余空间（同步响应 IME 与多行输入），在同一 Measure Pass 直接夹紧输出高度。
        val preferredMax = maxHeightPx.coerceAtLeast(0)
        val preferredMin = minHeightPx.coerceIn(0, preferredMax)
        val layoutMax = constraints.maxHeight.coerceIn(0, preferredMax)
        val layoutMin = minHeightPx.coerceIn(0, layoutMax)
        if (!state.initialized) {
            val childConstraints = Constraints(
                minWidth = constraints.minWidth,
                maxWidth = constraints.maxWidth,
                minHeight = layoutMin,
                maxHeight = layoutMax,
            )
            val placeable = measurable.measure(childConstraints)
            val contentPx = if (state.latestContentPx > 0) state.latestContentPx else placeable.height
            val naturalInitialPx = contentPx.coerceIn(preferredMin, preferredMax)
            state.initialize(
                initialHeightPx = naturalInitialPx,
                minHeightPx = preferredMin,
                maxHeightPx = preferredMax,
                monotonic = monotonic,
            )
            val renderPx = naturalInitialPx.coerceIn(layoutMin, layoutMax)
            return layout(placeable.width, renderPx) {
                placeable.place(0, 0)
            }
        }

        val renderPx = state.currentHeightPx.roundToInt().coerceIn(layoutMin, layoutMax)
        val childConstraints = Constraints(
            minWidth = constraints.minWidth,
            maxWidth = constraints.maxWidth,
            minHeight = renderPx,
            maxHeight = renderPx,
        )
        val placeable = measurable.measure(childConstraints)
        state.syncTarget(minHeightPx = preferredMin, maxHeightPx = preferredMax, monotonic = monotonic)
        return layout(placeable.width, renderPx) {
            placeable.place(0, 0)
        }
    }
}

/**
 * 上报非 Lazy 内容的自然高度给 [state]（上游原用法：加在滚动容器内的内容根节点上）。
 * LazyColumn 内容不要用这个——量到的只是视口高；改走
 * [SmoothStreamingViewportState.onContentMeasured] 手动喂估算值。
 */
internal fun Modifier.reportViewportContentHeight(state: SmoothStreamingViewportState): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        state.onContentMeasured(placeable.height)
        layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
        }
    }

// ---- YuNke 适配新增（上游无此二函数，上游在 AssistantReplyCard 内手动 remember + LaunchedEffect）----

/**
 * 创建并驱动 [SmoothStreamingViewportState]：remember 状态并启动帧时钟协程，
 * 离开组合时自动取消。主面板接入时用这个，不必再手动 `LaunchedEffect { state.runFrameClock() }`。
 */
@Composable
internal fun rememberSmoothStreamingViewportState(): SmoothStreamingViewportState {
    val state = remember { SmoothStreamingViewportState() }
    LaunchedEffect(state) {
        state.runFrameClock()
    }
    return state
}

/** [smoothStreamingViewport] 的 Dp 重载，语义与 px 版完全一致。 */
@Composable
internal fun Modifier.smoothStreamingViewport(
    state: SmoothStreamingViewportState,
    minHeight: Dp,
    maxHeight: Dp,
    monotonic: Boolean,
): Modifier {
    val density = LocalDensity.current
    return smoothStreamingViewport(
        state = state,
        minHeightPx = with(density) { minHeight.roundToPx() },
        maxHeightPx = with(density) { maxHeight.roundToPx() },
        monotonic = monotonic,
    )
}
