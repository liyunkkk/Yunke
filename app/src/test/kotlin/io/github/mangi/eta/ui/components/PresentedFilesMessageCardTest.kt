package io.github.mangi.eta.ui.components

import android.app.Application
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.deliverable.PresentFilesActivityPayload
import io.github.mangi.eta.agent.deliverable.PresentFilesToolCatalog
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresentedFilesMessageCardTest {
    @get:Rule val compose = createComposeRule()

    @Before fun initPreferences() {
        Prefs.initLocal(RuntimeEnvironment.getApplication())
    }

    @Test fun realTimelineAlignsCardsAfterTheirOwnAnswerAndBeforeEachFooter() {
        val firstName = "report.pdf"
        val secondName = "appendix.pdf"
        val answer = AgentMessageUi("assistant-first-2", "The first report is ready", renderMarkdown = false)
        val nextUser = UserMessageUi("user-second", "Send the appendix")
        val notice = SystemNoticeMessageUi("assistant-second-2", SystemNoticeCode.EmptyResult)
        val regenerated = mutableListOf<String>()
        val messages = listOf(
            UserMessageUi("user-first", "Send the report"),
            delivery("first-tool-1-file", firstName), answer,
            nextUser, delivery("second-tool-1-file", secondName), notice,
        )
        compose.setContent {
            MiuixTheme(colors = lightColorScheme()) {
                Box(Modifier.width(320.dp).fillMaxHeight().testTag("test-reading-column")) {
                    AgentConversationMessages(
                        visibleMessages = messages,
                        scrollState = rememberLazyListState(),
                        isStreaming = false,
                        bottomInset = 0.dp,
                        keepBottomAnchored = false,
                        onBottomAnchorChanged = {},
                        messageActionsEnabled = true,
                        onRegenerateMessage = { regenerated += it },
                    )
                }
            }
        }

        val reply = compose.onNodeWithText(answer.content).assertIsDisplayed()
        val firstCard = card(firstName).assertIsDisplayed()
        val secondCard = card(secondName).assertIsDisplayed()
        val firstFooter = footer(answer.id).assertIsDisplayed()
        val secondFooter = footer(notice.id).assertIsDisplayed()
        val nextPrompt = compose.onNodeWithText(nextUser.content).assertIsDisplayed()
        assertBelow(firstCard, reply)
        assertBelow(firstFooter, firstCard)
        assertBelow(nextPrompt, firstFooter)
        assertBelow(secondCard, nextPrompt)
        assertBelow(secondFooter, secondCard)
        val regenerate = RuntimeEnvironment.getApplication().getString(R.string.ui_regenerate_reply_84a7d9)
        for (ownerId in listOf(answer.id, notice.id)) {
            compose.onNode(hasContentDescription(regenerate) and hasAnyAncestor(hasTestTag("turn-footer:$ownerId")))
                .performClick()
        }
        assertEquals(listOf(answer.id, notice.id), regenerated)

        val column = compose.onNodeWithTag("test-reading-column").getUnclippedBoundsInRoot()
        val painted = firstCard.getUnclippedBoundsInRoot()
        assertEquals(reply.getUnclippedBoundsInRoot().left, painted.left)
        assertEquals(20.dp, painted.left - column.left)
        assertEquals(20.dp, column.right - painted.right)
        assertEquals(280.dp, painted.right - painted.left)
        assertTrue(painted.bottom - painted.top <= 96.dp)
    }

    @Test fun narrowCardFitsLongFilenameAndKeepsOriginalFileMenu() {
        val fileName = "yunke_release_arm64_file_cards_2026_12.pdf"
        val id = "files-tool-1-card"
        val message = mutableStateOf(delivery(id, fileName))
        compose.setContent {
            MiuixTheme(colors = lightColorScheme()) {
                MaterialTheme {
                    Box(Modifier.width(320.dp)) { PresentedFilesMessageCard(message.value) }
                }
            }
        }

        val title = filenameLayout(fileName)
        assertEquals(2, title.lineCount)
        assertFalse(title.hasVisualOverflow)
        assertEquals(fileName.length, title.getLineEnd(1, visibleEnd = true))
        compose.onNodeWithContentDescription("更多文件操作").performClick()
        compose.onNodeWithText("打开文件").assertIsDisplayed()
        compose.onNodeWithText("分享文件").assertIsDisplayed()
        compose.onNodeWithText("复制路径").performClick()
        compose.runOnIdle {
            val clipboard = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
            assertEquals("/sdcard/Download/$fileName", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }

        val oversized = "release_" + "extra_segment_".repeat(15) + "report.pdf"
        compose.runOnIdle { message.value = delivery(id, oversized) }
        val truncated = filenameLayout(oversized)
        assertEquals(2, truncated.lineCount)
        assertTrue(truncated.isLineEllipsized(1))
        compose.onNodeWithContentDescription("更多文件操作").assertIsDisplayed()
    }

    private fun filenameLayout(name: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(name, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun card(name: String) = compose.onNode(
        hasContentDescription("交付了 1 个文件") and hasAnyDescendant(hasText(name)),
        useUnmergedTree = true,
    )

    private fun footer(id: String) = compose.onNodeWithTag("turn-footer:$id", useUnmergedTree = true)

    private fun assertBelow(lower: SemanticsNodeInteraction, upper: SemanticsNodeInteraction) {
        assertTrue(lower.getUnclippedBoundsInRoot().top >= upper.getUnclippedBoundsInRoot().bottom)
    }

    private fun delivery(id: String, fileName: String) = ToolActivityMessageUi(
        id = id,
        toolName = PresentFilesToolCatalog.TOOL_NAME,
        status = ToolActivityStatusUi.Success,
        argumentsSummary = "Deliver files",
        command = PresentFilesActivityPayload(files = listOf(
            PresentFilesActivityPayload.PresentedFileItem(
                requestedPath = fileName,
                resolvedPath = "/sdcard/Download/$fileName",
                fileName = fileName,
                extension = "pdf",
                mimeType = "application/pdf",
                sizeBytes = 4096L,
                description = "Release notes",
            ),
        )).encode(),
    )
}
