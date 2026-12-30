"""No-SDK wiring/parameter contracts for the N1 top bar, Session Workbench, and global-default interactive mode.

Actual attached-node touches, persistence and live setting changes are exercised by
TopBarOverflowMenuInteractiveModeTest, InteractiveModePreferenceTest, and SessionWorkbenchModelTest.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[4]
SRC = ROOT / "app/src/main/kotlin/io/github/mangi/eta"


def read(path):
    return (SRC / path).read_text(encoding="utf-8")


def balanced(source, start):
    """Extract one balanced Kotlin argument list or block, ignoring string literals."""
    opening = source[start]
    closing = {"(": ")", "{": "}"}[opening]
    depth = 0
    quoted = False
    escaped = False
    for index in range(start, len(source)):
        char = source[index]
        if quoted:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == '"':
                quoted = False
            continue
        if char == '"':
            quoted = True
        elif char == opening:
            depth += 1
        elif char == closing:
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError("Unclosed Kotlin block or call")


class TopBarInteractiveModeContractTest(unittest.TestCase):
    def test_home_top_bar_uses_n1_dual_buttons_without_legacy_overflow_menu(self):
        shell = read("ui/app/AgentAppShell.kt")
        self.assertNotIn("TopBarOverflowMenu(", shell)
        self.assertNotIn("KimiWeb", shell)
        self.assertNotIn("kimiWeb", shell)
        self.assertIn("HomeTopBarActionButtons(", shell)
        self.assertIn('testTag("home-top-bar-new-conversation")', shell)
        self.assertIn('testTag("home-top-bar-workbench")', shell)
        self.assertIn("NewChatComposeIcon", shell)
        self.assertIn("SessionWorkbenchIcon", shell)
        self.assertIn("is AppRoute.SessionWorkbench ->", shell)

    def test_workbench_route_wires_browser_terminal_workspace_and_jump_to_message(self):
        root = read("ui/app/AgentAppRoot.kt")
        route = read("ui/navigation/AppRoute.kt")
        workbench = read("ui/screens/workbench/SessionWorkbenchScreen.kt")
        self.assertIn("data object SessionWorkbench : AppRoute", route)
        self.assertIn("onOpenWorkbench = { pushRoute(AppRoute.SessionWorkbench) }", root)
        self.assertIn("entry<AppRoute.SessionWorkbench>", root)
        self.assertIn("onOpenBrowser = { pushRoute(AppRoute.Browser) }", root)
        self.assertIn("onOpenTerminal = { pushRoute(AppRoute.Terminal) }", root)
        self.assertIn("onOpenWorkspaceScreen = { pushRoute(AppRoute.Workspace) }", root)
        for token in (
            'testTag = "workbench-top-browser"',
            'testTag = "workbench-top-terminal"',
            "WorkbenchTab.TRACE",
            "WorkbenchTab.FILES",
            "WorkbenchTab.PROGRESS",
            "WorkbenchTab.SUBAGENTS",
            "ConversationTodoRepository",
            "WorkspaceFileStore",
        ):
            self.assertIn(token, workbench)

    def test_preference_defaults_globally_enabled_and_stays_isolated_from_execution_surface(self):
        preference = read("config/InteractiveModePreference.kt")
        state = read("ui/components/InteractiveModePreferenceState.kt")
        self.assertIn("private val preferences: SharedPreferences? = Prefs.localAgentPreferences()", preference)
        self.assertIn("const val DEFAULT_ENABLED = true", preference)
        self.assertIn("val enabled: Boolean get() = read(preferences)", preference)
        self.assertIn("preferences?.getBoolean(PREF_KEY, DEFAULT_ENABLED) ?: DEFAULT_ENABLED", preference)
        self.assertEqual(1, preference.count("getBoolean("))
        self.assertEqual(1, preference.count("putBoolean("))
        setter_at = preference.index("fun setEnabled(")
        setter = balanced(preference, preference.index("{", setter_at))
        self.assertIn("preferences?.edit()?.putBoolean(PREF_KEY, enabled)?.apply()", setter)
        self.assertEqual(1, preference.count(".edit()"))
        self.assertNotIn(".edit()", preference[:setter_at])
        for source in (preference, state):
            code = re.sub(r"/\*.*?\*/|//[^\n]*", "", source, flags=re.S)
            for forbidden in ("AgentTaskSurface", "agent_task_surface", "migrate", "putString", "Prefs.putBoolean"):
                self.assertNotIn(forbidden, code)
        self.assertIn("key == null || key == PREF_KEY", preference)
        self.assertIn("preferences?.registerOnSharedPreferenceChangeListener(listener)", preference)
        self.assertIn("preferences?.unregisterOnSharedPreferenceChangeListener(listener)", preference)
        self.assertIn("closed.compareAndSet(false, true)", preference)
        self.assertIn("if (!closed.get()) onChanged(enabled)", preference)
        self.assertIn("main.removeCallbacks(refresh)", preference)
        self.assertIn("remember(preference) { mutableStateOf(preference.enabled) }", state)
        self.assertIn("DisposableEffect(preference)", state)
        self.assertIn("preference.observe { enabled.value = it }", state)
        self.assertIn("onDispose { observation.close() }", state)


if __name__ == "__main__":
    unittest.main()
