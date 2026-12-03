"""New-chat ownership and legacy visibility; complements the Room/Robolectric cases."""
import re
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
ETA = ROOT / "app/src/main/kotlin/io/github/mangi/eta"
APP = ETA / "ui/app"


def method(text, name):
    match = re.search(r"^    (?:private )?(?:suspend )?fun " + re.escape(name) + r"\(", text, re.M)
    if match is None:
        raise AssertionError(name)
    following = re.search(r"^    (?:private )?(?:suspend )?fun ", text[match.end():], re.M)
    end = match.end() + following.start() if following else len(text)
    return text[match.start():end]


class ExplicitConversationCreationContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = (APP / "AgentAppState.kt").read_text()
        cls.store = (APP / "AgentConversationStore.kt").read_text()
        cls.create = method(cls.source, "createConversation")
        cls.send = method(cls.source, "sendCurrentMessage")
        cls.prepared = method(cls.source, "startPreparedSend")
        cls.promote = method(cls.source, "promotePreparedConversation")
        cls.launch = method(cls.source, "launchConversationRun")

    def test_shared_new_action_opens_home_without_a_history_owner(self):
        root = (APP / "AgentAppRoot.kt").read_text()
        self.assertIn("agentState.createConversation()", method(root, "createConversation"))
        self.assertIn("onNewConversation = { createConversation() }", root)
        self.assertIn("selectedConversationId = null", self.create)
        self.assertIn("homeState = newDraftChatState()", self.create)
        self.assertIn("rejectConversationArchiveMutation(protectStoppingRun = false)", self.create)
        for side_effect in ("newConversationId()", "bindSubAgentDraft(", "updateConversation(",
                            "persistConversations(", "assignPendingFolder(", "conversationDrafts."):
            self.assertNotIn(side_effect, self.create)

    def test_new_invalidates_selection_and_retains_unbound_attachments(self):
        selected = self.create.index("selectedConversationId = null")
        for invalidation in ("conversationSelectionVersion += 1", "conversationSelectionJob?.cancel()",
                             "fileAttachmentOwnerVersion += 1"):
            self.assertLess(self.create.index(invalidation), selected)
        draft = method(self.source, "newDraftChatState")
        for attachment in ("images", "files", "mentions"):
            self.assertIn(f"unboundDraftAttachments.{attachment}", draft)

    def test_empty_send_returns_before_owner_work_but_all_supported_payloads_count(self):
        blank_guard = ("if (prompt.isBlank() && pendingImages.isEmpty() && "
                       "pendingFileReferences.isEmpty() && pendingMentions.isEmpty()) return")
        self.assertLess(self.send.index(blank_guard), self.send.index("ensureSubAgentConfigurationReady()"))
        self.assertLess(self.send.index("AgentFileReferencePolicy.canSend("), self.send.index("newConversationId()"))
        self.assertNotIn("bindSubAgentDraft(", self.send)
        self.assertNotIn("updateConversation(conversationId, homeState)", self.send)

    def test_async_media_failure_or_switch_does_not_activate_the_reserved_id(self):
        activation = self.send.index("admitted = startPreparedSend(")
        for check in ("stageChatImages(conversationId, pendingImages)", "selectedConversationId != sourceId",
                      "ownerVersion != fileAttachmentOwnerVersion", "selectionVersion != conversationSelectionVersion",
                      "staged.any { it == null }"):
            self.assertLess(self.send.index(check), activation)
        self.assertIn("if (!admitted && conversationId != sourceId)", self.send)

    def test_first_row_is_published_with_its_message_after_model_and_owner_checks(self):
        owner_ready = self.launch.index("prepareOwner?.invoke()")
        publish = self.launch.index("updateConversation(")
        self.assertLess(self.launch.index("runModel.supportsSpeechSynthesis"), owner_ready)
        self.assertLess(owner_ready, publish)
        self.assertLess(publish, self.launch.index("val initialPersistence = persistConversations()"))
        self.assertIn("+ taggedUserHistoryMessage", self.launch)
        self.assertIn("messages = runMessages", self.launch)
        self.assertLess(self.launch.index("bindPreparedUsageRun(runId, conversationId, state)"), publish)
        self.assertLess(self.prepared.index("val userMessage = UserMessageUi("), self.prepared.index("launchConversationRun("))
        self.assertIn("promotePreparedConversation(sourceId, conversationId)", self.prepared)
        self.assertLess(self.promote.index("if (!bindSubAgentDraft(id)) return false"),
                        self.promote.index("conversationDrafts.promote(id)"))
        self.assertIn("pendingNewConversationFolderId = selectedFolderId", self.create)
        self.assertLess(self.promote.index("assignPendingFolder(id)"), self.promote.index("selectedConversationId = id"))

    def test_legacy_candidates_are_presentation_only_and_require_local_evidence(self):
        visibility = method(self.source, "refreshConversationSummariesNow")
        persist = method(self.source, "persistConversations")
        detector = method(self.store, "legacyEmptyPlaceholderIds")
        self.assertIn(".filterNot { (id, state) -> isHiddenLegacyPlaceholder(id, state) }", visibility)
        self.assertIn("historyConversations = summaries", visibility)
        self.assertIn("selectedConversationId, conversationsById, conversationTitles", persist)
        self.assertNotIn("legacyEmptyPlaceholderIds", persist)
        for proof in ("localConversationId.matches(id)", "hasStoredDraft(drafts, id)", "hasLocalArchive()",
                      'local.readText() == "[]"', "cloudUsageJson == expected"):
            self.assertIn(proof, detector)
        self.assertIn("titles[conversation.id] = conversation.title", self.store)

    def test_dao_sql_excludes_raw_content_manual_names_and_uncertain_checkpoints(self):
        source = (ETA / "data/db/ConversationDao.kt").read_text()
        annotation = source.split("// Count raw rows", 1)[1].split("suspend fun legacyEmptyConversationCandidates", 1)[0]
        sql = "".join(re.findall(r'"([^"\n]+)"', annotation))
        with sqlite3.connect(":memory:") as db:
            db.executescript("""
                CREATE TABLE conversations (id TEXT, title TEXT DEFAULT '', folder_id TEXT DEFAULT '',
                    is_pinned INTEGER DEFAULT 0, has_completion_marker INTEGER DEFAULT 0,
                    history_json TEXT DEFAULT '[]', applied_runtime_run_ids_json TEXT DEFAULT '[]');
                CREATE TABLE conversation_messages (conversation_id TEXT, type TEXT);
                CREATE TABLE conversation_context_checkpoints (conversation_id TEXT, history_json TEXT, cloud_usage_json TEXT);
                INSERT INTO conversations (id) VALUES ('conv-empty'), ('conv-raw'), ('conv-summary'), ('archive-1'),
                    ('conv-no-checkpoint'), ('conv-used'), ('conv-legacy-history'), ('conv-intent'), ('conv-pin'), ('conv-folder');
                INSERT INTO conversations (id, title) VALUES ('conv-manual', '新对话');
                INSERT INTO conversation_context_checkpoints SELECT id, '[]', '{}' FROM conversations WHERE id <> 'conv-no-checkpoint';
                INSERT INTO conversation_messages VALUES ('conv-raw', 'new-type');
                UPDATE conversation_context_checkpoints SET history_json = '[1]' WHERE conversation_id = 'conv-summary';
                UPDATE conversations SET applied_runtime_run_ids_json = '[1]' WHERE id = 'conv-used';
                UPDATE conversations SET history_json = '[1]' WHERE id = 'conv-legacy-history';
                UPDATE conversations SET has_completion_marker = 1 WHERE id = 'conv-intent';
                UPDATE conversations SET is_pinned = 1 WHERE id = 'conv-pin';
                UPDATE conversations SET folder_id = 'folder' WHERE id = 'conv-folder';
            """)
            self.assertEqual([("conv-empty",)], db.execute(sql).fetchall())

    def test_deleting_last_visible_conversation_does_not_create_a_replacement(self):
        deletion = method(self.source, "deleteConversation")
        self.assertIn("!isHiddenLegacyPlaceholder(id, state)", deletion)
        self.assertIn("selectedConversationId = null", deletion)
        self.assertIn("homeState = newDraftChatState()", deletion)
        self.assertNotIn("newConversationId()", deletion)


if __name__ == "__main__":
    unittest.main()
