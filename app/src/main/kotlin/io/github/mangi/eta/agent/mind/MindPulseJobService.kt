package io.github.mangi.eta.agent.mind

import android.app.job.JobParameters
import android.app.job.JobService
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Mind 脉搏周期任务入口（阶段 2a）。
 *
 * 只在用户开启后台脉搏子开关后由 [MindPulseCoordinator.syncSchedule]
 * 注册；门禁（省电/低电量/冷却/预算）在协调器里统一判定，本类只负责
 * 把 Job 生命周期接到协程上。返回 true 表示异步执行，完成后 jobFinished。
 */
internal class MindPulseJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        scope.launch {
            try {
                MindPulseCoordinator.runPulse(applicationContext, manual = false)
            } catch (failure: Exception) {
                AndroidAgentLogger.warn(
                    "Mind pulse job failed: type=${failure.safeLogType()}",
                )
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        // 系统回收时不要求立即重排；周期 Job 下一窗口自然再跑，
        // 水位线未推进的信号不会丢。
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
