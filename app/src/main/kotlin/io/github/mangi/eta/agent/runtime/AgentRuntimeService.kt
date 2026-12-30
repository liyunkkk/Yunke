package io.github.mangi.eta.agent.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.app.Service
import io.github.mangi.eta.agent.question.AgentQuestionReceipt
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowInsets
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.device.AgentTaskSurfaceMode
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.tool.ForegroundExclusiveGate
import io.github.mangi.eta.agent.overlay.AgentOverlayCapsule
import io.github.mangi.eta.agent.overlay.AgentOverlayDockGeometry
import io.github.mangi.eta.agent.overlay.AgentOverlayDockStore
import io.github.mangi.eta.agent.overlay.AgentOverlayGestureEngine
import io.github.mangi.eta.agent.overlay.AgentOverlaySpatialState
import io.github.mangi.eta.agent.overlay.OverlayAnchor
import io.github.mangi.eta.agent.overlay.OverlayCardMetrics
import io.github.mangi.eta.agent.overlay.OverlayDockEdge
import io.github.mangi.eta.agent.overlay.OverlayViewport
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import io.github.mangi.eta.agent.virtualdisplay.YunkeVirtualDisplayBridge
import io.github.mangi.eta.agent.overlay.AgentHapticFeedback
import io.github.mangi.eta.agent.overlay.AgentResultCard
import io.github.mangi.eta.agent.overlay.AgentOverlayPhase
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.overlay.applyControlledEvent
import io.github.mangi.eta.agent.overlay.applyEvent
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.ModuleConfig
import io.github.mangi.eta.core.safeLogType
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 模块进程内的通用 Agent Runtime。
 *
 * Hook 入口只发送请求和接收结果；模型调用、工具执行、运行状态浮窗都在本服务中完成。
 */
