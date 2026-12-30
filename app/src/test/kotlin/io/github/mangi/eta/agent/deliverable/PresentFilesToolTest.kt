package io.github.mangi.eta.agent.deliverable

import io.github.mangi.eta.ui.components.AgentTimelineEntry
import io.github.mangi.eta.ui.components.isDirectChatImageSource
import io.github.mangi.eta.ui.components.toTimelineEntries
import io.github.mangi.eta.ui.markdown.supportedDocumentImageSource
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentFilesToolTest {

    @Test
    fun `payload encodes and decodes round-trip`() {
        val original = PresentFilesActivityPayload(
            files = listOf(
                PresentFilesActivityPayload.PresentedFileItem(
                    requestedPath = "Yunke/产物/app-release.apk",
                    resolvedPath = "/storage/emulated/0/Download/DSH worker/Yunke/产物/app-release.apk",
                    fileName = "app-release.apk",
                    extension = "apk",
                    mimeType = "application/vnd.android.package-archive",
                    sizeBytes = 26_966_902L,
                    description = "最新 Release APK",
                    isImage = false,
                ),
            ),
        )
        val encoded = original.encode()
        val decoded = PresentFilesActivityPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `initialFromArguments parses files and image flag`() {
        val args = """
            {
              "files": [
                {"path": "/sdcard/Download/preview.png", "description": "方案对比图"},
                {"path": "/workspace/build/app-release.apk", "description": "构建包"}
              ]
            }
        """.trimIndent()
        val payload = PresentFilesActivityPayload.initialFromArguments(args)
        assertNotNull(payload)
        assertEquals(2, payload!!.files.size)
        assertEquals("preview.png", payload.files[0].fileName)
        assertTrue(payload.files[0].isImage)
        assertEquals("app-release.apk", payload.files[1].fileName)
        assertFalse(payload.files[1].isImage)
    }

    @Test
    fun `formatDeliverableFileSize formats bytes cleanly`() {
        assertEquals("", formatDeliverableFileSize(0L))
        assertEquals("512 B", formatDeliverableFileSize(512L))
        assertEquals("2.5 KB", formatDeliverableFileSize(2560L))
        assertEquals("25.72 MB", formatDeliverableFileSize(26_966_902L))
    }

    @Test
    fun `supportedDocumentImageSource and direct image check accept minis and relative images`() {
        assertTrue(supportedDocumentImageSource("/sdcard/Download/preview.png"))
        assertTrue(supportedDocumentImageSource("minis://workspace/preview.webp"))
        assertTrue(supportedDocumentImageSource("Download/EtaWorker/LumiBooks/board.png"))
        assertTrue(isDirectChatImageSource("Download/EtaWorker/LumiBooks/board.jpg"))
        assertFalse(supportedDocumentImageSource("Download/EtaWorker/notes.md"))
        assertFalse(isDirectChatImageSource("Download/EtaWorker/app-release.apk"))
    }

    @Test
    fun `toTimelineEntries keeps present_files outside WorkProcess`() {
        val entries = listOf(
            UserMessageUi(id = "u1", content = "帮我构建"),
            ThinkingMessageUi(id = "t1", content = "分析中", isStreaming = false),
            ToolActivityMessageUi(
                id = "tool-shell",
                toolName = "terminal",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "运行构建",
            ),
            AgentMessageUi(id = "a1", content = "已完成构建"),
            ToolActivityMessageUi(
                id = "tool-present",
                toolName = PresentFilesToolCatalog.TOOL_NAME,
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "交付文件",
            ),
        ).toTimelineEntries()

        // u1 -> Message, (t1 + tool-shell) -> WorkProcess, a1 -> Message, tool-present -> standalone Message
        assertEquals(4, entries.size)
        assertTrue(entries[1] is AgentTimelineEntry.WorkProcess)
        val last = entries[3] as AgentTimelineEntry.Message
        assertEquals("tool-present", last.message.id)
    }
}
