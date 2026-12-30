package io.github.mangi.eta.agent.runtime

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.terminal.FileActivityPayload

internal class AgentExecutionNotificationTracker(
    private val context: Context,
    private val handler: Handler,
    private val taskTitle: String? = null,
    private val onStateChanged: (AgentExecutionState) -> Unit,
) {
    private var runStartedAt: Long = 0L
    private var currentPhase: AgentExecutionPhase = AgentExecutionPhase.IDLE
    private var lastUpdateTime: Long = 0L
    private var pendingUpdateRunnable: Runnable? = null

    private val thinkingBuffer = StringBuilder()
    private val generatingBuffer = StringBuilder()

    private fun normalizedTaskTitle(): String? = taskTitle
        ?.replace("\n", " ")
        ?.replace("\r", " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { if (it.length > 26) it.take(25) + "…" else it }

    companion object {
        private const val MIN_UPDATE_INTERVAL_MS = 1000L
        private const val MAX_SINGLE_LINE_CHARS = 42
        private const val MAX_EXPANDED_CHARS = 320

        internal fun resolveToolDisplayName(name: String): String = when (name) {
            "observe_screen", "capture_screen" -> "分析屏幕内容"
            "tap", "tap_area", "tap_element" -> "点击屏幕"
            "long_press", "long_press_element" -> "长按屏幕"
            "swipe", "scroll", "scroll_element" -> "滑动屏幕"
            "input_text", "replace_text", "paste_text" -> "输入文本"
            "clear_text" -> "清除输入"
            "press_key" -> "模拟按键"
            "launch_app" -> "启动应用"
            "search_apps" -> "检索应用"
            "terminal", "run_command", "shell", "bash" -> "执行终端命令"
            "read_file" -> "读取文件"
            "write_file", "edit_file" -> "写入文件"
            "read_image" -> "解析图片"
            "web_search", "search" -> "联网检索"
            "get_current_context" -> "获取系统状态"
            "open_uri" -> "打开网页链接"
            "browser_use" -> "自动化浏览器"
            "subagent" -> "运行子代理"
            "subagent_profile" -> "管理子代理"
            else -> name
        }

        internal fun extractSingleLinePreview(buffer: CharSequence, maxLength: Int = MAX_SINGLE_LINE_CHARS): String {
            val text = buffer.trim().toString()
            if (text.isEmpty()) return ""
            val lastNonEmptyLine = text.lines().lastOrNull { it.isNotBlank() } ?: text
            val clean = lastNonEmptyLine.replace("\n", " ").replace("\r", " ").trim()
            return if (clean.length > maxLength) {
                "…" + clean.takeLast(maxLength)
            } else {
                clean
            }
        }

        internal fun extractTail(buffer: CharSequence, maxLength: Int = MAX_EXPANDED_CHARS): String {
            val text = buffer.trim().toString()
            return if (text.length > maxLength) {
                "…" + text.takeLast(maxLength)
            } else {
                text
            }
        }

        internal fun formatToolPreview(command: String?, argsPreview: String): String {
            // 文件活动载荷是内部 JSON，通知里只显示单行摘要。
            FileActivityPayload.decode(command)?.oneLineSummary()
                ?.takeIf { it.isNotBlank() }?.let { return it }
            val raw = if (!command.isNullOrBlank() && !FileActivityPayload.isEncoded(command)) {
                command.trim()
            } else {
                argsPreview.trim()
            }
            if (raw.isBlank()) return ""
            val clean = raw.replace("\n", " ").replace("\r", " ").trim()
            return if (clean.length > MAX_SINGLE_LINE_CHARS) {
                clean.take(MAX_SINGLE_LINE_CHARS) + "…"
            } else {
                clean
            }
        }
    }

    fun onEvent(event: AgentEvent) {
        val taskSubtitle = normalizedTaskTitle()
        when (event) {
            is AgentEvent.RunStarted -> {
                runStartedAt = SystemClock.elapsedRealtime()
                currentPhase = AgentExecutionPhase.PREPARING
                thinkingBuffer.clear()
                generatingBuffer.clear()
                emitImmediate(
                    AgentExecutionState(
                        phase = AgentExecutionPhase.PREPARING,
                        title = context.getString(R.string.execution_phase_preparing),
                        subtitle = taskSubtitle,
                        detail = context.getString(R.string.execution_phase_preparing_detail),
                        startedAtElapsedRealtime = runStartedAt,
                        showChronometer = true,
                    ),
                )
            }
            is AgentEvent.RoundStarted -> {
                if (runStartedAt == 0L) runStartedAt = SystemClock.elapsedRealtime()
                if (currentPhase == AgentExecutionPhase.IDLE || currentPhase == AgentExecutionPhase.PREPARING) {
                    currentPhase = AgentExecutionPhase.THINKING
                    emitImmediate(
                        AgentExecutionState(
                            phase = AgentExecutionPhase.THINKING,
                            title = context.getString(R.string.execution_phase_thinking),
                            subtitle = taskSubtitle,
                            detail = context.getString(R.string.execution_phase_thinking_detail),
                            startedAtElapsedRealtime = runStartedAt,
                            showChronometer = true,
                        ),
                    )
                }
            }
            is AgentEvent.AssistantBlockStart -> {
                if (runStartedAt == 0L) runStartedAt = SystemClock.elapsedRealtime()
                if (event.kind == AgentEvent.AssistantBlockKind.THINKING) {
                    currentPhase = AgentExecutionPhase.THINKING
                    thinkingBuffer.clear()
                    emitImmediate(
                        AgentExecutionState(
                            phase = AgentExecutionPhase.THINKING,
                            title = context.getString(R.string.execution_phase_thinking),
                            subtitle = taskSubtitle,
                            detail = context.getString(R.string.execution_phase_thinking_detail),
                            startedAtElapsedRealtime = runStartedAt,
                            showChronometer = true,
                        ),
                    )
                } else if (event.kind == AgentEvent.AssistantBlockKind.TEXT) {
                    currentPhase = AgentExecutionPhase.GENERATING
                    generatingBuffer.clear()
                    emitImmediate(
                        AgentExecutionState(
                            phase = AgentExecutionPhase.GENERATING,
                            title = context.getString(R.string.execution_phase_generating),
                            subtitle = taskSubtitle,
                            detail = context.getString(R.string.execution_phase_generating_detail),
                            startedAtElapsedRealtime = runStartedAt,
                            showChronometer = true,
                        ),
                    )
                }
            }
            is AgentEvent.AssistantBlockDelta -> {
                if (runStartedAt == 0L) runStartedAt = SystemClock.elapsedRealtime()
                // 对齐 DSH Go（LiveActivity / live_activity.dart）：流式文本增量只关心阶段切换，
                // 不逐 token 拷贝整段缓冲区、也不每秒高频轰炸 NotificationManager.notify()，
                // 避免退回桌面动画期间主线程与 SystemUI 灵动岛渲染被通知更新打断卡顿。
                if (event.kind == AgentEvent.AssistantBlockKind.THINKING && currentPhase != AgentExecutionPhase.THINKING) {
                    currentPhase = AgentExecutionPhase.THINKING
                    emitThrottled(
                        AgentExecutionState(
                            phase = AgentExecutionPhase.THINKING,
                            title = context.getString(R.string.execution_phase_thinking),
                            subtitle = taskSubtitle,
                            detail = context.getString(R.string.execution_phase_thinking_detail),
                            startedAtElapsedRealtime = runStartedAt,
                            showChronometer = true,
                        ),
                    )
                } else if (event.kind == AgentEvent.AssistantBlockKind.TEXT && currentPhase != AgentExecutionPhase.GENERATING) {
                    currentPhase = AgentExecutionPhase.GENERATING
                    emitThrottled(
                        AgentExecutionState(
                            phase = AgentExecutionPhase.GENERATING,
                            title = context.getString(R.string.execution_phase_generating),
                            subtitle = taskSubtitle,
                            detail = context.getString(R.string.execution_phase_generating_detail),
                            startedAtElapsedRealtime = runStartedAt,
                            showChronometer = true,
                        ),
                    )
                }
            }
            is AgentEvent.ToolStarted -> {
                if (runStartedAt == 0L) runStartedAt = SystemClock.elapsedRealtime()
                currentPhase = AgentExecutionPhase.TOOL_EXECUTING
                val friendlyName = resolveToolDisplayName(event.name)
                val inputPreview = formatToolPreview(event.command, event.argsPreview)
                val detailText = inputPreview.ifBlank { context.getString(R.string.execution_phase_tool_generic) }
                val expandedText = buildString {
                    append(context.getString(R.string.execution_phase_tool, friendlyName))
                    val fileSummary = FileActivityPayload.decode(event.command)?.oneLineSummary()
                    if (fileSummary != null) {
                        append("\n").append(fileSummary)
                    } else if (event.command?.isNotBlank() == true &&
                        !FileActivityPayload.isEncoded(event.command)
                    ) {
                        append("\n$ ").append(event.command.trim())
                    } else if (event.argsPreview.isNotBlank()) {
                        append("\n").append(event.argsPreview.trim())
                    }
                }
                emitImmediate(
                    AgentExecutionState(
                        phase = AgentExecutionPhase.TOOL_EXECUTING,
                        title = context.getString(R.string.execution_phase_tool, friendlyName),
                        subtitle = taskSubtitle,
                        detail = detailText,
                        startedAtElapsedRealtime = runStartedAt,
                        showChronometer = true,
                        expandedSnippet = expandedText,
                    ),
                )
            }
            is AgentEvent.HostedToolStarted -> {
                if (runStartedAt == 0L) runStartedAt = SystemClock.elapsedRealtime()
                currentPhase = AgentExecutionPhase.TOOL_EXECUTING
                val friendlyName = resolveToolDisplayName(event.name)
                emitImmediate(
                    AgentExecutionState(
                        phase = AgentExecutionPhase.TOOL_EXECUTING,
                        title = context.getString(R.string.execution_phase_tool, friendlyName),
                        subtitle = taskSubtitle,
                        detail = context.getString(R.string.execution_phase_tool_generic),
                        startedAtElapsedRealtime = runStartedAt,
                        showChronometer = true,
                        expandedSnippet = context.getString(R.string.execution_phase_tool, friendlyName),
                    ),
                )
            }
            is AgentEvent.RunFinished, is AgentEvent.RunFailed -> {
                reset()
            }
            else -> {}
        }
    }

    private fun emitImmediate(state: AgentExecutionState) {
        cancelPendingUpdate()
        lastUpdateTime = SystemClock.elapsedRealtime()
        onStateChanged(state)
    }

    private fun emitThrottled(state: AgentExecutionState) {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastUpdateTime
        if (elapsed >= MIN_UPDATE_INTERVAL_MS) {
            cancelPendingUpdate()
            lastUpdateTime = now
            onStateChanged(state)
        } else if (pendingUpdateRunnable == null) {
            val delay = MIN_UPDATE_INTERVAL_MS - elapsed
            val runnable = Runnable {
                lastUpdateTime = SystemClock.elapsedRealtime()
                pendingUpdateRunnable = null
                onStateChanged(state)
            }
            pendingUpdateRunnable = runnable
            handler.postDelayed(runnable, delay)
        }
    }

    private fun cancelPendingUpdate() {
        pendingUpdateRunnable?.let { handler.removeCallbacks(it) }
        pendingUpdateRunnable = null
    }

    fun reset() {
        cancelPendingUpdate()
        currentPhase = AgentExecutionPhase.IDLE
        thinkingBuffer.clear()
        generatingBuffer.clear()
    }
}
