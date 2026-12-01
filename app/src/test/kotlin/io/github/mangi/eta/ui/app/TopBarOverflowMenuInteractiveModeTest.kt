package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import io.github.mangi.eta.agent.device.AgentTaskSurface
import io.github.mangi.eta.agent.device.AgentTaskSurfaceMode
import io.github.mangi.eta.config.InteractiveModePreference
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.navigation.AppRoute
import org.junit.After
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
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarOverflowMenuInteractiveModeTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var previousMode: AgentTaskSurfaceMode
    private lateinit var preferences: SharedPreferences
    private var previousInteractiveValue: Any? = null
    private var newConversationClicks = 0
    private var workbenchOpens = 0

    @Before fun seedBackgroundSetting() {
        Prefs.initLocal(RuntimeEnvironment.getApplication())
        preferences = requireNotNull(Prefs.localAgentPreferences())
        previousMode = AgentTaskSurface.stored()
        previousInteractiveValue = preferences.all[InteractiveModePreference.PREF_KEY]
        preferences.edit().remove(InteractiveModePreference.PREF_KEY).commit()
        AgentTaskSurface.save(AgentTaskSurfaceMode.BACKGROUND)
        newConversationClicks = 0
        workbenchOpens = 0
    }

    @After fun restoreSetting() {
        AgentTaskSurface.save(previousMode)
        val key = InteractiveModePreference.PREF_KEY
        val editor = preferences.edit()
        when (val value = previousInteractiveValue) {
            null -> editor.remove(key)
            is Boolean -> editor.putBoolean(key, value)
            is String -> editor.putString(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
        }
        editor.commit()
    }

    @Test fun homeTopBarShowsN1DualButtonsAndKeepsInteractiveModeDefaultEnabled() {
        renderHomeShell()
        newChatButton().assertIsDisplayed().assertHasClickAction()
        workbenchButton().assertIsDisplayed().assertHasClickAction()

        compose.runOnIdle {
            assertTrue(InteractiveModePreference.read(preferences))
            assertFalse(preferences.contains(InteractiveModePreference.PREF_KEY))
            assertEquals(AgentTaskSurfaceMode.BACKGROUND, AgentTaskSurface.stored())
        }

        newChatButton().performTouchInput { click() }
        workbenchButton().performTouchInput { click() }

        compose.runOnIdle {
            assertEquals(1, newConversationClicks)
            assertEquals(1, workbenchOpens)
            assertEquals(AgentTaskSurfaceMode.BACKGROUND, AgentTaskSurface.stored())
            assertTrue(InteractiveModePreference.read(preferences))
        }
    }

    private fun renderHomeShell() {
        compose.setContent {
            MiuixTheme(colors = lightColorScheme()) {
                MaterialTheme {
                    AgentAppShell(
                        currentRoute = AppRoute.Home,
                        isCurrentRoute = true,
                        conversationPaneState = null,
                        currentConversationTitle = "YUNKe",
                        isConversationPaneOpen = false,
                        onBack = {},
                        onOpenConversationPane = {},
                        onDismissConversationPane = {},
                        onSearchConversations = {},
                        onNewConversation = { newConversationClicks++ },
                        onOpenWorkbench = { workbenchOpens++ },
                        onOpenTerminal = {},
                        onOpenBrowser = {},
                        onOpenWorkspace = {},
                        onSelectConversation = {},
                        onConversationRename = {},
                        onConversationDelete = {},
                        onOpenUsageStats = {},
                        onOpenSkills = {},
                        onOpenPermissions = {},
                        onOpenSettings = {},
                        onOpenModelProviders = {},
                    ) {}
                }
            }
        }
    }

    private fun newChatButton() = compose.onNodeWithTag("home-top-bar-new-conversation")
    private fun workbenchButton() = compose.onNodeWithTag("home-top-bar-workbench")
}
