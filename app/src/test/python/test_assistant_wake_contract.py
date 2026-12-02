"""External wake path contracts for the assistant overlay.

Covers the three defects that made `ENTRY_MODE=input` unreachable from automation:
1. the overlay service was a plain background service, so any background wake failed;
2. the fresh-entry coalesce branch and the active-run branch dropped the explicit mode;
3. there was no exported entry point that forwarded the extras at all.

Runtime behaviour is covered by AssistantWakeContractTest (Kotlin); these checks only
pin the wiring that the runtime tests cannot observe.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "app/src/main"
KOTLIN = MAIN / "kotlin/io/github/mangi/eta"
SERVICE = KOTLIN / "agent/voice/EtaAssistantOverlayService.kt"
RECEIVER = KOTLIN / "agent/voice/EtaAssistantWakeReceiver.kt"


class AssistantWakeContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.service = SERVICE.read_text(encoding="utf-8")
        cls.receiver = RECEIVER.read_text(encoding="utf-8")
        cls.manifest = (MAIN / "AndroidManifest.xml").read_text(encoding="utf-8")

    def test_overlay_service_is_special_use_foreground_capable(self):
        block = re.search(
            r'<service\s+android:name="\.agent\.voice\.EtaAssistantOverlayService"(.*?)/>',
            self.manifest,
            re.S,
        )
        self.assertIsNotNone(block)
        service = block.group(1)
        # Still not externally startable: only the receiver may wake it.
        self.assertIn('android:exported="false"', service)
        self.assertIn('android:foregroundServiceType="specialUse"', service)
        self.assertIn("PROPERTY_SPECIAL_USE_FGS_SUBTYPE", service)
        self.assertIn('android.permission.FOREGROUND_SERVICE_SPECIAL_USE"', self.manifest)

    def test_service_promotes_itself_to_foreground_before_showing_any_window(self):
        self.assertIn("private fun ensureForeground()", self.service)
        self.assertIn("ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE", self.service)
        # Promotion must happen on create and on every start command, before showEntry().
        create = self.service.split("override fun onCreate()", 1)[1].split("override fun onStartCommand", 1)[0]
        self.assertIn("ensureForeground()", create)
        start = self.service.split("override fun onStartCommand", 1)[1].split("override fun onBind", 1)[0]
        self.assertIn("ensureForeground()", start)
        self.assertLess(start.index("ensureForeground()"), start.index("showEntry()"))
        # A rejected promotion must not leave a startForegroundService that kills the process.
        self.assertIn("foregroundRejected", self.service)
        self.assertIn("if (activeService?.foregroundRejected == true)", self.service)

    def test_foreground_notification_is_dropped_when_nothing_needs_it(self):
        self.assertIn("private fun syncForegroundState()", self.service)
        sync = self.service.split("private fun syncForegroundState()", 1)[1].split("\n    }", 1)[0]
        self.assertIn("windowView != null", sync)
        self.assertIn("detachingWindowView != null", sync)
        self.assertIn("activeRunId != null", sync)
        self.assertIn("stopForeground(STOP_FOREGROUND_REMOVE)", sync)
        # Every window-detach funnel must re-evaluate the foreground requirement.
        detach = self.service.split("private fun finishWindowDetach", 1)[1].split("private fun syncForegroundState", 1)[0]
        self.assertIn("syncForegroundState()", detach)

    def test_explicit_entry_mode_is_consumed_on_every_wake_and_never_leaks(self):
        self.assertIn("internal fun normalizeEntryMode(raw: String?): String?", self.service)
        self.assertIn("ENTRY_MODE_VOICE -> ENTRY_MODE_VOICE", self.service)
        self.assertIn("ENTRY_MODE_INPUT -> ENTRY_MODE_INPUT", self.service)
        self.assertIn("else -> null", self.service)
        show = self.service.split("private fun showEntry()", 1)[1].split("private fun applyExplicitEntryMode", 1)[0]
        # The coalesce branch and the active-run branch must both consume the mode.
        self.assertIn("applyExplicitEntryMode(pendingEntryMode, pendingSoftInput)", show)
        self.assertEqual(2, show.count("applyExplicitEntryMode("))
        for branch in ("isFreshVisibleEntry()", "activeRunId != null"):
            self.assertIn(branch, show)
        # Both early returns clear the pending fields so a later unrelated wake stays clean.
        self.assertGreaterEqual(show.count("pendingEntryMode = null"), 3)
        self.assertGreaterEqual(show.count("pendingSoftInput = false"), 3)
        # input must be applied without consulting the microphone permission.
        soft = self.service.split("private fun applyExplicitEntryMode", 1)[1].split("private fun ensureForeground", 1)[0]
        input_branch = soft.split("ENTRY_MODE_INPUT ->", 1)[1].split("ENTRY_MODE_VOICE ->", 1)[0]
        self.assertIn("entryInVoiceMode = false", input_branch)
        self.assertIn("showKeyboard()", input_branch)
        self.assertNotIn("RECORD_AUDIO", input_branch)

    def test_receiver_is_the_only_exported_wake_entry_and_forwards_whitelisted_extras(self):
        block = re.search(
            r'<receiver\s+android:name="\.agent\.voice\.EtaAssistantWakeReceiver"(.*?)</receiver>',
            self.manifest,
            re.S,
        )
        self.assertIsNotNone(block)
        receiver_block = block.group(1)
        self.assertIn('android:exported="true"', receiver_block)
        self.assertIn('<action android:name="io.github.mangi.eta.agent.voice.WAKE" />', receiver_block)
        self.assertIn('const val ACTION_WAKE = "io.github.mangi.eta.agent.voice.WAKE"', self.receiver)
        self.assertIn("EtaAssistantOverlayService.normalizeEntryMode(", self.receiver)
        self.assertIn("EtaAssistantOverlayService.requestWake(", self.receiver)
        self.assertIn("EXTRA_ENTRY_MODE", self.receiver)
        self.assertIn("EXTRA_SOFT_INPUT", self.receiver)
        # The receiver must never hold UI state or start the service directly.
        for forbidden in ("startService(", "startForegroundService(", "WindowManager", "ComposeView"):
            self.assertNotIn(forbidden, self.receiver)

    def test_request_wake_uses_the_foreground_service_channel(self):
        wake = self.service.split("fun requestWake(", 1)[1].split("fun isServiceActive()", 1)[0]
        self.assertIn("app.startForegroundService(intent)", wake)
        self.assertIn("app.startService(intent)", wake)
        self.assertIn("normalizeEntryMode(entryMode)", wake)
        # Old plain-start helper must delegate instead of starting on its own.
        show = self.service.split("fun show(context: Context, softInput: Boolean = false)", 1)[1]
        self.assertIn("requestWake(context = context, softInput = softInput)", show.split("}", 1)[0])
        self.assertNotIn("startService(", show.split("}", 1)[0])

    def test_assist_activity_forwards_entry_mode_instead_of_always_opening_the_session(self):
        source = (KOTLIN / "agent/voice/EtaVoiceInteractionService.kt").read_text(encoding="utf-8")
        activity = source.split("class EtaVoiceAssistActivity", 1)[1]
        self.assertIn("EtaAssistantOverlayService.normalizeEntryMode(", activity)
        self.assertIn("EtaAssistantOverlayService.requestWake(", activity)
        self.assertIn("EtaVoiceInteractionService.requestSession()", activity)
        self.assertLess(
            activity.index("EtaAssistantOverlayService.requestWake("),
            activity.index("EtaVoiceInteractionService.requestSession()"),
        )


if __name__ == "__main__":
    unittest.main()
