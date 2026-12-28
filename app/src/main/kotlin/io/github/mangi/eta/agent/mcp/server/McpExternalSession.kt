package io.github.mangi.eta.agent.mcp.server

import android.content.Context
import android.os.SystemClock
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.device.AgentTaskSurfaceMode
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.tool.AgentLocalTools
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.agent.tool.ForegroundExclusiveGate
import io.github.mangi.eta.agent.tool.ToolExecutionDecision
import io.github.mangi.eta.core.AndroidAgentLogger
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.json.JSONObject

/**
 * 外部 MCP 客户端共享的一份工具执行上下文。MCP 2026-07-28 无会话，
 * observation_id、终端 session_id 等句柄都作为普通参数往返，因此一份长生命周期的 [AgentLocalTools] 即可承载。
 * 调用逐个串行，避免外部并发请求同时操作屏幕或终端会话。
 *
 * YuNke 适配：没有上游的 GuiControlCoordinator，手机操作权走 YuNke 现有的
 * [ForegroundExclusiveGate]（与 YuNke 自身会话共用同一把锁，冲突时直接拒绝不排队）；
 * 任务表面固定为前台主屏，不走后台副屏，也不弹窗询问执行位置。
 */
internal class McpExternalSession(
    context: Context,
    allowRoot: () -> Boolean,
    private val onGuiActive: (Boolean) -> Unit,
) : AutoCloseable {
    private val runId: String = "mcp-external-${UUID.randomUUID()}"
    private val appContext = context.applicationContext
    private val lock = ReentrantLock(true)
    @Volatile private var lastGuiAtMs = 0L
    @Volatile private var guiActive = false
    private val rootAvailable = { allowRoot() && RootAccess.isGranted }
    private val tools = AgentLocalTools(
        context = appContext,
        logger = AndroidAgentLogger,
        browserRunId = runId,
        memoryToolsEnabled = { false },
        beforeToolExecution = ::beforeToolExecution,
        rootAvailable = rootAvailable,
        frozenSurface = AgentTaskSurfaceMode.FOREGROUND,
    )

    fun execute(name: String, arguments: JSONObject): AgentModelClient.ToolResult = lock.withLock {
        val call = AgentModelClient.ToolCall(id = "mcp-${UUID.randomUUID()}", name = name, argumentsJson = arguments.toString())
        try {
            tools.execute(call)
        } finally {
            if (AgentToolRequirements.requiresGuiControl(name)) {
                lastGuiAtMs = SystemClock.elapsedRealtime()
                setGuiActive(ForegroundExclusiveGate.ownerRunId() == runId)
            }
        }
    }

    /**
     * 外部 Agent 没有"运行结束"时机；空闲超时后代为释放前台操作权，避免锁住 YuNke 自己的对话。
     */
    fun releaseGuiIfIdle(idleMs: Long) {
        if (SystemClock.elapsedRealtime() - lastGuiAtMs < idleMs) return
        if (ForegroundExclusiveGate.ownerRunId() != runId) return
        if (!lock.tryLock(0, TimeUnit.MILLISECONDS)) return
        try {
            if (ForegroundExclusiveGate.ownerRunId() == runId) {
                ForegroundExclusiveGate.release(runId)
                setGuiActive(false)
            }
        } finally {
            lock.unlock()
        }
    }

    override fun close() {
        tools.close()
        setGuiActive(false)
    }

    private fun setGuiActive(active: Boolean) {
        if (guiActive == active) return
        guiActive = active
        runCatching { onGuiActive(active) }
    }

    private fun beforeToolExecution(toolName: String): ToolExecutionDecision {
        // 确认通知在 SystemUI 中无法保护；等待确认期间冻结屏幕工具，防止外部 Agent 自己下拉通知点"允许"
        if (AgentToolRequirements.requiresGuiControl(toolName) && McpServerConfirmation.hasPending()) {
            return ToolExecutionDecision.Reject("CONFIRMATION_PENDING", "手机主人正在确认一项敏感调用，确认结束前屏幕工具暂不可用；稍后重试")
        }
        if (!AgentToolRequirements.requiresAccessibility(toolName)) return ToolExecutionDecision.Allow
        val accessibility = AgentAccessibilityKeeper.ensureEnabledForGuiOperation(appContext)
        return if (accessibility.available) {
            ToolExecutionDecision.Allow
        } else {
            ToolExecutionDecision.Reject(accessibility.code, accessibility.message)
        }
    }
}