internal class AgentRuntimeService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceMessenger = Messenger(IncomingHandler())

    private val sessions = AgentRuntimeSessionRegistry()
    private val questionLedger by lazy { io.github.mangi.eta.agent.question.AgentQuestionLedgerAndroid.forContext(applicationContext) }
    private val stopWorker = AgentRuntimeStopWorker { failure ->
        AndroidAgentLogger.warn("Runtime stop failed: type=${failure.safeLogType()}")
    }
    // 结果的落库与清理不再占用主线程：大结果集在主线程做整表替换会直接卡住界面。
    private val resultWorker = AgentRuntimeResultWorker { failure ->
        AndroidAgentLogger.warnThrottled("runtime_result_work_failed") {
            "Agent runtime result work failed: type=${failure.safeLogType()}"
        }
    }
    @Volatile private var destroyed = false
    private val pendingStartRequests = linkedMapOf<String, PendingStartRequest>()
    // Keep the originating identity and frozen mode even after terminal registry removal.
    @Volatile
    private var overlaySession: AgentRuntimeSession? = null
    private val overlayRunId: String?
        get() = overlaySession?.runId
    @Volatile private var executionNotificationTracker: AgentExecutionNotificationTracker? = null

    private data class PendingStartRequest(
        val incoming: AgentRuntimeWire.IncomingRunRequest,
        val replyTo: Messenger?,
    )

    private var windowManager: WindowManager? = null
    // 三态浮窗双层宿主（移植上游 7b09ffd9 AgentRuntimeOverlayHost 架构，适配 YuNke 宿主在 Service 内）：
    // capsuleView 为常驻全屏视觉舞台（尺寸恒定、收起态触摸穿透），touchProxyView 为零绘制隐形触控热区，
    // 仅覆盖收起态卡片局部（半隐时只剩贴边小条），窗口外触摸直通底层 App。
    private var capsuleView: ComposeView? = null
    private var stageParams: WindowManager.LayoutParams? = null
    private var touchProxyView: View? = null
    private var touchProxyParams: WindowManager.LayoutParams? = null
    private var capsuleBack: Pair<OnBackInvokedDispatcher, OnBackInvokedCallback>? = null
    private val dockStore by lazy { AgentOverlayDockStore(this) }
    private var hasUserCustomizedDock = false
    private var isCollapsingStage = false
    private var latestImeBottomPx = 0
    /** 三态开关（设置项 overlay_dock_enabled，默认开）：关则退回固定顶部胶囊，只点按展开、不拖拽不磁吸。 */
    private val dockEnabled = mutableStateOf(true)
    private val autoSideParkRunnable = Runnable { maybeAutoParkForVirtualDisplay() }
    private val spatialState by lazy {
        val loaded = dockStore.load()
        hasUserCustomizedDock = loaded.userCustomized
        AgentOverlaySpatialState(
            initialViewport = queryOverlayViewport(),
            initialAnchor = loaded.anchor,
        )
    }
    private val gestureEngine by lazy {
        AgentOverlayGestureEngine(
            context = this,
            spatialState = spatialState,
            isVirtualDisplayActive = { virtualDisplayState.value.active },
            shouldInterceptCollapsedTouch = {
                !capsuleExpanded.value && !isCollapsingStage && !capsuleYielded.value
            },
            dockEnabled = { dockEnabled.value },
            onInteractionStarted = ::cancelAutoSidePark,
            onTouchProxySyncRequired = ::syncOverlayWindowFlagsAndProxy,
            onExpandRequested = ::expandCapsule,
            onUserAnchorCommitted = { anchor ->
                hasUserCustomizedDock = true
                dockStore.saveUserAnchor(anchor)
                AgentHapticFeedback.perform(this, AgentHapticFeedback.Type.TAP)
            },
        )
    }
    // 氛围光窗口：全屏触摸穿透，承载边缘流光与破壁放大动画。
    private var glowView: ComposeView? = null
    private var glowParams: WindowManager.LayoutParams? = null
    // 结果卡保留：任务结束后仍需一张可关闭的汇总卡。
    private var resultCardView: ComposeView? = null
    private var resultCardParams: WindowManager.LayoutParams? = null
    /** 胶囊展开态。收起时只显示一行状态；展开后显示控制与装裱视窗。 */
    /**
     * 浮层存活看门狗。
     *
     * 胶囊是 TYPE_ACCESSIBILITY_OVERLAY 窗口，窗口生命周期绑定在创建它的无障碍服务上：
     * 无障碍一旦重绑（系统回收、我们自己的恢复流程、副屏创建引起的窗口重算），
     * 这些窗口会被系统直接销毁，而 capsuleView 引用还在 —— showOverlay 的
     * 「已存在就直接返回」会让胶囊永久消失，用户看到的就是「显示一会儿就没了」。
     * 这里定期检查窗口是否仍挂在窗口管理器上，掉了就整体重建。
     */
    private val overlayWatchdog = object : Runnable {
        override fun run() {
            if (destroyed) return
            val capsule = capsuleView
            val proxyDetached = touchProxyView != null && touchProxyView?.isAttachedToWindow != true
            if (capsule != null && (!capsule.isAttachedToWindow || proxyDetached) && overlaySession != null) {
                AndroidAgentLogger.info("Agent overlay capsule detached from window manager; recreating")
                removeAmbientWindows()
                showOverlay()
            }
            mainHandler.postDelayed(this, OVERLAY_WATCHDOG_INTERVAL_MS)
        }
    }

    private val capsuleExpanded = mutableStateOf(false)
    /** 补充输入模式下胶囊需要可获焦，尺寸与标志位随之切换。 */
    private val capsuleSupplementFocusable = mutableStateOf(false)
    /** 让路态：手势经过胶囊时窗口临时不吃触摸。 */
    private val capsuleYielded = mutableStateOf(false)
    /** 副屏实时快照，由 YunkeVirtualDisplayBridge 供给。 */
    private val virtualDisplayState = mutableStateOf(VirtualDisplaySnapshot.Inactive)
    /** 当前浮层会话是否为后台虚拟屏模式（用于全程关闭四边流光，仅保留前台物理屏四边流光）。 */
    private val overlayUsesBackgroundSurface = mutableStateOf(false)
    /** 当前是否存在关闭了运行通知的静默定时任务（用于抑制流体云上岛）。 */
    @Volatile private var activeSilentScheduledRuns = 0
    /** 快照订阅只挂一次，避免重复 collect。 */
    private var virtualDisplaySubscribed = false

    private val state = mutableStateOf(AgentOverlayState.Initial)
    // The compact orb does not display tool details or round counters.
    private val orbPhase = derivedStateOf { state.value.phase }
    private val collapsed = mutableStateOf(true)
    private var hasExecutedForegroundTool = false
    private val supplementsLock = Any()
    private val supplementsByRunId = linkedMapOf<String, RunSupplements>()
    @Volatile
    private var lastCompletedRunContext: CompletedRunContext? = null
    private val hideToken = Any()
    private val pendingHistorySnapshots = ConcurrentHashMap<String, AgentRuntimeHistoryTransfer.PreparedHistory>()
    private val pendingResultTranscripts =
        ConcurrentHashMap<String, AgentRuntimeTranscriptTransfer.PreparedTranscript>()

    private val pendingCompactionTransfers = ConcurrentHashMap<String, MutableList<AgentRuntimeTranscriptTransfer.PreparedTranscript>>()

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        lifecycleScope.launch {
            AgentChildTaskGroups.revision.collect { stopIfRuntimeIdle() }
        }
        // 三态开关来自设置 DataStore（overlay_dock_enabled，默认开），运行中切换即时生效于手势门控。
        lifecycleScope.launch {
            RuntimeConfigRepository.overlayDockEnabledFlow().collect { enabled ->
                dockEnabled.value = enabled
                // 关三态时若正停靠侧边/半隐，立即飞回顶部固定胶囊，避免卡在侧边无恢复入口。
                if (!enabled && capsuleView != null && !capsuleExpanded.value &&
                    spatialState.anchor !is OverlayAnchor.TopCenter && !gestureEngine.isDragging
                ) {
                    gestureEngine.animateFlightToAnchor(
                        targetAnchor = OverlayAnchor.TopCenter,
                        isWindowAttached = true,
                    )
                }
            }
        }
        // 任务进入暂停（如等待人工介入）时，若浮窗正贴边半隐，自动探出侧边微缩件提醒用户（上游同款）。
        lifecycleScope.launch {
            snapshotFlow { state.value.phase }.distinctUntilChanged().collect { phase ->
                if (phase != AgentOverlayPhase.PAUSED) return@collect
                val anchor = spatialState.anchor
                if (anchor is OverlayAnchor.EdgePeek && capsuleView != null &&
                    dockEnabled.value && !gestureEngine.isDragging
                ) {
                    gestureEngine.animateFlightToAnchor(
                        targetAnchor = OverlayAnchor.SideMini(anchor.edge, anchor.verticalFraction),
                        isWindowAttached = true,
                    )
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 屏幕旋转/尺寸变化后重算视口与锚点，并把全屏舞台尺寸对齐新屏幕。
        val wm = windowManager ?: return
        if (capsuleView == null && resultCardView == null) return
        refreshViewportAndRelayout(animateShift = false)
        val stage = capsuleView
        val lp = stageParams
        if (stage != null && lp != null) {
            val vp = spatialState.viewport
            if (lp.width != vp.widthPx || lp.height != vp.heightPx) {
                lp.width = vp.widthPx
                lp.height = vp.heightPx
                runCatching { wm.updateViewLayout(stage, lp) }
            }
        }
    }

    override fun onBind(intent: Intent): IBinder? {
        if (intent.action != AgentRuntimeWire.ACTION_BIND) return null
        return serviceMessenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_KEEP_ALIVE || (sessions.isEmpty() && !AgentChildTaskGroups.hasAnyActive())) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (sessions.anyNonTerminal()) {
            AndroidAgentLogger.debug {
                "Agent runtime client unbound while run is active; detached run continues"
            }
        }
        return false
    }

    override fun onDestroy() {
        // Losing the presentation/service is not consent to stop children. Keep their snapshots
        // and pending choices; a replacement service must not receive a deferred global stop.
        destroyed = true
        resultWorker.close()
        val retiring = sessions.snapshot()
        retiring.forEach { it.signalStop() }
        // 前台操作权是进程级的：本服务会话遗留的持有会让本地 MCP 服务的屏幕操作一直被拒；
        // 只释放本服务会话的持有，外部 MCP 会话（mcp-external-*）的操作权不受影响。
        retiring.forEach { ForegroundExclusiveGate.release(it.runId) }
        // Service destruction also runs on Main. Drain accepted stop work independently of
        // the lifecycle; neither child coordination nor resource cancellation may block Main.
        stopWorker.close(retiring.map { session ->
            {
                session.controller.cancel()
                try {
                    AgentChildRunControl.terminate(session, AgentChildControlPolicy.Reason.USER_CANCEL)
                } finally {
                    session.cancel("Agent Runtime 服务已停止")
                }
                Unit
            }
        })
        failPendingStarts("Agent Runtime 服务已停止")
        overlaySession = null
        mainHandler.removeCallbacksAndMessages(null)
        cancelAutoSidePark()
        gestureEngine.destroy()
        unregisterCapsuleBack()
        resultCardView?.let { view -> runCatching { windowManager?.removeView(view) } }
        touchProxyView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleView?.let { view -> runCatching { windowManager?.removeView(view) } }
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        resultCardView = null
        capsuleView = null
        touchProxyView = null
        glowView = null
        resultCardParams = null
        stageParams = null
        touchProxyParams = null
        glowParams = null
        mainHandler.removeCallbacks(overlayWatchdog)
        AgentExecutionService.setVirtualDisplayActive(false)
        YunkeVirtualDisplayBridge.setOverlayVisible(false)
        YunkeVirtualDisplayBridge.stop()
        windowManager = null
        pendingResultTranscripts.values.forEach { prepared -> runCatching { prepared.close() } }
        pendingResultTranscripts.clear()
        pendingHistorySnapshots.values.forEach { it.close() }
        pendingHistorySnapshots.clear()
        pendingCompactionTransfers.values.forEach { transfers -> synchronized(transfers) { transfers.forEach { it.close() } } }
        pendingCompactionTransfers.clear()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private inner class IncomingHandler : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (!isMessageSenderAllowed(msg)) {
                if (msg.what == AgentRuntimeWire.MSG_START_RUN) {
                    AgentRuntimeWire.closeImageDescriptors(msg.data)
                }
                return
            }
            when (msg.what) {
                AgentRuntimeWire.MSG_START_RUN -> {
                    val data = msg.data
                    if (data == null) {
                        finishWithFailure("Agent Runtime 请求缺少消息体", msg.replyTo)
                        return
                    }
                    val incoming = runCatching {
                        AgentRuntimeWire.incomingRunRequestFromBundle(data)
                    }.getOrElse { throwable ->
                        AndroidAgentLogger.warnThrottled("runtime_invalid_start_request") {
                            "Agent runtime rejected invalid start request: type=${throwable.safeLogType()}"
                        }
                        finishWithFailure("Agent Runtime 请求格式无效", msg.replyTo)
                        return
                    }
                    val request = incoming.request
                    if (request.runId.isBlank() || (request.prompt.isBlank() && incoming.images.isEmpty())) {
                        incoming.close()
                        finishWithFailure("Agent Runtime 请求缺少 runId 或用户输入", msg.replyTo)
                        return
                    }
                    ingestRunRequest(incoming, msg.replyTo)
                }

                AgentRuntimeWire.MSG_CANCEL -> {
                    val runId = msg.data?.let(AgentRuntimeWire::runIdFromBundle).orEmpty()
                    if (runId.isNotBlank()) cancelRun(runId)
                }

                AgentRuntimeWire.MSG_CANCEL_CONVERSATION -> {
                    val conversationId = msg.data?.getString("conversation_id").orEmpty()
                    if (conversationId.isNotBlank() && conversationId.length <= 1024) {
                        cancelConversation(conversationId)
                    }
                }

                AgentRuntimeWire.MSG_STOP_MAIN_RUN -> {
                    val data = msg.data ?: return
                    val runId = AgentRuntimeWire.runIdFromBundle(data)
                    val reason = if (data.getString("child_stop_reason") == AgentChildControlPolicy.Reason.SETTINGS_CHANGED.name) {
                        AgentChildControlPolicy.Reason.SETTINGS_CHANGED
                    } else AgentChildControlPolicy.Reason.USER_STOP
                    if (runId.isNotBlank()) stopMainRun(runId, reason)
                }

                AgentRuntimeWire.MSG_ACK_RESULT -> {
                    val runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return)
                    resultWorker.submit {
                        AgentRuntimeResultStore.remove(applicationContext, runId)
                        releaseResultTranscript(runId)
                    }
                }

                AgentRuntimeWire.MSG_DRAIN_RESULTS -> {
                    sendDrainedResults(msg.replyTo)
                }

                AgentRuntimeWire.MSG_QUERY_ACTIVE_RUN -> {
                    sendActiveRun(msg.replyTo)
                }

                AgentRuntimeWire.MSG_ATTACH_RUN -> {
                    attachRun(
                        runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return),
                        replyTo = msg.replyTo,
                    )
                }

                AgentRuntimeWire.MSG_QUERY_HISTORY -> {
                    val data = msg.data ?: return
                    val reply = msg.replyTo ?: return
                    val runId = AgentRuntimeWire.runIdFromBundle(data)
                    val snapshotId = data.getString("history_snapshot_id").orEmpty()
                    val conversationId = data.getString("conversation_id").orEmpty()
                    val queryId = data.getString("history_query_id").orEmpty()
                    val capturedSession = sessions.get(runId)
                    thread(name = "eta-history-query") {
                        val response = AgentRuntimeWire.ackBundle(runId).apply {
                            putString("history_snapshot_id", snapshotId)
                            putString("history_query_id", queryId)
                            putString("conversation_id", conversationId)
                            putBoolean("history_available", false)
                        }
                        var prepared: AgentRuntimeHistoryTransfer.PreparedHistory? = null
                        try {
                            require(runId.isNotBlank() && runId.length <= 1024 &&
                                snapshotId.length <= 128 && conversationId.isNotBlank() && conversationId.length <= 1024 &&
                                queryId.matches(Regex("[0-9a-f-]{36}")))
                            // A UUID does not confer ownership: check the captured run's UI handoff.
                            val owner = synchronized(supplementsLock) { supplementsByRunId[runId]?.conversationId }
                            val snapshot = capturedSession?.takeIf { sessions.contains(it) && owner == conversationId }
                                ?.historySnapshot(snapshotId)
                            if (snapshot != null) {
                                prepared = AgentRuntimeHistoryTransfer.prepareSnapshot(this@AgentRuntimeService, snapshot.history)
                                response.putInt("snapshot_round", snapshot.round)
                                response.putParcelable(AgentRuntimeWire.KEY_HISTORY_FD, requireNotNull(prepared).descriptor)
                                response.putBoolean("history_available", true)
                            }
                            if (prepared != null) {
                                val transfer = requireNotNull(prepared)
                                check(pendingHistorySnapshots.putIfAbsent(queryId, transfer) == null)
                                // Keep the same-process descriptor alive until the receiver consumes it.
                                // A lost/late client is cleaned without affecting the running session.
                                mainHandler.postDelayed({
                                    if (pendingHistorySnapshots.remove(queryId, transfer)) transfer.close()
                                }, 60_000L)
                            }
                            reply.send(Message.obtain(null, AgentRuntimeWire.MSG_QUERY_HISTORY_RESPONSE).apply { this.data = response })
                            prepared = null // Pending transfer now owns it; release/timeout closes it.
                        } catch (failure: Exception) {
                            response.remove(AgentRuntimeWire.KEY_HISTORY_FD)
                            response.putBoolean("history_available", false)
                            runCatching { reply.send(Message.obtain(null, AgentRuntimeWire.MSG_QUERY_HISTORY_RESPONSE).apply { this.data = response }) }
                        } finally {
                            prepared?.let { transfer ->
                                pendingHistorySnapshots.remove(queryId, transfer)
                                transfer.close()
                            }
                        }
                    }
                }

                AgentRuntimeWire.MSG_RELEASE_HISTORY -> {
                    msg.data?.getString("history_query_id")?.let { pendingHistorySnapshots.remove(it)?.close() }
                }

                AgentRuntimeWire.MSG_QUERY_QUESTION -> {
                    val data = msg.data ?: return
                    val reply = msg.replyTo ?: return
                    thread(name = "eta-question-query") {
                        val snapshot = runCatching {
                            val conversationId = data.getString("conversation_id").orEmpty()
                            val runId = AgentRuntimeWire.runIdFromBundle(data)
                            val questionId = data.getString("question_id").orEmpty()
                            val toolCallId = data.getString("tool_call_id").orEmpty()
                            require(listOf(conversationId, runId, questionId, toolCallId).all { it.isNotBlank() && it.length <= 1024 })
                            AgentQuestionAuthority.query(sessions, questionLedger,
                                conversationId, runId, questionId, toolCallId)
                        }.getOrNull()
                        runCatching { reply.send(Message.obtain(null, AgentRuntimeWire.MSG_QUERY_QUESTION_RESPONSE).apply {
                            this.data = AgentRuntimeWire.questionSnapshotBundle(data, snapshot)
                        }) }
                    }
                }

                AgentRuntimeWire.MSG_QUESTION_ANSWER -> {
                    val data = msg.data ?: return
                    val reply = msg.replyTo ?: return
                    // Decoding is bounded; answer validation and event callbacks do not run on Main.
                    val questionId = data.getString("question_id").orEmpty().take(1024)
                    thread(name = "eta-question-answer") {
                        val receipt = runCatching {
                            val submission = AgentRuntimeWire.questionAnswerFromBundle(data)
                            sessions.get(submission.runId)?.submitQuestionAnswer(submission)
                                ?: AgentQuestionReceipt(false, "QUESTION_RUN_NOT_ACTIVE", "该任务已停止或结束")
                        }.getOrElse {
                            AgentQuestionReceipt(false, "QUESTION_INVALID_ANSWER", "回答格式无效")
                        }
                        runCatching {
                            reply.send(Message.obtain(null, AgentRuntimeWire.MSG_QUESTION_ANSWER_RESPONSE).apply {
                                this.data = AgentRuntimeWire.questionReceiptBundle(questionId, receipt)
                            })
                        }
                    }
                }

                AgentRuntimeWire.MSG_STEER_RUN -> {
                    val data = msg.data ?: return
                    requestSupplementForRun(
                        runId = AgentRuntimeWire.runIdFromBundle(data),
                        text = AgentRuntimeWire.steerTextFromBundle(data),
                        requestId = data.getString("request_id").orEmpty(),
                        imagesJson = data.getString("images_json") ?: "[]",
                    )
                }

                AgentRuntimeWire.MSG_PAUSE_RUN -> {
                    val runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return)
                    requestPause(runId)
                }

                AgentRuntimeWire.MSG_RESUME_RUN -> {
                    val runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return)
                    requestResume(runId)
                }

                AgentRuntimeWire.MSG_COMPACT_RUN -> {
                    val data = msg.data ?: return
                    val accepted = requestCompactRun(
                        runId = AgentRuntimeWire.runIdFromBundle(data),
                        keepRecent = AgentRuntimeWire.compactKeepRecentFromBundle(data),
                        compressModelConfig = AgentRuntimeWire.compactModelConfigFromBundle(data),
                        childTaskId = AgentRuntimeWire.compactChildTaskFromBundle(data),
                    )
                    msg.replyTo?.let { reply -> runCatching {
                        reply.send(Message.obtain(null, AgentRuntimeWire.MSG_COMPACT_RUN).apply {
                            this.data = android.os.Bundle().apply { putBoolean("compact_accepted", accepted) }
                        })
                    } }
                }
            }
        }
    }

    private fun ingestRunRequest(
        incoming: AgentRuntimeWire.IncomingRunRequest,
        replyTo: Messenger?,
    ) {
        val runId = incoming.request.runId
        pendingStartRequests.remove(runId)?.let { previous ->
            failPendingStart(previous, "已被同一任务的新请求替换")
        }
        val pending = PendingStartRequest(incoming, replyTo)
        pendingStartRequests[runId] = pending
        thread(name = "agent-runtime-image-ingest") {
            val prepared = runCatching {
                val request = AgentRuntimeImageTransfer.materialize(incoming)
                if (!AgentRuntimeRequestConfigResolver.requiresRuntimeConfig(request)) {
                    request
                } else {
                    val runtimeConfig = runBlocking {
                        RuntimeConfigRepository.currentRuntimeConfig()
                    } ?: throw RuntimeConfigUnavailableException()
                    AgentRuntimeRequestConfigResolver.applyRuntimeConfig(request, runtimeConfig)
                }
            }
            mainHandler.post {
                if (pendingStartRequests[runId] !== pending) return@post
                pendingStartRequests.remove(runId)
                sendRequestIngestedTo(replyTo, incoming.request.runId)
                prepared.fold(
                    onSuccess = { request ->
                        val permissions = AgentRuntimePolicy.permissions(
                            Prefs.localAgentPreferences()
                        )
                        startRun(
                            request.copy(
                                config = AgentRuntimePolicy.constrain(request.config, permissions),
                            ),
                            replyTo,
                        )
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("runtime_request_prepare_failed") {
                            "Agent runtime request preparation failed: type=${throwable.safeLogType()}"
                        }
                        finishWithFailure(
                            when (throwable) {
                                is AgentRuntimeImageTransfer.ImageTransferException ->
                                    throwable.message ?: "Agent Runtime 无法读取图片"
                                is RuntimeConfigUnavailableException ->
                                    "请先在 YUNKe 中配置可用的模型"
                                else -> "Agent Runtime 无法准备请求"
                            },
                            replyTo,
                        )
                    },
                )
            }
        }
    }

    private fun startRun(
        request: AgentRuntimeWire.RunRequest,
        replyTo: Messenger? = null,
    ) {
        sessions.get(request.runId)?.let { previous ->
            previous.signalStop()
            stopWorker.submit(previous) {
                previous.controller.cancel()
                try { AgentChildRunControl.terminate(previous, AgentChildControlPolicy.Reason.SETTINGS_CHANGED) }
                finally { previous.cancel("已被同一任务的新请求替换") }
            }
        }
        val session = AgentRuntimeSession(
            runId = request.runId,
            questionLedger = questionLedger,
            terminalWork = { action ->
                if (Looper.myLooper() == Looper.getMainLooper()) thread(name = "eta-question-seal", block = action)
                else action()
                Unit
            },
            eventSink = { event -> sendEventTo(replyTo, event, request.runId) },
            resultSink = { result -> sendResultTo(replyTo, result) },
        )
        // Root 入口保留原有绑定服务生命周期；新增 FGS 不能成为厂商后台入口的新前置权限。
        val allowBoundFallback = RootAccess.isGranted
        val executionSource = if (request.handoff?.source == AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE) {
            AgentNotificationTrampolineActivity.SOURCE_OVERLAY
        } else {
            AgentNotificationTrampolineActivity.SOURCE_MAIN
        }
        val silentScheduled = isSilentScheduledRun(request)
        if (silentScheduled) {
            activeSilentScheduledRuns++
            syncNotificationSuppression()
        }
        val activeConversationKey = when (request.handoff?.source) {
            AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE ->
                AgentUiHandoffPayload.from(request.handoff.payload).conversationId
            else ->
                request.handoff?.payload?.let(AgentExternalArchivePayload::from)?.conversationKey
        }
        AgentExecutionService.setConversationKey(activeConversationKey)
        val runLease = AgentRuntimeRunLease.create(request.runId)
        val executionHeld = AgentExecutionService.acquire(
            this, runLease.id, allowBoundFallback = allowBoundFallback,
        ) {
            session.signalStop()
            stopWorker.submit(session) {
                session.controller.cancel()
                session.cancel("已停止")
            }
        }
        if (!executionHeld && (!allowBoundFallback || AgentExecutionService.backupMaintenance)) {
            if (silentScheduled) {
                activeSilentScheduledRuns = (activeSilentScheduledRuns - 1).coerceAtLeast(0)
                syncNotificationSuppression()
            }
            session.complete(AgentRuntimeWire.RunResult(
                runId = request.runId, ok = false, content = "",
                error = "无法启动后台执行服务，请返回 YUNKe 后重试",
            )) {}
            return
        }
        AgentChildRunControl.begin(session)
        sessions.put(session)
        if (overlayRunId == request.runId) {
            // ASK 选前台后才会用悬浮窗，先按前台保留入口；选后台时后续事件不会再显示。
            if (AgentOverlayVisibilityPolicy.mayUseOverlay(session.overlaySurfaceMode)) {
                overlaySession = session
            } else {
                // Only retire the replaced run's windows, never another foreground run's.
                dismissAndStop()
            }
        }
        if (lastCompletedRunContext?.request?.runId == request.runId) {
            lastCompletedRunContext = null
        }
        runCatching {
            startService(Intent(this, AgentRuntimeService::class.java).setAction(ACTION_KEEP_ALIVE))
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_keep_alive_start_failed") {
                "Agent runtime keep-alive start failed: type=${throwable.safeLogType()}"
            }
        }
        if (AgentOverlayVisibilityPolicy.mayUseOverlay(session.overlaySurfaceMode)) {
            mainHandler.removeCallbacksAndMessages(hideToken)
            state.value = AgentOverlayState.Initial
            collapsed.value = true
            if (overlayRunId == null || overlaySession === session) {
                hasExecutedForegroundTool = false
            }
        }
        synchronized(supplementsLock) {
            val extras = RunSupplements(conversationId = request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.payload?.let { AgentUiHandoffPayload.from(it).conversationId }.orEmpty())
            if (request.handoff?.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
                val payload = AgentUiHandoffPayload.from(request.handoff.payload)
                extras.items += payload.supplements
                extras.nextIndex = (
                    listOfNotNull(payload.promptSupplement?.index) +
                        payload.supplements.map { it.index }
                    ).maxOrNull()?.plus(1) ?: 1
            }
            supplementsByRunId[request.runId] = extras
        }

        val notificationTracker = if (silentScheduled) {
            null
        } else {
            AgentExecutionNotificationTracker(
                context = this,
                handler = mainHandler,
                taskTitle = request.prompt,
                onStateChanged = { executionState ->
                    AgentExecutionService.updateExecutionState(executionState)
                },
            )
        }
        executionNotificationTracker = notificationTracker
        try {
            thread(name = "agent-runtime") {
                try {
                    executeRun(session, request)
                } finally {
                    if (silentScheduled) {
                        activeSilentScheduledRuns = (activeSilentScheduledRuns - 1).coerceAtLeast(0)
                        syncNotificationSuppression()
                    }
                    notificationTracker?.reset()
                    if (notificationTracker != null && executionNotificationTracker === notificationTracker) {
                        executionNotificationTracker = null
                    }
                    if (notificationTracker != null) {
                        AgentExecutionService.resetExecutionState()
                    }
                    AgentChildRunControl.finish(session)
                    AgentExecutionService.release(runLease.id)
                }
            }
        } catch (failure: Throwable) {
            if (silentScheduled) {
                activeSilentScheduledRuns = (activeSilentScheduledRuns - 1).coerceAtLeast(0)
                syncNotificationSuppression()
            }
            AgentChildRunControl.finish(session)
            AgentExecutionService.release(runLease.id)
            val result = AgentRuntimeWire.RunResult(
                runId = request.runId, ok = false, content = "", error = "Agent Runtime 无法启动执行线程",
            )
            AndroidAgentLogger.error("Agent runtime thread start failed: type=${failure.safeLogType()}")
            runCatching { persistCompletedRun(request, result) }
            session.complete(result) {}
            postTerminalOverlay(session, result, null)
        }
    }

    private fun executeRun(
        session: AgentRuntimeSession,
        request: AgentRuntimeWire.RunRequest,
    ) {
        val outcome = AgentRuntimeRunExecutor(
            context = this,
            currentPermissions = ::currentRuntimePermissions,
            snapshotRequest = { it.withActiveSupplements() },
            onAcceptedEvent = { event, entrySurfaceGuard ->
                handleAcceptedRunEvent(session, event, entrySurfaceGuard)
            },
            onSelfAppOverlayChanged = {
                mainHandler.post {
                    if (sessions.contains(session) && overlaySession === session &&
                        !AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)
                    ) {
                        dismissAndStop()
                    }
                }
            },
            persistArtifacts = ::persistRunArtifacts,
        ).execute(session, request)
        if (!outcome.shouldUpdateHost) return
        postTerminalOverlay(
            session = session,
            result = outcome.result,
            entrySurfaceGuard = outcome.entrySurfaceGuard,
            completedContext = outcome.response?.let { completedResponse ->
                outcome.completedRequest?.let { completedRequest ->
                    CompletedRunContext(
                        request = completedRequest,
                        response = completedResponse,
                    )
                }
            },
        )
    }

    private fun handleAcceptedRunEvent(
        session: AgentRuntimeSession,
        event: AgentEvent,
        entrySurfaceGuard: EntrySurfaceGuard?,
    ) {
        if (!sessions.contains(session)) return
        if (!AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)) return
        val revealsForegroundOperation =
            AgentOverlayVisibilityPolicy.shouldRevealFor(event, session.overlaySurfaceMode)
        val requiresEntrySurfaceDismissal =
            AgentOverlayVisibilityPolicy.shouldDismissEntrySurfaceFor(event, session.overlaySurfaceMode)
        val entrySurfaceReady = if (requiresEntrySurfaceDismissal && entrySurfaceGuard != null) {
            runCatching { entrySurfaceGuard.dismissOnce() }.getOrDefault(false)
        } else {
            true
        }
        mainHandler.post {
            if (!sessions.contains(session) ||
                !AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)
            ) return@post
            if (!session.acceptsOverlayEvents) return@post
            executionNotificationTracker?.onEvent(event)
            runCatching {
                val ownsOverlay = claimOverlay(session, revealsForegroundOperation && entrySurfaceReady)
                if (ownsOverlay) {
                    if (AgentOverlayVisibilityPolicy.shouldRecordForegroundExecution(
                            event, entrySurfaceReady, session.overlaySurfaceMode,
                        )) {
                        hasExecutedForegroundTool = true
                    }
                    state.value = state.value.applyControlledEvent(event, session.controller.isPaused)
                }
                if (revealsForegroundOperation && entrySurfaceReady && ownsOverlay) {
                    if (capsuleView == null) {
                        AgentHapticFeedback.perform(
                            this,
                            AgentHapticFeedback.Type.RUN_STARTED,
                        )
                    }
                    ensureOverlayVisible()
                }
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_overlay_event_failed") {
                    "Agent runtime overlay event failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun persistRunArtifacts(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult,
        events: List<AgentEvent>
    ) {
        // outbox 是终态与在途 checkpoint 之间的提交点；失败时保留 checkpoint 供下次恢复。
        persistCompletedRun(request, result)
        runCatching { persistArchivedRun(request, result, events) }
            .onFailure { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime archive persistence failed: type=${throwable.safeLogType()}"
                )
            }
        if (request.handoff?.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE &&
            ConversationCompletionNotice.confirmed(result)
        ) {
            runCatching {
                val conversationId = AgentUiHandoffPayload.from(request.handoff.payload).conversationId
                val metadata = kotlinx.coroutines.runBlocking {
                    io.github.mangi.eta.data.db.EtaDatabase.get(applicationContext)
                        .conversationDao().conversationMetadata(conversationId)
                }
                metadata?.let {
                    ConversationCompletionNotice.show(applicationContext, result.runId, it.title, result)
                }
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_completion_notice_failed") {
                    "Conversation completion notice failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun postTerminalOverlay(
        session: AgentRuntimeSession,
        result: AgentRuntimeWire.RunResult,
        entrySurfaceGuard: EntrySurfaceGuard?,
        completedContext: CompletedRunContext? = null,
    ) {
        mainHandler.post {
            // Removal is identity-based: a late callback cannot consume a replacement
            // session's supplements or reveal its windows just because run IDs match.
            if (!sessions.remove(session)) return@post
            synchronized(supplementsLock) { supplementsByRunId.remove(session.runId) }
            if (
                !AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode) ||
                overlaySession !== session
            ) {
                if (sessions.isEmpty() && pendingStartRequests.isEmpty() && !AgentChildTaskGroups.hasAnyActive() &&
                    capsuleView == null && resultCardView == null
                ) {
                    stopSelf()
                }
                return@post
            }
            lastCompletedRunContext = completedContext
            runCatching {
                if (result.ok) {
                    enterFinalState(
                        state.value.copy(
                            phase = AgentOverlayPhase.FINISHED,
                            status = AgentOverlayStatus.ResultReady,
                            detailText = result.content.trim().ifBlank { state.value.detailText },
                        ),
                        keepVisible = entrySurfaceGuard?.wasTriggered == true,
                        session = session,
                    )
                } else {
                    enterFinalState(
                        AgentOverlayState(
                            phase = AgentOverlayPhase.FAILED,
                            status = if (result.error == "已停止") {
                                AgentOverlayStatus.Stopped
                            } else {
                                AgentOverlayStatus.RunFailed
                            },
                            detailText = result.error.orEmpty(),
                        ),
                        keepVisible = entrySurfaceGuard?.wasTriggered == true,
                        session = session,
                    )
                }
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_terminal_overlay_failed") {
                    "Agent runtime terminal overlay failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun sendEventTo(target: Messenger?, event: AgentEvent, runId: String) {
        if (target == null) return
        var prepared: AgentRuntimeTranscriptTransfer.PreparedTranscript? = null
        try {
            if (event is AgentEvent.ContextCompacted && event.applied && event.history.isNotEmpty()) {
                prepared = AgentRuntimeTranscriptTransfer.prepare(this, event.history)
            }
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_EVENT)
            msg.data = AgentRuntimeWire.eventToBundle(event, prepared?.descriptor).apply {
                if (event is AgentEvent.AssistantBlockDelta) {
                    putLong(StreamDeliveryTiming.KEY, android.os.SystemClock.elapsedRealtimeNanos())
                }
            }
            target.send(msg)
            prepared?.let { transfer ->
                val pending = pendingCompactionTransfers.computeIfAbsent(runId) { mutableListOf() }
                synchronized(pending) { pending += transfer }
            }
        } catch (failure: Exception) {
            prepared?.close()
            AndroidAgentLogger.warnThrottled("runtime_event_delivery_failed") {
                "Agent runtime event delivery failed: type=${failure.safeLogType()}"
            }
        }
    }

    private fun sendResultTo(
        target: Messenger?,
        result: AgentRuntimeWire.RunResult,
    ) {
        if (target == null) return
        val prepared = runCatching {
            AgentRuntimeTranscriptTransfer.prepare(this, result.transcript)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_result_transcript_prepare_failed") {
                "Agent runtime result transcript prepare failed: type=${throwable.safeLogType()}"
            }
        }.getOrNull()
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_RESULT)
            msg.data = AgentRuntimeWire.toBundle(result, prepared?.descriptor)
            target.send(msg)
            if (prepared != null) {
                val key = result.runId.ifBlank { "anonymous-${System.nanoTime()}" }
                pendingResultTranscripts.put(key, prepared)?.close()
            }
        }.onFailure { throwable ->
            prepared?.close()
            AndroidAgentLogger.warnThrottled("runtime_result_delivery_failed") {
                "Agent runtime result delivery failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun releaseResultTranscript(runId: String) {
        if (runId.isBlank()) return
        pendingResultTranscripts.remove(runId)?.close()
        pendingCompactionTransfers.remove(runId)?.let { transfers -> synchronized(transfers) { transfers.forEach { it.close() } } }
    }

    private fun sendRequestIngestedTo(
        target: Messenger?,
        runId: String,
    ) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_REQUEST_INGESTED)
            msg.data = AgentRuntimeWire.ackBundle(runId)
            target?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_ingest_ack_failed") {
                "Agent runtime ingest acknowledgement failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun sendDrainedResults(replyTo: Messenger?) {
        if (replyTo == null) return
        resultWorker.submit {
            if (destroyed) return@submit
            val results = AgentRuntimeResultStore.list(applicationContext)
            if (destroyed) return@submit
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_DRAIN_RESULTS_RESPONSE)
            msg.data = AgentRuntimeWire.completedRunsToBundle(results)
            replyTo.send(msg)
        }
    }

    private fun sendActiveRun(replyTo: Messenger?) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_QUERY_ACTIVE_RUN_RESPONSE)
            msg.data = AgentRuntimeWire.activeRunsBundle(sessions.activeRunIds())
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_active_run_delivery_failed") {
                "Agent runtime active run delivery failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun attachRun(runId: String, replyTo: Messenger?, attached: Boolean = false) {
        val session = sessions.get(runId)
        val attachedToSession = replyTo != null &&
            runId.isNotBlank() &&
            session != null &&
            session.attach(
                eventSink = { event -> sendEventTo(replyTo, event, runId) },
                resultSink = { result -> sendResultTo(replyTo, result) },
                onReplayComplete = { sendAttachRunResponse(runId, replyTo, attached = true) },
            )
        if (!attachedToSession) sendAttachRunResponse(runId, replyTo, attached = false)
    }

    private fun sendAttachRunResponse(runId: String, replyTo: Messenger?, attached: Boolean) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_ATTACH_RUN_RESPONSE)
            msg.data = AgentRuntimeWire.attachRunResponseBundle(runId, attached)
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_attach_run_delivery_failed") {
                "Agent runtime attach response failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun persistCompletedRun(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult
    ) {
        val handoff = request.handoff ?: return
        AgentRuntimeResultStore.add(
            this,
            AgentRuntimeWire.CompletedRun(
                handoff = handoff,
                result = result,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private fun persistArchivedRun(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult,
        events: List<AgentEvent>
    ) {
        val handoff = request.handoff ?: return
        AgentExternalArchivePayload.from(handoff.payload) ?: return
        val userImagePreviews = if (
            handoff.source == AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE ||
            handoff.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE
        ) {
            request.images
                .asSequence()
                .take(MAX_ARCHIVED_USER_IMAGE_PREVIEWS)
                .mapNotNull { image ->
                    AgentImageCodec.previewFromReference(this, image)?.reference
                }
                .toList()
        } else {
            emptyList()
        }
        AgentRunArchiveStore.add(
            this,
            AgentRunArchiveStore.ArchivedRun(
                handoff = handoff,
                events = events,
                result = result,
                createdAt = System.currentTimeMillis(),
                userImagePreviews = userImagePreviews,
            )
        )
    }

    private fun finishWithFailure(
        message: String,
        replyTo: Messenger? = null,
    ) {
        sendResultTo(
            replyTo,
            AgentRuntimeWire.RunResult(runId = "", ok = false, content = "", error = message),
        )
        // Preparation failures have no session/overlay ownership. They must not
        // reuse another run's foreground-execution flag or terminal windows.
        if (sessions.isEmpty() && pendingStartRequests.isEmpty() && !AgentChildTaskGroups.hasAnyActive() &&
            capsuleView == null && resultCardView == null
        ) {
            stopSelf()
        }
    }

    private fun requestStop() {
        val runId = overlayRunId ?: sessions.activeRunIds().lastOrNull()
        if (runId == null) {
            dismissAndStop()
            return
        }
        stopMainRun(runId)
    }

    private fun stopMainRun(
        runId: String,
        reason: AgentChildControlPolicy.Reason = AgentChildControlPolicy.Reason.USER_STOP,
    ) {
        if (runId.isBlank()) return
        pendingStartRequests.remove(runId)?.let { pending -> failPendingStart(pending, "已停止") }
        val session = sessions.get(runId) ?: return
        // Capture this exact session before leaving Main; a delayed stop must never re-resolve
        // runId and cancel a replacement. Blocking cancellation used to starve UI watchdogs.
        session.signalStop()
        stopWorker.submit(session) {
            if (!session.isTerminal) {
                // Publish the child-choice decision before requestStop cancels the controller;
                // otherwise the cancellation gate can make the continue/pause prompt disappear.
                try {
                    AgentChildRunControl.terminate(session, reason)
                } finally {
                    val accepted = session.requestStop()
                    if (accepted) mainHandler.post {
                        if (!destroyed && overlaySession === session && session.terminalResult == null) {
                            state.value = state.value.copy(status = AgentOverlayStatus.Stopping)
                        }
                    }
                }
            }
        }
    }

    private fun cancelConversation(conversationId: String) {
        val pendingIds = pendingStartRequests.filterValues { pending ->
            pending.incoming.request.handoff
                ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
                ?.payload
                ?.let { AgentUiHandoffPayload.from(it).conversationId } == conversationId
        }.keys.toList()
        pendingIds.forEach { runId ->
            pendingStartRequests.remove(runId)?.let { pending -> failPendingStart(pending, "已停止") }
        }
        val runIds = synchronized(supplementsLock) {
            supplementsByRunId.filterValues { it.conversationId == conversationId }.keys.toList()
        }
        runIds.forEach(::cancelRun)
    }

    private fun cancelRun(runId: String) {
        if (runId.isBlank()) return
        val targets = AgentChildTaskGroups.captureRunStopTargets(runId)
        // Explicit whole-task cancellation is not a terminal network failure or a second choice.
        stopMainRun(runId, AgentChildControlPolicy.Reason.USER_CANCEL)
        retireChildTargets(targets)
    }

    private fun retireChildTargets(targets: List<AgentChildTaskGroups.StopTarget>) {
        if (targets.isEmpty()) return
        childCleanup.execute {
            targets.forEach { captured ->
                runCatching { AgentChildTaskGroups.stop(captured) }.onFailure { failure ->
                    AndroidAgentLogger.error("Child task cleanup failed: type=${failure.safeLogType()}")
                }
            }
        }
    }

    private fun stopIfRuntimeIdle() {
        if (sessions.isEmpty() && pendingStartRequests.isEmpty() && !AgentChildTaskGroups.hasAnyActive() &&
            capsuleView == null && resultCardView == null) stopSelf()
    }

    private fun requestPause() {
        requestPause(overlayRunId.orEmpty())
    }

    private fun requestPause(runId: String) {
        if (runId.isBlank()) return
        val session = sessions.get(runId)?.takeUnless { it.isTerminal || it.controller.isCancelled } ?: return
        AgentChildRunControl.pause(session)
        if (overlaySession === session) {
            state.value = state.value.copy(
                phase = AgentOverlayPhase.PAUSED,
                status = AgentOverlayStatus.Paused,
            )
        }
    }

    private fun requestResume() {
        requestResume(overlayRunId.orEmpty())
    }

    private fun requestCompactRun(
        runId: String,
        keepRecent: Int? = null,
        compressModelConfig: AgentModelClient.ModelConfig? = null,
        childTaskId: String? = null,
    ): Boolean {
        if (runId.isBlank()) return false
        return sessions.get(runId)?.requestCompact(keepRecent, compressModelConfig, childTaskId) ?: false
    }

    private fun requestResume(runId: String) {
        if (runId.isBlank()) return
        val session = sessions.get(runId)?.takeUnless { it.isTerminal || it.controller.isCancelled } ?: return
        AgentChildRunControl.resume(session)
        if (overlaySession === session) {
            state.value = state.value.copy(
                phase = AgentOverlayPhase.RUNNING,
                status = AgentOverlayStatus.Continuing,
            )
        }
    }

    private fun requestSupplementForRun(runId: String, text: String, requestId: String = "", imagesJson: String = "[]") {
        if (runId.isBlank() || sessions.get(runId) == null) return
        requestSupplement(text, runId, requestId, imagesJson)
    }

    private fun requestSupplement(text: String, runId: String? = overlayRunId, requestId: String = "", imagesJson: String = "[]") {
        val supplementText = text.trim()
        if (supplementText.isBlank()) return
        val targetRunId = runId.orEmpty()
        if (runCatching { io.github.mangi.eta.agent.model.AgentSupplementMedia.persistedImages(imagesJson) }.isFailure) return
        if (requestId.isNotBlank() && synchronized(supplementsLock) {
                supplementsByRunId[targetRunId]?.items?.any { it.requestId == requestId } == true
            }) return
        val targetSession = sessions.get(targetRunId)
        val updatesOverlay = targetSession?.let {
            overlaySession === it && AgentOverlayVisibilityPolicy.allowsOverlay(it.overlaySurfaceMode)
        } ?: (targetRunId == overlayRunId)
        if (updatesOverlay) setCapsuleInputMode(focusable = false)
        targetSession?.let { session ->
            val event = session.steer(supplementText, imagesJson) {
                recordSupplementEvent(targetRunId, supplementText, requestId, imagesJson)
            }
            if (event == null) {
                if (!session.isTerminal) {
                    if (updatesOverlay) {
                        state.value = state.value.copy(
                            status = AgentOverlayStatus.Finishing,
                        )
                    }
                    return
                }
            } else {
                AgentChildRunControl.resume(session)
                AndroidAgentLogger.info(
                    "Agent runtime supplement received: index=${event.index}, chars=${event.text.length}"
                )
                if (updatesOverlay) state.value = state.value.applyEvent(event)
                return
            }
        }

        val completed = lastCompletedRunContext ?: return
        if (targetRunId.isNotBlank() && completed.request.runId != targetRunId) return
        if (completed.request.handoff?.source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
            state.value = state.value.copy(status = AgentOverlayStatus.ContinuationUnavailable)
            return
        }
        val continuationRequest = AgentContinuationBuilder.build(
            request = completed.request,
            response = completed.response,
            supplement = supplementText,
            requestId = requestId,
            imagesJson = imagesJson,
        )
        startRun(continuationRequest)
    }

    private fun recordSupplementEvent(runId: String, text: String, requestId: String = "", imagesJson: String = "[]"): AgentEvent.UserSupplementReceived {
        val supplement = synchronized(supplementsLock) {
            val extras = supplementsByRunId.getOrPut(runId) { RunSupplements() }
            AgentUiHandoffPayload.Supplement(
                index = extras.nextIndex++,
                text = text,
                requestId = requestId,
                imagesJson = imagesJson,
                createdAt = System.currentTimeMillis(),
            ).also { extras.items += it }
        }
        return AgentEvent.UserSupplementReceived(
            index = supplement.index,
            text = supplement.text,
            requestId = supplement.requestId,
            imagesJson = supplement.imagesJson,
        )
    }

    private fun ensureOverlayVisible() {
        showOverlay()
    }

    private fun showOverlay() {
        val session = overlaySession ?: return
        if (!AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)) return
        if (capsuleView != null) {
            // 幂等：胶囊已存在时也要确保取帧开关是开的，
            // 否则「只隐藏不清引用」的路径会让画布永久停帧。
            YunkeVirtualDisplayBridge.setOverlayVisible(true)
            return
        }
        // TYPE_ACCESSIBILITY_OVERLAY 免 SYSTEM_ALERT_WINDOW 权限；仅回退态（无障碍未启用）才需检查
        if (AgentAccessibilityService.current() == null && !Settings.canDrawOverlays(this)) return
        val wm = overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val isBackgroundSurface = session.overlaySurfaceMode == AgentTaskSurfaceMode.BACKGROUND
        overlayUsesBackgroundSurface.value = isBackgroundSurface

        // ── 氛围光窗口：仅前台物理屏操控时挂载四边流光；虚拟屏无感后台模式全程不挂载、不闪彩光 ──
        if (!isBackgroundSurface) {
            val glow = createOverlayComposeView {
                AgentOverlayGlow(
                    state = state.value,
                    corners = screenCornerRadii(),
                    // 只传布尔量与「仅动画期非空」的快照：避免 glow 窗口跟着每一帧重组。
                    virtualDisplayActive = virtualDisplayState.value.active || overlayUsesBackgroundSurface.value,
                    materializeSnapshot = virtualDisplayState.value.takeIf { it.materializingToMain },
                )
            }
            val glowLp = glowLayoutParams()
            runCatching { wm.addView(glow, glowLp) }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_glow_add_view_failed") {
                    "Agent runtime glow addView failed: type=${throwable.safeLogType()}"
                }
            }
            glowView = glow
            glowParams = glowLp
        }

        // ── 三态浮窗：读开关与持久化停靠位置；关三态则固定顶部胶囊 ──
        val loaded = dockStore.load()
        hasUserCustomizedDock = loaded.userCustomized
        val initialVp = queryOverlayViewport()
        spatialState.viewport = initialVp
        spatialState.metrics = OverlayCardMetrics.fromDensity(initialVp.density)
        val startAnchor = if (!dockEnabled.value) {
            OverlayAnchor.TopCenter
        } else {
            when (val current = if (hasUserCustomizedDock) loaded.anchor else spatialState.anchor) {
                is OverlayAnchor.EdgePeek -> OverlayAnchor.SideMini(current.edge, current.verticalFraction)
                else -> current
            }
        }
        spatialState.snapToAnchor(startAnchor, virtualDisplayState.value.active)
        isCollapsingStage = false
        capsuleExpanded.value = false
        capsuleSupplementFocusable.value = false

        // ── 常驻全屏视觉舞台：尺寸恒定，收起态 FLAG_NOT_TOUCHABLE 全穿透，展开态才接收舞台交互 ──
        val capsule = createOverlayComposeView {
            val controlRunId = overlayRunId
            AgentOverlayCapsule(
                state = state.value,
                spatialState = spatialState,
                dockEnabled = dockEnabled.value,
                expanded = capsuleExpanded.value,
                yielded = capsuleYielded.value,
                onToggleExpanded = ::toggleCapsule,
                onCollapse = ::collapseCapsule,
                onTuckToEdge = ::tuckExpandedStageToEdge,
                onRestoreTopCapsule = ::restoreExpandedStageToTopCapsule,
                onCollapsedSettled = ::onCapsuleCollapsedSettled,
                onPause = { if (controlRunId != null) requestPause(controlRunId) },
                onResume = { requestResume() },
                onStop = { requestStop() },
                onSupplementModeChange = ::setCapsuleInputMode,
                onSupplement = { text -> requestSupplement(text, controlRunId) },
                virtualDisplay = virtualDisplayState.value,
                onTakeOverVirtualDisplay = {
                    YunkeVirtualDisplayBridge.setUserControlling(true)
                    if (controlRunId != null) requestPause(controlRunId)
                },
                onResumeVirtualDisplay = {
                    YunkeVirtualDisplayBridge.setUserControlling(false)
                    requestResume()
                },
                onFullscreenVirtualDisplay = ::requestFullscreenVirtualDisplay,
                onTapVirtualCanvas = { nx, ny, longPress ->
                    YunkeVirtualDisplayBridge.dispatchUserTapOnCanvas(nx, ny, longPress)
                },
                onSwipeVirtualCanvas = { sx, sy, ex, ey, durationMs ->
                    YunkeVirtualDisplayBridge.dispatchUserSwipeOnCanvas(sx, sy, ex, ey, durationMs)
                },
            )
        }
        installGlobalInsetsMonitor(capsule)
        val stageLp = capsuleStageLayoutParams()
        runCatching { wm.addView(capsule, stageLp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_capsule_add_view_failed") {
                "Agent runtime capsule stage addView failed: type=${throwable.safeLogType()}"
            }
            return
        }
        capsuleView = capsule
        stageParams = stageLp

        // ── 零绘制隐形触控热区代理：仅覆盖收起态卡片局部，半隐时只剩贴边小条 ──
        val proxy = createInvisibleTouchProxyView()
        gestureEngine.installOn(proxy)
        val proxyLp = touchProxyLayoutParams()
        val proxyAdded = runCatching { wm.addView(proxy, proxyLp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_touch_proxy_add_view_failed") {
                "Agent runtime touch proxy addView failed: type=${throwable.safeLogType()}"
            }
        }.isSuccess
        // 代理挂载失败时置空，避免 watchdog 见未 attach 每 1.5 秒整套重建闪烁。
        touchProxyView = if (proxyAdded) proxy else null
        touchProxyParams = if (proxyAdded) proxyLp else null
        if (proxyAdded) updateTouchProxyGestureExclusion(proxy)
        // 悬浮胶囊接管顶部视觉位后立即抑制系统流体云/灵动岛提升，避免顶部双胶囊冲突。
        syncNotificationSuppression()
        // 胶囊真正挂上就立刻开启取帧（放在末尾会被任何提前 return 漏掉）。
        YunkeVirtualDisplayBridge.setOverlayVisible(true)
        if (virtualDisplayState.value.active) scheduleAutoSideParkIfEligible()

        // 副屏快照驱动胶囊尺寸与画面。
        ensureVirtualDisplayBridge()
        // 窗口挂上后开始盯存活：无障碍重绑会静默销毁这些窗口。
        mainHandler.removeCallbacks(overlayWatchdog)
        mainHandler.postDelayed(overlayWatchdog, OVERLAY_WATCHDOG_INTERVAL_MS)
    }

    /**
     * 启动副屏快照桥并确保只有一个订阅者。
     *
     * 运行结束改显结果卡时胶囊会被移除，但副屏可能仍在运行；这里做成幂等，
     * 结果卡阶段或用户再次展开时都能拿到画面，不会出现「画布打开但空白」。
     */
    private fun ensureVirtualDisplayBridge() {
        YunkeVirtualDisplayBridge.start(this)
        if (virtualDisplaySubscribed) return
        virtualDisplaySubscribed = true
        lifecycleScope.launch {
            YunkeVirtualDisplayBridge.snapshots.collect { snapshot ->
                val previous = virtualDisplayState.value
                virtualDisplayState.value = snapshot
                // 把副屏活跃状态推给通知服务：通知在主线程构建，不能再自己去问
                // VirtualDisplaySession（那把锁会被截图工具长时间持有）。
                if (previous.active != snapshot.active) {
                    AgentExecutionService.setVirtualDisplayActive(snapshot.active)
                    if (snapshot.active) overlayUsesBackgroundSurface.value = true
                    syncNotificationSuppression()
                    onVirtualDisplayActiveChanged(snapshot.active)
                }
                // 副屏自然结束（用户点停止/超时释放）且已无在跑会话时，胶囊没有存在意义，收掉服务。
                if (!snapshot.active && previous.active && sessions.isEmpty() &&
                    resultCardView == null
                ) {
                    dismissAndStop()
                }
            }
        }
    }

    private fun toggleCapsule() {
        if (capsuleExpanded.value) collapseCapsule() else expandCapsule()
    }

    private fun expandCapsule() {
        if (capsuleExpanded.value) return
        cancelAutoSidePark()
        gestureEngine.cancelActiveMotion()
        isCollapsingStage = false
        val current = spatialState.anchor
        if (current is OverlayAnchor.EdgePeek) {
            val restored = OverlayAnchor.SideMini(current.edge, current.verticalFraction)
            spatialState.stageOriginAnchor = restored
            spatialState.snapToAnchor(restored, virtualDisplayState.value.active)
        } else {
            spatialState.stageOriginAnchor = current
            spatialState.snapToAnchor(current, virtualDisplayState.value.active)
        }
        // 展开即切到高清预览档，避免缩略帧铺满装裱视窗后发糊。
        YunkeVirtualDisplayBridge.setStageExpanded(virtualDisplayState.value.active)
        capsuleExpanded.value = true
        syncOverlayWindowFlagsAndProxy()
    }

    private fun collapseCapsule() {
        if (!capsuleExpanded.value) return
        isCollapsingStage = true
        if (capsuleSupplementFocusable.value) setCapsuleInputMode(focusable = false)
        capsuleExpanded.value = false
        syncOverlayWindowFlagsAndProxy()
    }

    /** 展开态点击"贴边收起"：舞台沿弹簧轨迹缩小飞入屏幕边缘化为光刃耳标。 */
    private fun tuckExpandedStageToEdge() {
        if (!dockEnabled.value) return
        cancelAutoSidePark()
        val targetPeek = when (val current = spatialState.anchor) {
            OverlayAnchor.TopCenter -> OverlayAnchor.EdgePeek(
                edge = OverlayDockEdge.RIGHT,
                verticalFraction = AgentOverlayDockGeometry.DEFAULT_SIDE_VERTICAL_FRACTION,
            )
            is OverlayAnchor.SideMini -> OverlayAnchor.EdgePeek(current.edge, current.verticalFraction)
            is OverlayAnchor.EdgePeek -> current
        }
        hasUserCustomizedDock = true
        dockStore.saveUserAnchor(targetPeek)
        AgentHapticFeedback.perform(this, AgentHapticFeedback.Type.TAP)
        spatialState.snapToAnchor(targetPeek, virtualDisplayState.value.active)
        if (capsuleExpanded.value) collapseCapsule() else syncOverlayWindowFlagsAndProxy()
    }

    /** 侧边态展开面板点击"恢复顶部胶囊"：舞台飞回顶部中央舒展为文字胶囊。 */
    private fun restoreExpandedStageToTopCapsule() {
        cancelAutoSidePark()
        hasUserCustomizedDock = true
        dockStore.saveUserAnchor(OverlayAnchor.TopCenter)
        AgentHapticFeedback.perform(this, AgentHapticFeedback.Type.TAP)
        spatialState.snapToAnchor(OverlayAnchor.TopCenter, virtualDisplayState.value.active)
        if (capsuleExpanded.value) collapseCapsule() else syncOverlayWindowFlagsAndProxy()
    }

    private fun onCapsuleCollapsedSettled() {
        if (!capsuleExpanded.value) {
            isCollapsingStage = false
            // 收起回微缩镜后回到省流量的缩略档。
            YunkeVirtualDisplayBridge.setStageExpanded(false)
            syncOverlayWindowFlagsAndProxy()
        }
    }

    /** 虚拟屏激活/结束时卡片形态尺寸变化（胶囊⇄微缩镜、灵动扣⇄画中画）：飞行变形或原地重算。 */
    private fun onVirtualDisplayActiveChanged(active: Boolean) {
        if (!active) {
            YunkeVirtualDisplayBridge.setStageExpanded(false)
            cancelAutoSidePark()
        }
        if (capsuleView != null && !gestureEngine.isDragging) {
            if (capsuleExpanded.value || isCollapsingStage) {
                val rect = AgentOverlayDockGeometry.resolveAnchorRect(
                    anchor = spatialState.anchor,
                    viewport = spatialState.viewport,
                    metrics = spatialState.metrics,
                    virtualDisplayActive = active,
                )
                spatialState.collapsedRect = rect
                spatialState.compactBounds = AgentOverlayDockGeometry.resolveCompactWindowBounds(
                    cardRect = rect,
                    anchor = spatialState.anchor,
                    viewport = spatialState.viewport,
                    metrics = spatialState.metrics,
                )
                syncOverlayWindowFlagsAndProxy()
            } else {
                gestureEngine.animateFlightToAnchor(
                    targetAnchor = spatialState.anchor,
                    isWindowAttached = true,
                )
            }
            if (active) scheduleAutoSideParkIfEligible()
        } else {
            spatialState.snapToAnchor(spatialState.anchor, active)
        }
    }

    private fun scheduleAutoSideParkIfEligible() {
        cancelAutoSidePark()
        if (!dockEnabled.value || hasUserCustomizedDock) return
        if (spatialState.anchor !is OverlayAnchor.TopCenter) return
        mainHandler.postDelayed(autoSideParkRunnable, AUTO_SIDE_PARK_DELAY_MS)
    }

    private fun cancelAutoSidePark() {
        mainHandler.removeCallbacks(autoSideParkRunnable)
    }

    /** 虚拟屏首次激活且用户未自定义停靠时，自动归边为右侧微缩画中画，释放顶栏（上游同款）。 */
    private fun maybeAutoParkForVirtualDisplay() {
        if (capsuleView == null || !virtualDisplayState.value.active) return
        if (!dockEnabled.value || hasUserCustomizedDock || capsuleExpanded.value ||
            gestureEngine.isDragging || isCollapsingStage
        ) return
        if (spatialState.anchor !is OverlayAnchor.TopCenter) return
        gestureEngine.animateFlightToAnchor(
            targetAnchor = AgentOverlayDockGeometry.defaultSideAnchor(),
            isWindowAttached = true,
        )
    }

    private fun installGlobalInsetsMonitor(fullScreenView: View) {
        fullScreenView.setOnApplyWindowInsetsListener { _, windowInsets ->
            val imePx = windowInsets.getInsets(WindowInsets.Type.ime()).bottom.coerceAtLeast(0)
            if (imePx != latestImeBottomPx) {
                latestImeBottomPx = imePx
                refreshViewportAndRelayout(animateShift = true)
            } else {
                val nextVp = buildViewportFromWindowInsets(windowInsets)
                if (nextVp != spatialState.viewport) refreshViewportAndRelayout(animateShift = false)
            }
            windowInsets
        }
    }

    private fun refreshViewportAndRelayout(animateShift: Boolean) {
        val nextVp = queryOverlayViewport()
        if (nextVp == spatialState.viewport) return
        spatialState.viewport = nextVp
        spatialState.metrics = OverlayCardMetrics.fromDensity(nextVp.density)
        if (gestureEngine.isDragging) return
        if (capsuleExpanded.value || isCollapsingStage) {
            val rect = AgentOverlayDockGeometry.resolveAnchorRect(
                anchor = spatialState.anchor,
                viewport = nextVp,
                metrics = spatialState.metrics,
                virtualDisplayActive = virtualDisplayState.value.active,
            )
            spatialState.collapsedRect = rect
            spatialState.compactBounds = AgentOverlayDockGeometry.resolveCompactWindowBounds(
                cardRect = rect,
                anchor = spatialState.anchor,
                viewport = nextVp,
                metrics = spatialState.metrics,
            )
            syncOverlayWindowFlagsAndProxy()
            return
        }
        val targetRect = AgentOverlayDockGeometry.resolveAnchorRect(
            anchor = spatialState.anchor,
            viewport = nextVp,
            metrics = spatialState.metrics,
            virtualDisplayActive = virtualDisplayState.value.active,
        )
        if (animateShift && capsuleView != null &&
            hypot(targetRect.left - spatialState.collapsedRect.left, targetRect.top - spatialState.collapsedRect.top) > 2f
        ) {
            gestureEngine.animateFlightToAnchor(
                targetAnchor = spatialState.anchor,
                isWindowAttached = true,
            )
        } else {
            gestureEngine.cancelActiveMotion()
            spatialState.snapToAnchor(spatialState.anchor, virtualDisplayState.value.active)
            syncOverlayWindowFlagsAndProxy()
        }
    }

    /**
     * 同步全屏舞台触摸标志与隐形触控代理位置：舞台尺寸/坐标永不动，只翻转 FLAG_NOT_TOUCHABLE；
     * 拖拽期间不触碰任何窗口布局（零 IPC），稳态落定后仅移动零绘制代理。
     */
    private fun syncOverlayWindowFlagsAndProxy() {
        val wm = windowManager ?: return
        val stage = capsuleView
        val stageLp = stageParams
        if (stage != null && stageLp != null) {
            val stageTouchable = capsuleExpanded.value && !capsuleYielded.value
            val stageFocusable = stageTouchable && capsuleSupplementFocusable.value
            var nextFlags = BASE_STAGE_FLAGS
            if (!stageFocusable) nextFlags = nextFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            if (!stageTouchable) nextFlags = nextFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            if (stageLp.flags != nextFlags) {
                stageLp.flags = nextFlags
                runCatching { wm.updateViewLayout(stage, stageLp) }.onFailure { throwable ->
                    AndroidAgentLogger.warnThrottled("runtime_stage_flags_update_failed") {
                        "Agent runtime stage flags update failed: type=${throwable.safeLogType()}"
                    }
                }
            }
        }
        if (gestureEngine.isDragging) return
        val proxy = touchProxyView
        val proxyLp = touchProxyParams
        if (proxy != null && proxyLp != null) {
            val compact = AgentOverlayDockGeometry.resolveCompactWindowBounds(
                cardRect = spatialState.collapsedRect,
                anchor = spatialState.anchor,
                viewport = spatialState.viewport,
                metrics = spatialState.metrics,
            )
            spatialState.compactBounds = compact
            val proxyTouchable = !capsuleExpanded.value && !isCollapsingStage &&
                !gestureEngine.isAnimatingFlight && !capsuleYielded.value
            var nextProxyFlags = BASE_TOUCH_PROXY_FLAGS
            if (!proxyTouchable) nextProxyFlags = nextProxyFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            if (proxyLp.x != compact.x || proxyLp.y != compact.y ||
                proxyLp.width != compact.width || proxyLp.height != compact.height ||
                proxyLp.flags != nextProxyFlags
            ) {
                proxyLp.x = compact.x
                proxyLp.y = compact.y
                proxyLp.width = compact.width
                proxyLp.height = compact.height
                proxyLp.flags = nextProxyFlags
                runCatching { wm.updateViewLayout(proxy, proxyLp) }.onFailure { throwable ->
                    AndroidAgentLogger.warnThrottled("runtime_touch_proxy_update_failed") {
                        "Agent runtime touch proxy update failed: type=${throwable.safeLogType()}"
                    }
                }
                updateTouchProxyGestureExclusion(proxy)
            }
        }
    }

    private fun createInvisibleTouchProxyView(): View =
        object : View(overlayContext()) {
            init { setWillNotDraw(true) }
            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                updateTouchProxyGestureExclusion(this)
            }
        }

    /** 贴边态为小热区排除系统边缘返回手势，确保轻点/内拉不被全面屏返回吞掉。 */
    private fun updateTouchProxyGestureExclusion(proxy: View) {
        if (!proxy.isAttachedToWindow) return
        val w = proxy.width
        val h = proxy.height
        if (w > 0 && h > 0 && spatialState.anchor is OverlayAnchor.EdgePeek) {
            proxy.systemGestureExclusionRects = listOf(Rect(0, 0, w, h))
        } else if (proxy.systemGestureExclusionRects.isNotEmpty()) {
            proxy.systemGestureExclusionRects = emptyList()
        }
    }

    private fun registerCapsuleBack(view: View) {
        unregisterCapsuleBack()
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return
        val callback = OnBackInvokedCallback { collapseCapsule() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        capsuleBack = dispatcher to callback
    }

    private fun unregisterCapsuleBack() {
        val (dispatcher, callback) = capsuleBack ?: return
        capsuleBack = null
        try {
            dispatcher.unregisterOnBackInvokedCallback(callback)
        } catch (_: RuntimeException) {
            // 窗口脱离期间系统可能已先行清理回调。
        }
    }

    /** 补充输入模式：舞台可获焦让输入法落入胶囊，并注册返回键收起。 */
    private fun setCapsuleInputMode(focusable: Boolean) {
        capsuleSupplementFocusable.value = focusable
        val stage = capsuleView
        if (focusable && stage != null) registerCapsuleBack(stage) else unregisterCapsuleBack()
        syncOverlayWindowFlagsAndProxy()
        if (focusable) stage?.requestFocus()
    }

    private fun showResultCard(wm: WindowManager, session: AgentRuntimeSession) {
        if (overlaySession !== session ||
            !AgentOverlayVisibilityPolicy.shouldShowResultCard(
                session.overlaySurfaceMode, hasExecutedForegroundTool,
            )
        ) return
        if (resultCardView != null) return
        val card = createOverlayComposeView {
            AgentResultCard(
                state = state.value,
                onClose = ::dismissAndStop,
            )
        }
        val lp = resultCardLayoutParams()
        runCatching { wm.addView(card, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_result_card_add_view_failed") {
                "Agent runtime result card addView failed: type=${throwable.safeLogType()}"
            }
            return
        }
        resultCardView = card
        resultCardParams = lp
    }

    private fun createOverlayComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(overlayContext()).apply {
            setViewTreeLifecycleOwner(this@AgentRuntimeService)
            setViewTreeSavedStateRegistryOwner(this@AgentRuntimeService)
            setContent {
                MiuixTheme(colors = if (isNightMode()) darkColorScheme() else lightColorScheme()) {
                    // 部分 ROM 会给 TYPE_ACCESSIBILITY_OVERLAY 分配软件 Canvas；Miuix 的
                    // RuntimeShader 只检查系统版本，因此系统浮层统一使用其普通圆角回退。
                    CompositionLocalProvider(LocalSquircleEnabled provides false) {
                        content()
                    }
                }
            }
        }

    /**
     * 常驻全屏视觉舞台：尺寸恒定为整屏，收起态触摸穿透、展开态接收舞台交互。
     * 标题保持 "Eta Agent Capsule" 前缀，ScreenshotWindowPolicy 据此排除自有浮层截图。
     */
    private fun capsuleStageLayoutParams(): WindowManager.LayoutParams {
        val vp = spatialState.viewport
        return WindowManager.LayoutParams(
            vp.widthPx,
            vp.heightPx,
            overlayType(),
            BASE_STAGE_FLAGS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "Eta Agent Capsule"
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            windowAnimations = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    /** 隐形触控热区代理：仅覆盖收起态卡片局部（半隐时只剩贴边小条），标题同属自有浮层前缀。 */
    private fun touchProxyLayoutParams(): WindowManager.LayoutParams {
        val compact = spatialState.compactBounds
        return WindowManager.LayoutParams(
            compact.width,
            compact.height,
            overlayType(),
            BASE_TOUCH_PROXY_FLAGS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "Eta Agent Capsule Touch"
            gravity = Gravity.TOP or Gravity.START
            x = compact.x
            y = compact.y
            windowAnimations = 0
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun queryOverlayViewport(): OverlayViewport {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val wm = (overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?: windowManager
        val metrics = wm?.currentWindowMetrics
        if (metrics == null) {
            val dm = resources.displayMetrics
            return OverlayViewport(
                widthPx = dm.widthPixels.coerceAtLeast(1),
                heightPx = dm.heightPixels.coerceAtLeast(1),
                safeTopPx = dpToPx(28),
                safeBottomPx = dpToPx(24),
                imeBottomPx = latestImeBottomPx,
                density = density,
            )
        }
        return buildViewportFromWindowInsets(metrics.windowInsets, metrics.bounds, density)
    }

    private fun buildViewportFromWindowInsets(
        windowInsets: WindowInsets,
        bounds: Rect? = (overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.currentWindowMetrics?.bounds,
        density: Float = resources.displayMetrics.density.coerceAtLeast(1f),
    ): OverlayViewport {
        val dm = resources.displayMetrics
        val width = bounds?.width()?.takeIf { it > 0 } ?: dm.widthPixels.coerceAtLeast(1)
        val height = bounds?.height()?.takeIf { it > 0 } ?: dm.heightPixels.coerceAtLeast(1)
        val sysBars = windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
        )
        val navBars = windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val ime = windowInsets.getInsets(WindowInsets.Type.ime()).bottom
        return OverlayViewport(
            widthPx = width,
            heightPx = height,
            safeTopPx = sysBars.top.takeIf { it > 0 } ?: dpToPx(28),
            safeBottomPx = max(navBars.bottom, sysBars.bottom).coerceAtLeast(dpToPx(16)),
            safeLeftPx = max(navBars.left, sysBars.left).coerceAtLeast(0),
            safeRightPx = max(navBars.right, sysBars.right).coerceAtLeast(0),
            imeBottomPx = max(latestImeBottomPx, ime).coerceAtLeast(0),
            density = density,
        )
    }

    /** 氛围光窗口：全屏触摸穿透，承载边缘流光与破壁放大动画。 */
    private fun glowLayoutParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "Eta Agent Glow"
            gravity = Gravity.LEFT or Gravity.TOP
            x = 0
            y = 0
            windowAnimations = 0
        }

    /**
     * 破壁全屏：把副屏画面放大贴合到物理主屏，随后原位移交回主屏。
     *
     * 动画本身由胶囊/装裱视窗内的 materializingToMain 驱动；这里只负责
     * 标记状态、触发移交，并在完成后清位。移交失败时回退到收起画布。
     */
    private fun requestFullscreenVirtualDisplay() {
        if (!virtualDisplayState.value.active) return
        val runId = overlayRunId ?: return
        isCollapsingStage = false
        capsuleExpanded.value = false
        setCapsuleInputMode(focusable = false)
        YunkeVirtualDisplayBridge.setStageExpanded(false)
        YunkeVirtualDisplayBridge.setMaterializingToMain(true)
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    // 用户手动点「移至主屏」时显式移交当前存活任务到物理主屏，再关闭副屏。
                    io.github.mangi.eta.agent.device.VirtualDisplaySession
                        .handoffLiveAndFinish(runId, this@AgentRuntimeService)
                }
            }
            YunkeVirtualDisplayBridge.setMaterializingToMain(false)
            result.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_vd_fullscreen_failed") {
                    "Virtual display fullscreen handoff failed: type=${throwable.safeLogType()}"
                }
            }
            if (result.isSuccess) {
                syncOverlayWindowFlagsAndProxy()
            }
        }
    }

    /** 屏幕四角圆角半径（像素），供胶囊与装裱视窗贴合系统圆角。 */
    private fun screenCornerRadii(): ScreenCornerRadii {
        val fallback = dpToPx(28).toFloat()
        val radius = runCatching {
            val res = resources
            val id = res.getIdentifier("rounded_corner_radius", "dimen", "android")
            if (id > 0) res.getDimensionPixelSize(id).toFloat() else fallback
        }.getOrDefault(fallback)
        return ScreenCornerRadii(radius, radius, radius, radius)
    }



    private fun resultCardLayoutParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            resultCardWindowHeightPx(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "Eta Agent Result"
            // 半屏底部居中，窗口外触摸穿透
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

    private fun overlayType(): Int =
        // 优先 TYPE_APPLICATION_OVERLAY：部分 ROM（含本机 HyperOS）会给 TYPE_ACCESSIBILITY_OVERLAY
        // 分配软件 Canvas，胶囊的位图绘制与展开动画会明显掉帧（实测「展开关闭非常卡」）。
        // 代价是这类窗口会进入无障碍截图，必须在 ScreenshotWindowPolicy 里按标题排除
        // （isAccessibilityOverlay 判据不再覆盖它）；悬浮窗权限未授予时仍回退无障碍类型。
        if (Settings.canDrawOverlays(this))
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    private fun overlayContext(): Context =
        AgentAccessibilityService.current() ?: this

    private fun resultCardWindowHeightPx(): Int =
        (resources.displayMetrics.heightPixels * RESULT_CARD_HEIGHT_RATIO).toInt()

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt()

    private fun enterFinalState(
        finalState: AgentOverlayState,
        keepVisible: Boolean = false,
        session: AgentRuntimeSession,
    ) {
        if (overlaySession !== session ||
            !AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)
        ) return
        AndroidAgentLogger.info(
            "Agent overlay entering final state (phase=${finalState.phase} vdActive=${virtualDisplayState.value.active})"
        )
        state.value = finalState

        // 副屏仍在运行时必须保留胶囊：否则用户失去唯一的微缩镜与接管入口，
        // 只能干看着一个还在跑的虚拟屏（run 结束但 finish 失败时会真实发生）。
        if (virtualDisplayState.value.active) {
            isCollapsingStage = false
            capsuleExpanded.value = false
            YunkeVirtualDisplayBridge.setStageExpanded(false)
            syncOverlayWindowFlagsAndProxy()
            mainHandler.removeCallbacksAndMessages(hideToken)
            return
        }

        if (AgentOverlayVisibilityPolicy.shouldShowResultCard(session.overlaySurfaceMode, hasExecutedForegroundTool)) {
            // 撤掉光球和小气泡，改显半屏结果卡片，不自动关闭，用户手动关闭
            collapsed.value = true
            removeAmbientWindows()
            // 副屏可能仍在运行：保持快照桥存活，用户之后展开画布仍有画面。
            ensureVirtualDisplayBridge()
            windowManager?.let { showResultCard(it, session) }
            mainHandler.removeCallbacksAndMessages(hideToken)
        } else {
            dismissAndStop()
        }
    }

    private fun removeAmbientWindows() {
        if (capsuleView != null) {
            // 留痕：胶囊消失是高频反馈，没有这条日志就分不清是「运行结束」还是「被误删」。
            AndroidAgentLogger.info("Agent overlay ambient windows removed (phase=${state.value.phase})")
        }
        cancelAutoSidePark()
        gestureEngine.cancelActiveMotion()
        isCollapsingStage = false
        unregisterCapsuleBack()
        touchProxyView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleView?.let { view -> runCatching { windowManager?.removeView(view) } }
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleView = null
        touchProxyView = null
        glowView = null
        stageParams = null
        touchProxyParams = null
        glowParams = null
        capsuleExpanded.value = false
        syncNotificationSuppression()
        // 不停 bridge（副屏可能还在跑，之后还要用），但必须立刻停止取帧：
        // viewerFrame 与 executeGui 共用同一把锁，没有 UI 却持续取帧会把 Agent 拖慢。
        YunkeVirtualDisplayBridge.setOverlayVisible(false)
    }

    private fun dismissAndStop() {
        AndroidAgentLogger.info(
            "Agent overlay dismissed (phase=${state.value.phase} sessions=${sessions.snapshot().size} " +
                "hasCapsule=${capsuleView != null})",
        )
        cancelAutoSidePark()
        gestureEngine.cancelActiveMotion()
        isCollapsingStage = false
        unregisterCapsuleBack()
        resultCardView?.let { view -> runCatching { windowManager?.removeView(view) } }
        touchProxyView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleView?.let { view -> runCatching { windowManager?.removeView(view) } }
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        resultCardView = null
        capsuleView = null
        touchProxyView = null
        glowView = null
        resultCardParams = null
        stageParams = null
        touchProxyParams = null
        glowParams = null
        overlayUsesBackgroundSurface.value = false
        mainHandler.removeCallbacks(overlayWatchdog)
        AgentExecutionService.setVirtualDisplayActive(false)
        syncNotificationSuppression()
        YunkeVirtualDisplayBridge.setOverlayVisible(false)
        YunkeVirtualDisplayBridge.stop()
        windowManager = null
        overlaySession = null
        hasExecutedForegroundTool = false
        if (sessions.isEmpty() && pendingStartRequests.isEmpty() && !AgentChildTaskGroups.hasAnyActive()) {
            stopSelf()
        }
    }

    private fun syncNotificationSuppression() {
        val suppressed = capsuleView != null ||
            virtualDisplayState.value.active ||
            activeSilentScheduledRuns > 0
        AgentExecutionService.setSuppressLiveUpdate(suppressed)
    }

    private fun isMessageSenderAllowed(msg: Message): Boolean {
        val uid = msg.sendingUid
        if (uid == Process.myUid()) return true
        val packages = runCatching {
            packageManager.getPackagesForUid(uid)
        }.getOrNull().orEmpty()
        return packages.any { it in ModuleConfig.AGENT_RUNTIME_ENTRY_PACKAGES }
    }

    private fun isNightMode(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun isSilentScheduledRun(request: AgentRuntimeWire.RunRequest): Boolean {
        val handoff = request.handoff ?: return false
        if (handoff.source != AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE) return false
        val scheduled = AgentExternalArchivePayload.from(handoff.payload)
            ?.adapterPayload
            ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            ?: return false
        return !scheduled.showRunningNotification
    }

    private fun currentRuntimePermissions(): AgentRuntimePolicy.Permissions =
        AgentRuntimePolicy.permissions(
            Prefs.localAgentPreferences()
        )

    private fun AgentRuntimeWire.RunRequest.withActiveSupplements(): AgentRuntimeWire.RunRequest {
        val handoff = handoff ?: return this
        if (handoff.source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) return this
        val supplements = synchronized(supplementsLock) {
            supplementsByRunId[runId]?.items?.toList().orEmpty()
        }
        if (supplements.isEmpty()) return this
        val payload = AgentUiHandoffPayload.from(handoff.payload).copy(
            supplements = supplements,
        )
        return copy(
            handoff = handoff.copy(payload = payload.toJson())
        )
    }

    private fun failPendingStarts(error: String) {
        pendingStartRequests.values.toList().forEach { pending -> failPendingStart(pending, error) }
        pendingStartRequests.clear()
    }

    private fun failPendingStart(pending: PendingStartRequest, error: String) {
        pending.incoming.close()
        sendRequestIngestedTo(pending.replyTo, pending.incoming.request.runId)
        sendResultTo(
            pending.replyTo,
            AgentRuntimeWire.RunResult(
                runId = pending.incoming.request.runId,
                ok = false,
                content = "",
                error = error,
            ),
        )
    }

    private fun claimOverlay(session: AgentRuntimeSession, wantsOverlay: Boolean): Boolean {
        if (!sessions.contains(session) || !session.acceptsOverlayEvents ||
            !AgentOverlayVisibilityPolicy.allowsOverlay(session.overlaySurfaceMode)
        ) return false
        val current = overlaySession
        if (current === session) return true
        if (!wantsOverlay) return current == null
        if (current != null && sessions.contains(current) && !current.isTerminal) return false
        overlaySession = session
        overlayUsesBackgroundSurface.value = session.overlaySurfaceMode == AgentTaskSurfaceMode.BACKGROUND
        state.value = AgentOverlayState.Initial
        collapsed.value = true
        hasExecutedForegroundTool = false
        return true
    }

    private companion object {
        // Independent of this service's lifecycle: onDestroy must not cancel its own cleanup.
        val childCleanup = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "agent-child-cleanup").apply { isDaemon = true }
        }
        const val ACTION_KEEP_ALIVE = "io.github.mangi.eta.agent.runtime.KEEP_ALIVE"
        const val HIDE_DELAY_MS = 2_500L
        /** 浮层存活检查间隔：足够快，用户几乎看不到空窗。 */
        const val OVERLAY_WATCHDOG_INTERVAL_MS = 1_500L
        const val RESULT_REVIEW_DELAY_MS = 120_000L
        const val RESULT_CARD_HEIGHT_RATIO = 0.5f
        const val MAX_ARCHIVED_USER_IMAGE_PREVIEWS = 4

        // ── 三态浮窗宿主（移植上游 7b09ffd9）──────────────────────────────
        /** 设置开关 key（与设置路约定）：默认开三态，关则固定顶部胶囊。 */
        const val AUTO_SIDE_PARK_DELAY_MS = 1_600L
        const val BASE_STAGE_FLAGS =
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        const val BASE_TOUCH_PROXY_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    }

    private data class CompletedRunContext(
        val request: AgentRuntimeWire.RunRequest,
        val response: AgentModelClient.ModelResponse.Text,
    )

    private data class RunSupplements(
        val conversationId: String = "",
        val items: MutableList<AgentUiHandoffPayload.Supplement> = mutableListOf(),
        var nextIndex: Int = 1,
    )

    private class RuntimeConfigUnavailableException : IllegalStateException()
}
