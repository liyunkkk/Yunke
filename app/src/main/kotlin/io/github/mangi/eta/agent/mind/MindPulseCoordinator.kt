package io.github.mangi.eta.agent.mind

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.MindTombstoneEntity
import io.github.mangi.eta.data.mind.MindPulseBudget
import io.github.mangi.eta.data.mind.MindPulseCollector
import io.github.mangi.eta.data.mind.MindSourceCollector
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.AssistantRepository
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Mind 后台脉搏协调器（阶段 2a，会话-only）。
 *
 * 一轮脉搏 = 门禁检查 → 采集会话增量 → 定向写卷 → 成功后提交水位线。
 * 自动轮次（JobScheduler 周期）受总开关+子开关、省电模式、低电量、
 * 25 分钟冷却与日预算五重门禁；手动触发只受总开关约束（预算耗尽
 * 时由 UI 提示，用户主动点击视为知情），且只有手动轮可写 MEMORY。
 *
 * 调度口径：Job 只在用户开启子开关后注册，关闭即取消；不加前台服务
 * 或唤醒锁，澎湃 OS 延迟合并属预期（"有空就跑"）。
 */
internal object MindPulseCoordinator {
    const val JOB_ID = 0x4D494E44 // "MIND"
    const val PERIOD_MS = 3L * 60 * 60 * 1_000L
    const val FLEX_MS = 45L * 60 * 1_000L
    const val AUTO_COOLDOWN_MS = 25L * 60 * 1_000L
    const val LOW_BATTERY_PERCENT = 20

    private val mutex = Mutex()
    private val running = AtomicBoolean(false)

    internal enum class SkipReason {
        DISABLED,
        ALREADY_RUNNING,
        POWER_SAVE,
        LOW_BATTERY,
        COOLDOWN,
        BUDGET_EXHAUSTED,
        NO_SIGNALS,
        NO_MODEL,
        CONFLICT,
        FAILED,
    }

    internal data class PulseResult(
        val focusWritten: Int = 0,
        val memoryWritten: Int = 0,
        val signalMessages: Int = 0,
        val skipReason: SkipReason? = null,
    ) {
        val ran: Boolean get() = skipReason == null
    }

    // ── 调度 ──────────────────────────────────────────────────────────────

