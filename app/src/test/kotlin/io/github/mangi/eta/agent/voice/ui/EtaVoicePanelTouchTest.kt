// 移植自上游 Mangi-11/Eta 47a43243 + 2ae9ca67 的 EtaVoicePanelTouchTest，仅保留能在
// YuNke 符号下编译的 2 个纯逻辑用例（断言与上游逐字一致，故无需 Robolectric 宿主）：
// - criticallyDampedHeightStepHasZeroOvershootAndPreservesVelocity
//   -> voice/ui/SmoothStreamingViewport.kt 的 advanceCriticallyDampedHeight
// - calmStreamPolicyHoldsOpeningFragmentAndCommitsOnParagraphOrSentenceBeats
//   -> voice/ui/AssistantCalmStream.kt 的 decideCalmStreamCommit / CalmStreamPolicy
//
// 跳过上游其余 22 个面板宿主用例：它们依赖 YuNke 未移植的上游面板形态——
// EtaSpeechState/EtaSpeechPhase、EtaVoicePanel 的 speech/recognitionEnabled/
// entranceComplete/onEntranceFinished/onContentReady/onInputFocus 等参数、
// TextFieldState 输入、eta_assistant_reply_card / eta_assistant_composer /
// eta_assistant_drag_handle / eta_assistant_processing_status /
// eta_assistant_open_conversation 等 testTag、R.string.voice_i18n_suggestion_*，
// 且 YuNke 的 EtaVoicePanel 仍在 agent.voice 包、签名与上游 voice.ui 版完全不同。
// 待面板形态与 testTag 移植后再补，清单见交付报告。
package io.github.mangi.eta.agent.voice.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaVoicePanelTouchTest {
    @Test
    fun criticallyDampedHeightStepHasZeroOvershootAndPreservesVelocity() {
        var h = 100f
        var v = 0f
        var stepCount = 0
        for (frame in 1..40) {
            val step = advanceCriticallyDampedHeight(
                currentPx = h,
                velocityPxPerSec = v,
                targetPx = 220f,
                elapsedSeconds = 0.016f,
            )
            assertTrue("临界阻尼生长不应倒退：prev=$h next=${step.heightPx}", step.heightPx >= h)
            assertTrue("临界阻尼生长绝不过冲：next=${step.heightPx}", step.heightPx <= 220f)
            h = step.heightPx
            v = step.velocityPxPerSec
            stepCount = frame
            if (step.settled) break
        }
        assertEquals(220f, h, 0.5f)
        assertTrue("应在合理帧数内平滑收敛：steps=$stepCount", stepCount in 4..30)

        // 中途连续增高时保持速度并依然无过冲
        val mid = advanceCriticallyDampedHeight(100f, 0f, 160f, 0.016f)
        val continued = advanceCriticallyDampedHeight(mid.heightPx, mid.velocityPxPerSec, 240f, 0.016f)
        assertTrue("连续追高应承接速度加速平滑推进", continued.heightPx - mid.heightPx > mid.heightPx - 100f)
        assertTrue("连续追高依然无过冲", continued.heightPx <= 240f)
    }

    @Test
    fun calmStreamPolicyHoldsOpeningFragmentAndCommitsOnParagraphOrSentenceBeats() {
        // 仅收到头几个零碎字且未超时：暂不开卡，保持底栏等待态。
        val tiny = decideCalmStreamCommit(
            committedLength = 0,
            fullText = "这是一段",
            isStreaming = true,
            elapsedSinceLastCommitMs = 80L,
        )
        assertEquals(0, tiny.commitLength)
        assertTrue(tiny.retryDelayMs > 0L)

        // 开篇超过超时上限时即使模型较慢也会显现，不会卡死。
        val slowInitial = decideCalmStreamCommit(
            committedLength = 0,
            fullText = "这是一段开头。",
            isStreaming = true,
            elapsedSinceLastCommitMs = CalmStreamPolicy.INITIAL_MAX_WAIT_MS,
        )
        assertEquals("这是一段开头。".length, slowInitial.commitLength)

        // 开篇已凑够可读字数且含句末标点：立即提交到句末边界。
        val openingEssay = "这是一段围绕时间、技术演进与城市生活展开的长篇散文。站在深圳前海的高楼之间，黄昏的光线总是以一种近乎精确的倾斜角度切过玻璃幕墙。" +
            "风从伶仃洋的方向吹过来"
        val openingDecision = decideCalmStreamCommit(
            committedLength = 0,
            fullText = openingEssay,
            isStreaming = true,
            elapsedSinceLastCommitMs = 120L,
        )
        assertTrue(
            "开篇应落到完整句末标点：${openingEssay.substring(0, openingDecision.commitLength)}",
            openingEssay.substring(0, openingDecision.commitLength).endsWith("。"),
        )

        // 刚提交后进入静止阅读窗口：400ms 内即使又有新段落也不打断阅读。
        val fullWithSecondPara = "$openingEssay。\n\n第二段正文已经到达。\n\n第三段"
        val quietWindow = decideCalmStreamCommit(
            committedLength = openingDecision.commitLength,
            fullText = fullWithSecondPara,
            isStreaming = true,
            elapsedSinceLastCommitMs = 200L,
        )
        assertEquals(openingDecision.commitLength, quietWindow.commitLength)
        assertTrue(quietWindow.retryDelayMs > 0L)

        // 超过最小静止窗口后：按段落边界一次性推进整段，不截断未写完的半段。
        val paragraphBeat = decideCalmStreamCommit(
            committedLength = openingDecision.commitLength,
            fullText = fullWithSecondPara,
            isStreaming = true,
            elapsedSinceLastCommitMs = CalmStreamPolicy.MIN_PARAGRAPH_BEAT_MS,
        )
        val committedPrefix = fullWithSecondPara.substring(0, paragraphBeat.commitLength)
        assertTrue("应推进到第二段末尾空行：$committedPrefix", committedPrefix.endsWith("\n\n"))
        assertFalse("不应提前切出未成形的第三段片段：$committedPrefix", "第三段" in committedPrefix)

        // 流式结束：无论经过多久立即全量提交。
        val finished = decideCalmStreamCommit(
            committedLength = paragraphBeat.commitLength,
            fullText = fullWithSecondPara,
            isStreaming = false,
            elapsedSinceLastCommitMs = 0L,
        )
        assertEquals(fullWithSecondPara.length, finished.commitLength)
        assertEquals(0L, finished.retryDelayMs)
    }
}
