package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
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
@Config(application = Application::class, sdk = [36], qualifiers = "w480dp-h1200dp-" + "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TurnOutlineHandleTest {
    @get:Rule val compose = createComposeRule()

    private val messages = (1..4).map { index ->
        UserMessageUi(id = "user-$index", content = "Question $index\n" + "Reading history\n".repeat(20))
    }
    private val entries = messages.map { AgentTimelineEntry.Message(it) }
    private val ticks = buildTurnTicks(entries)
    private val enoughTurns = mutableStateOf(false)
    private val outlineOpen = mutableStateOf(false)
    private lateinit var bodyList: LazyListState
    private var selectedId: String? = null
    private var jumpToLatestCalls = 0

    @Before fun init() {
        Prefs.initLocal(RuntimeEnvironment.getApplication())
    }

    @Test fun handleStaysShortWhileScrollingAndDoesNotChangeBodyWidth() {
        show()
        handle().assertDoesNotExist()
        val fullWidth = compose.runOnIdle { bodyList.layoutInfo.viewportSize.width }
        assertEquals(compose.onRoot().fetchSemanticsNode().size.width, fullWidth)

        compose.runOnIdle { enoughTurns.value = true }
        val idle = handle().assertWidthIsEqualTo(20.dp).assertHeightIsEqualTo(56.dp)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(fullWidth.toFloat(), idle.right, 0.01f)
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.30f) }
        assertTrue(compose.runOnIdle { bodyList.canScrollBackward })
        assertEquals(idle, handle().fetchSemanticsNode().boundsInRoot)
        assertEquals(fullWidth, compose.runOnIdle { bodyList.layoutInfo.viewportSize.width })
        compose.onNodeWithText("对话时间线目录").assertDoesNotExist()

        compose.runOnIdle { enoughTurns.value = false }
        handle().assertDoesNotExist()
        assertEquals(fullWidth, compose.runOnIdle { bodyList.layoutInfo.viewportSize.width })
    }

    @Test fun tapOpensExistingOutlineWhileDraggingDoesNot() {
        enoughTurns.value = true
        show()
        handle().assertHasClickAction().performTouchInput { swipeUp() }
        compose.onNodeWithText("对话时间线目录").assertDoesNotExist()

        handle().performTouchInput { click() }
        compose.onNodeWithText("对话时间线目录").assertIsDisplayed()
        compose.onNode(hasText("#2") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals("user-2", selectedId) }

        handle().performClick() // The same action is available through accessibility semantics.
        compose.onNode(hasText("回底") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(1, jumpToLatestCalls) }
    }

    private fun handle() = compose.onNodeWithContentDescription(
        RuntimeEnvironment.getApplication().getString(R.string.chat_open_turn_outline),
    )

    private fun show() = compose.setContent {
        MiuixTheme(colors = lightColorScheme()) {
            val scroll = rememberLazyListState()
            val openOutline: () -> Unit = { outlineOpen.value = true }
            SideEffect { bodyList = scroll }
            AgentChatScaffold(
                visibleMessages = messages, timelineEntries = entries, hasMessages = true,
                scrollState = scroll, input = "", modelPickerState = AgentModelPickerUiState(),
                history = emptyList(), autoCompressEnabled = false, isStreaming = false,
                reasoningEffort = ReasoningEffort.MEDIUM, availableReasoningEfforts = emptyList(),
                pendingImages = emptyList(), pendingFileReferences = emptyList(), messageEdit = null,
                showEmptySuggestions = false, keepBottomAnchored = false, onBottomAnchorChanged = {},
                turnTicks = if (enoughTurns.value) ticks else ticks.take(2),
                onOpenTickOutline = openOutline.takeUnless { outlineOpen.value },
                onSubmit = {}, onReasoningEffortChange = {}, onModelSelected = { _, _ -> },
                onStop = {}, onAttachImage = {}, onAttachVideo = {}, onRemoveImage = {},
                onAttachFiles = {}, onAttachFolder = {}, onAttachFilePath = {}, onRemoveFileReference = {},
                onEditMessage = {}, onCancelMessageEdit = {}, onDeleteMessage = {}, onRegenerateMessage = {},
                onSuggestionClick = {}, onRunTraceClick = {}, onOpenBrowser = {}, onEditAssistant = {},
                currentBrowserMessageId = null,
            )
            if (outlineOpen.value) {
                TurnTimelineOutlineSheet(
                    ticks = ticks,
                    activeTurnIndex = 1,
                    onSelectTick = { selectedId = it.firstUserMessageId },
                    onJumpToBottom = { jumpToLatestCalls++ },
                    onDismiss = { outlineOpen.value = false },
                )
            }
        }
    }
}