    /** 按当前开关状态注册/取消周期 Job；应用启动与开关变化时调用。 */
    fun syncSchedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!Prefs.isMindPulseEnabled()) {
            scheduler.cancel(JOB_ID)
            return
        }
        val job = JobInfo.Builder(
            JOB_ID,
            ComponentName(context, MindPulseJobService::class.java),
        )
            .setPeriodic(PERIOD_MS, FLEX_MS)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(job) }
            .onFailure {
                AndroidAgentLogger.warn("Mind pulse schedule failed: type=${it.safeLogType()}")
            }
    }

    fun cancelSchedule(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }

    // ── 门禁（纯逻辑部分可测） ────────────────────────────────────────────

    fun autoGate(
        pulseEnabled: Boolean,
        powerSaveMode: Boolean,
        batteryPercent: Int?,
        charging: Boolean,
        lastAutoPulseAtMs: Long,
        budgetAvailable: Boolean,
        nowMs: Long,
    ): SkipReason? = when {
        !pulseEnabled -> SkipReason.DISABLED
        powerSaveMode -> SkipReason.POWER_SAVE
        batteryPercent != null && batteryPercent < LOW_BATTERY_PERCENT && !charging ->
            SkipReason.LOW_BATTERY
        nowMs - lastAutoPulseAtMs < AUTO_COOLDOWN_MS -> SkipReason.COOLDOWN
        !budgetAvailable -> SkipReason.BUDGET_EXHAUSTED
        else -> null
    }

    // ── 执行 ──────────────────────────────────────────────────────────────

    suspend fun runPulse(
        context: Context,
        manual: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): PulseResult {
        if (!running.compareAndSet(false, true)) {
            return PulseResult(skipReason = SkipReason.ALREADY_RUNNING)
        }
        try {
            return mutex.withLock { runPulseLocked(context, manual, nowMs) }
        } finally {
            running.set(false)
        }
    }

    private suspend fun runPulseLocked(
        context: Context,
        manual: Boolean,
        nowMs: Long,
    ): PulseResult {
        if (!Prefs.isMindEnabled()) return PulseResult(skipReason = SkipReason.DISABLED)
        if (!manual) {
            val (batteryPercent, charging) = batteryState(context)
            val gate = autoGate(
                pulseEnabled = Prefs.isMindPulseEnabled(),
                powerSaveMode = isPowerSaveMode(context),
                batteryPercent = batteryPercent,
                charging = charging,
                lastAutoPulseAtMs = MindPulseBudget.lastAutoPulseAtMs(),
                budgetAvailable = MindPulseBudget.hasBudgetForAuto(nowMs),
                nowMs = nowMs,
            )
            if (gate != null) return PulseResult(skipReason = gate)
            MindPulseBudget.markAutoPulse(nowMs)
        }

        val assistantId = AssistantRepository.active().id
        // 与 mind 工具同一合取门禁：助手记忆关闭时脉搏不读不写。
        if (!AgentMemoryRepository.isEnabled(assistantId)) {
            return PulseResult(skipReason = SkipReason.DISABLED)
        }
        val database = EtaDatabase.get(context)
        return try {
            syncTombstonesToDb(database, assistantId, nowMs)
            val dbFingerprints = database.mindPulseDao()
                .activeTombstones(assistantId, nowMs)
                .map { it.fingerprint }
                .toSet()
            val suppressed: (String) -> Boolean = { text ->
                MindVaultRepository.isSuppressed(
                    assistantId, queryOrTopic = text, nowMs = nowMs,
                ) || MindVaultRepository.computeSuppressionFingerprint("topic", text) in
                    dbFingerprints ||
                    MindVaultRepository.computeSuppressionFingerprint("item_text", text) in
                    dbFingerprints
            }
            val sessionCollection = MindPulseCollector.collect(
                database = database,
                assistantId = assistantId,
                nowMs = nowMs,
                suppressed = suppressed,
            )
            // 阶段 2b：源级开关默认关；开启且明示确认后才采集日历/通知。
            val sourceResult = MindSourceCollector.collect(
                context = context,
                database = database,
                assistantId = assistantId,
                nowMs = nowMs,
                suppressed = suppressed,
            )
            val collection = sessionCollection.copy(
                pendingWatermarks =
                    sessionCollection.pendingWatermarks + sourceResult.pendingWatermarks,
                externalSignals = sourceResult.signals,
            )
            if (collection.isEmpty) {
                // 无新信号也提交水位线（全是 tool/thinking 的会话），避免反复重扫。
                if (collection.pendingWatermarks.isNotEmpty()) {
                    database.mindPulseDao().upsertWatermarks(collection.pendingWatermarks)
                }
                return PulseResult(skipReason = SkipReason.NO_SIGNALS)
            }

            var recordedTokens = 0
            val applied = MindOrientPlanner().orient(
                assistantId = assistantId,
                collection = collection,
                manual = manual,
                nowMs = nowMs,
                onInputTokens = { tokens -> recordedTokens = tokens },
            ) ?: return PulseResult(
                signalMessages = collection.messageCount,
                skipReason = SkipReason.NO_MODEL,
            )

            // 账本：优先实际用量，拿不到时按信号字符数粗估（约 2 字 1 token）。
            val estimated = ((collection.conversations
                .sumOf { conv -> conv.messages.sumOf { it.text.length } } +
                collection.externalChars) / 2)
                .coerceAtLeast(1)
            MindPulseBudget.record(
                if (recordedTokens > 0) recordedTokens else estimated,
                nowMs,
            )

            if (applied.conflict) {
                // 写卷冲突：不推进水位线，下一轮重新采集重试。
                return PulseResult(
                    focusWritten = applied.focusWritten,
                    memoryWritten = applied.memoryWritten,
                    signalMessages = collection.messageCount,
                    skipReason = SkipReason.CONFLICT,
                )
            }
            database.mindPulseDao().upsertWatermarks(collection.pendingWatermarks)
            // 阶段 3：深研+主动推送默认关，门禁在 MindDeepResearch 内收紧；
            // 失败静默，不影响本轮脉搏结果。
            MindDeepResearch.maybeRun(
                context = context,
                assistantId = assistantId,
                candidate = applied.research,
                manual = manual,
                nowMs = nowMs,
            )
            PulseResult(
                focusWritten = applied.focusWritten,
                memoryWritten = applied.memoryWritten,
                signalMessages = collection.messageCount,
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            AndroidAgentLogger.warn("Mind pulse failed: type=${failure.safeLogType()}")
            PulseResult(skipReason = SkipReason.FAILED)
        }
    }

    /**
     * 把文件版墓碑同步进 Room（阶段 1 只落文件）。文件是事实源，
     * DB 副本供采集侧快速拦截；同步失败不阻断脉搏，文件检查仍在。
     */
    private suspend fun syncTombstonesToDb(
        database: EtaDatabase,
        assistantId: String,
        nowMs: Long,
    ) {
        runCatching {
            val rows = MindVaultRepository.exportTombstones(assistantId)
                .filter { it.expiresAtMs > nowMs }
                .map { tombstone ->
                    MindTombstoneEntity(
                        assistantId = assistantId,
                        fingerprint = tombstone.fingerprint,
                        scope = tombstone.scope,
                        createdAt = tombstone.createdAtMs,
                        expiresAt = tombstone.expiresAtMs,
                    )
                }
            if (rows.isNotEmpty()) database.mindPulseDao().upsertTombstones(rows)
            database.mindPulseDao().pruneExpiredTombstones(nowMs)
        }
    }

    private fun isPowerSaveMode(context: Context): Boolean =
        runCatching {
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        }.getOrDefault(false)

    private fun batteryState(context: Context): Pair<Int?, Boolean> {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return percent to charging
    }
}
