package io.github.mangi.eta.ui.screens.workbench

import io.github.mangi.eta.agent.deliverable.PresentFilesActivityPayload
import io.github.mangi.eta.agent.deliverable.PresentFilesToolCatalog
import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionWorkbenchModelTest {

    @Test
    fun buildsNewestFirstRoundsWithKpisAndDeliverables() {
        val presentPayload = PresentFilesActivityPayload(
            files = listOf(
                PresentFilesActivityPayload.PresentedFileItem(
                    requestedPath = "/sdcard/Download/app-release.apk",
                    resolvedPath = "/sdcard/Download/app-release.apk",
                    fileName = "app-release.apk",
                    extension = "apk",
                    sizeBytes = 68_000_000L,
                    description = "Release APK",
                    isImage = false,
                ),
            ),
        ).encode()

        val imagePayload = GeneratedImageActivityPayload(
            prompt = "液态玻璃预览图",
            images = listOf(
                GeneratedImageActivityPayload.GeneratedImageItem(
                    id = "img-1",
                    filePath = "/workspace/preview.png",
                ),
            ),
        ).encode()

        val messages = listOf(
            UserMessageUi(id = "u1", content = "第一轮：分析模块结构"),
            ThinkingMessageUi(id = "t1", content = "检查路由与壳层", isStreaming = false, elapsedSeconds = 5),
            ToolActivityMessageUi(
                id = "a1",
                toolName = "read_file",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "读取 /workspace/AppRoute.kt",
            ),
            AgentMessageUi(
                id = "m1",
                content = "分析完成。",
                usage = TokenUsageUi(stepCount = 2, llmMs = 4_000L, toolMs = 1_500L),
            ),
            UserMessageUi(id = "u1-supplement-1", content = "补充一句细节"),
            UserMessageUi(id = "u2", content = "第二轮：打包并交付 APK"),
            ToolActivityMessageUi(
                id = "a2",
                toolName = "write_file",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "写入 /workspace/SessionWorkbenchScreen.kt",
            ),
            ToolActivityMessageUi(
                id = "a3",
                toolName = "terminal",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "执行构建",
                command = "./gradlew assembleRelease",
            ),
            ToolActivityMessageUi(
                id = "a4",
                toolName = ImageGenToolCatalog.TOOL_NAME,
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "生成图片",
                command = imagePayload,
            ),
            ToolActivityMessageUi(
                id = "a5",
                toolName = PresentFilesToolCatalog.TOOL_NAME,
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "交付文件",
                command = presentPayload,
            ),
            AgentMessageUi(
                id = "m2",
                content = "已打包完成。",
                usage = TokenUsageUi(stepCount = 4, llmMs = 12_000L, toolMs = 8_000L),
            ),
        )

        val snapshot = buildSessionWorkbenchSnapshot("云科工作台重构", messages)

        assertEquals("云科工作台重构", snapshot.title)
        assertEquals(2, snapshot.roundCount)
        assertEquals(25_500L, snapshot.totalDurationMs)
        assertEquals(6, snapshot.totalStepCount)
        // Newest round appears first
        assertEquals(2, snapshot.rounds.first().roundNumber)
        assertEquals("u2", snapshot.rounds.first().userMessageId)
        assertEquals(2, snapshot.rounds.first().deliveredFileCount)
        assertEquals(4, snapshot.rounds.first().toolCallCount)
        assertEquals(1, snapshot.rounds.last().roundNumber)
        // Files & deliverables extracted cleanly
        assertEquals(2, snapshot.deliverableFiles.size)
        assertEquals("app-release.apk", snapshot.deliverableFiles.first().fileName)
        assertTrue(snapshot.sessionFiles.any { it.fileName == "SessionWorkbenchScreen.kt" && it.source == WorkbenchFileSource.EDITED })
        assertTrue(snapshot.sessionFiles.any { it.fileName == "AppRoute.kt" && it.source == WorkbenchFileSource.REFERENCED })
    }

    @Test
    fun durationFormattersProduceStableStrings() {
        assertEquals("00:00:00", formatWorkbenchTotalDuration(0L))
        assertEquals("00:18:42", formatWorkbenchTotalDuration((18 * 60 + 42) * 1000L))
        assertEquals("25.5 秒", formatRoundDuration(25_500L))
        assertEquals("9 分 12 秒", formatRoundDuration((9 * 60 + 12) * 1000L))
    }

    @Test
    fun fallbackDurationUsesThinkingSecondsWhenUsageTimingsAbsent() {
        val messages = listOf(
            UserMessageUi(id = "u1", content = "旧会话测试"),
            ThinkingMessageUi(id = "t1", content = "思考中", isStreaming = false, elapsedSeconds = 12),
            AgentMessageUi(id = "m1", content = "完成"),
        )
        val snapshot = buildSessionWorkbenchSnapshot("", messages)
        assertEquals("当前会话", snapshot.title)
        assertEquals(12_000L, snapshot.totalDurationMs)
        assertEquals(1, snapshot.rounds.single().steps.size)
        assertEquals("12.0 秒", snapshot.rounds.single().steps.single().durationLabel)
    }
}
