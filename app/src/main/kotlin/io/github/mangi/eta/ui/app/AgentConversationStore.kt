package io.github.mangi.eta.ui.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import androidx.room.withTransaction
import io.github.mangi.eta.ui.model.CloudUsageReceiptCodec
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.AgentCompactionArchive
import io.github.mangi.eta.agent.model.AgentContextCompactor
import io.github.mangi.eta.agent.model.AgentTurnIdentity
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.agent.model.ConversationCheckpointTooLargeException
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.ConversationContextCheckpointEntity
import io.github.mangi.eta.data.db.ConversationFolderEntity
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationDao
import io.github.mangi.eta.data.db.ConversationMetadata
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.ConversationStateEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.toDomain
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.ConversationFolderUi
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.ContextCompactedMessageUi
import io.github.mangi.eta.ui.model.ErrorReconnectMessageUi
import io.github.mangi.eta.ui.model.ErrorReconnectStatus
import io.github.mangi.eta.ui.model.ConversationTokenUsageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ModelRetryInfoUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.UsageTimingsJson
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.AgentQuestionMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.isSteerSupplement
import io.github.mangi.eta.ui.model.attachUserImageSources
import io.github.mangi.eta.ui.model.decodeUserMessageImages
import io.github.mangi.eta.ui.model.encodeUserMessageImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject

internal object AgentConversationStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    data class Snapshot(
        val selectedConversationId: String?,
        val conversationsById: Map<String, AgentChatHomeUiState>,
        val titles: Map<String, String>,
        val updatedAt: Map<String, Long>,
        val createdAt: Map<String, Long> = emptyMap(),
        val folderIds: Map<String, String> = emptyMap(),
        val pinnedIds: Set<String> = emptySet(),
        val completionMarkerIds: Set<String> = emptySet(),
        val folders: List<ConversationFolderUi> = emptyList(),
        val projectIds: Map<String, String> = emptyMap(),
        // 项目列表只读加载：全量保存不替换项目表，增删改走 ProjectRepository。
        val projects: List<Project> = emptyList(),
        val legacyEmptyPlaceholderIds: Set<String> = emptySet(),
    )

    /** 启动或重载会话快照时的初始选区策略（移植上游 c2c3a306）。 */
    sealed interface InitialSelection {
        /**
         * 恢复库中持久化的上次选中会话。选区行不存在代表退出前停在主动新建的
         * 空白对话，保持空白；选区指向已删除/旧占位会话时回退最近一条（YuNke 原行为）。
         */
        data object Persisted : InitialSelection

        /** 直接进入空白新对话，跳过历史会话正文与上下文反序列化。 */
        data object Blank : InitialSelection

        /** 恢复指定会话（用于系统后台回收重建），不存在时回到空白新对话。 */
        data class Specific(val conversationId: String) : InitialSelection
    }

    private val saveMutex = Mutex()

    fun load(
        context: Context,
        selectedOnly: Boolean = false,
        initialSelection: InitialSelection = InitialSelection.Persisted,
    ): Snapshot =
        runBlocking(Dispatchers.IO) {
            EtaDatabase.get(context.applicationContext).withTransaction {
                loadSnapshot(context.applicationContext, selectedOnly, initialSelection)
            }
        }

    data class AssistantConversationData(
        val conversationId: String,
        val title: String,
        val messages: List<AgentChatMessageUi>,
        val history: List<AgentModelClient.ConversationMessage>,
        val updatedAt: Long = 0L,
    )

    suspend fun loadAssistantConversation(context: Context, conversationId: String? = null): AssistantConversationData? {
        val dao = EtaDatabase.get(context.applicationContext).conversationDao()
        val targetId = conversationId
            ?: dao.state()?.selectedConversationId
            ?: dao.conversationsPage(limit = 1, offset = 0).firstOrNull()?.id
            ?: return null
        val metadata = dao.conversationEntity(targetId) ?: return null
        val messageEntities = buildList {
            var offset = 0
            while (true) {
                val page = dao.messagesPage(
                    conversationId = targetId,
                    limit = MESSAGE_LOAD_PAGE_SIZE,
                    offset = offset,
                )
                addAll(page)
                if (page.size < MESSAGE_LOAD_PAGE_SIZE) break
                offset += page.size
            }
        }.sortedBy { it.sortIndex }
        val messages = messageEntities.mapNotNull { it.toMessageOrNull() }.distinctBy { it.id }
        val history = AgentConversationCodec.decodeTranscript(dao.contextCheckpoint(targetId)?.historyJson)
            .ifEmpty { messageEntities.toLegacyHistory() }
        return AssistantConversationData(
            conversationId = targetId,
            title = metadata.title.takeUnless { it == LEGACY_UNNAMED_TITLE }.orEmpty(),
            messages = messages,
            history = history,
            updatedAt = metadata.updatedAt,
        )
    }

    suspend fun saveAssistantConversation(
        context: Context,
        conversationId: String,
        title: String,
        messages: List<AgentChatMessageUi>,
        history: List<AgentModelClient.ConversationMessage>,
    ) {
        val appContext = context.applicationContext
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                val dao = EtaDatabase.get(appContext).conversationDao()
                val now = System.currentTimeMillis()
                val existing = dao.conversationEntity(conversationId)
                val conversationEntity = ConversationEntity(
                    id = conversationId,
                    title = title.ifBlank { existing?.title.orEmpty() },
                    thinkingEnabled = existing?.thinkingEnabled ?: false,
                    reasoningEffort = existing?.reasoningEffort ?: ReasoningEffort.DEFAULT.wireValue,
                    appliedRuntimeRunIdsJson = existing?.appliedRuntimeRunIdsJson ?: "[]",
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
                val messageEntities = messages.distinctBy { it.id }
                    .mapIndexedNotNull { index, msg -> msg.toEntityOrNull(conversationId, index) }
                val checkpoint = ConversationContextCheckpointEntity(
                    conversationId = conversationId,
                    historyJson = encodeCheckpoint(history),
                )
                dao.upsertConversation(conversationEntity, messageEntities, checkpoint)
                dao.insertState(ConversationStateEntity(selectedConversationId = conversationId))
            }
        }
    }

    suspend fun selectConversation(context: Context, conversationId: String) {
        withContext(Dispatchers.IO) {
            EtaDatabase.get(context.applicationContext).conversationDao()
                .insertState(ConversationStateEntity(selectedConversationId = conversationId))
        }
    }

    suspend fun loadRecentConversations(context: Context, limit: Int = 30): List<ConversationMetadata> =
        withContext(Dispatchers.IO) {
            EtaDatabase.get(context.applicationContext).conversationDao()
                .conversationsPage(limit = limit, offset = 0)
        }

    /**
     * 浮窗与本体同进程但不同状态所有者（Service vs Activity ViewModel）。
     * 浮窗改库后自增它，本体在组合里读这个快照值即可立刻对齐，
     * 不必依赖 ON_RESUME —— 浮窗是 overlay，不改变 Activity 生命周期。
     */
    var externalRevision by mutableStateOf(0)
        internal set

    /** 库里现存会话 id：本体用它和内存快照做差集，判断浮窗是否在外部改过库。 */
    suspend fun conversationIds(context: Context): List<String> =
        withContext(Dispatchers.IO) {
            EtaDatabase.get(context.applicationContext).conversationDao().conversationIds()
        }

    /** 删除单个会话：只摘掉这一条，不做全量重写，避免与本体内存快照互相覆盖。 */
    suspend fun deleteConversation(context: Context, conversationId: String) {
        val appContext = context.applicationContext
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                EtaDatabase.get(appContext).conversationDao()
                    .deleteConversationCascade(conversationId)
            }
        }
    }

    suspend fun save(
        context: Context,
        selectedConversationId: String?,
        conversationsById: Map<String, AgentChatHomeUiState>,
        titles: Map<String, String>,
        updatedAt: Map<String, Long>,
        folderIds: Map<String, String> = emptyMap(),
        pinnedIds: Set<String> = emptySet(),
        completionMarkerIds: Set<String> = emptySet(),
        folders: List<ConversationFolderUi> = emptyList(),
        projectIds: Map<String, String> = emptyMap(),
    ) {
        val appContext = context.applicationContext
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                val sorted = conversationsById.entries
                    .sortedByDescending { (id, _) -> updatedAt[id] ?: 0L }

                val storedIds = sorted.mapTo(mutableSetOf()) { it.key }
                // selectedConversationId == null 代表用户主动停在未落盘的新建空对话；
                // 清空 conversation_state 而非回写最近历史会话，才能记住空对话选区。
                val selected = selectedConversationId?.takeIf { it in storedIds }
                val now = System.currentTimeMillis()
                val conversations = sorted.map { (id, state) ->
                    ConversationEntity(
                        id = id,
                        title = titles[id].orEmpty(),
                        thinkingEnabled = state.reasoningEffort.enablesReasoning,
                        reasoningEffort = state.reasoningEffort.wireValue,
                        appliedRuntimeRunIdsJson = json.encodeToString(state.appliedRuntimeRunIds),
                        createdAt = updatedAt[id] ?: now,
                        updatedAt = updatedAt[id] ?: now,
                        folderId = folderIds[id].orEmpty(),
                        isPinned = id in pinnedIds,
                        hasCompletionMarker = id in completionMarkerIds,
                        providerId = state.providerId,
                        modelId = state.modelId,
                        assistantId = state.assistantId,
                        projectId = projectIds[id],
                    )
                }
                val database = EtaDatabase.get(appContext)
                val dao = database.conversationDao()
                // Keep the existing all-or-nothing snapshot contract, but encode/write one
                // conversation and one message page at a time instead of materializing
                // every entity and every checkpoint JSON before starting the transaction.
                database.withTransaction {
                    val existing = dao.conversations().associateBy { it.id }
                    require(sorted.all { (id, state) -> state.conversationContentLoaded || id in existing }) {
                        "Cannot save a new conversation without loaded content"
                    }
                    existing.keys.filterNot { it in storedIds }.forEach { id ->
                        dao.deleteConversation(id)
                        conversationHistoryFile(appContext, id).delete()
                    }
                    val metadata = conversations.map { row ->
                        row.copy(createdAt = existing[row.id]?.createdAt ?: row.createdAt)
                    }
                    dao.insertMissingConversations(metadata)
                    dao.updateConversationMetadata(metadata.map { row ->
                        // 命名参数构造：字段增减时位置参数会静默错位（projectId 防清空靠这里）。
                        ConversationMetadata(
                            id = row.id,
                            title = row.title,
                            thinkingEnabled = row.thinkingEnabled,
                            reasoningEffort = row.reasoningEffort,
                            appliedRuntimeRunIdsJson = row.appliedRuntimeRunIdsJson,
                            createdAt = row.createdAt,
                            updatedAt = row.updatedAt,
                            folderId = row.folderId,
                            isPinned = row.isPinned,
                            hasCompletionMarker = row.hasCompletionMarker,
                            providerId = row.providerId,
                            modelId = row.modelId,
                            assistantId = row.assistantId,
                            projectId = row.projectId,
                        )
                    })
                    dao.deleteState()
                    for ((conversationId, state) in sorted) {
                        if (!state.conversationContentLoaded) continue
                        dao.deleteMessagesForConversation(conversationId)
                        dao.deleteContextCheckpoint(conversationId)
                        val pages = state.messages.asSequence()
                            .mapIndexedNotNull { index, message -> message.toEntityOrNull(conversationId, index) }
                            .chunked(MESSAGE_LOAD_PAGE_SIZE)
                        for (page in pages) dao.insertMessages(page)
                        // Empty imports have no local transcript. A metadata save must not give
                        // them the same on-disk signature as a historical system placeholder.
                        if (state.history.isNotEmpty() || conversationHistoryFile(appContext, conversationId).isFile) {
                            writeConversationHistory(appContext, conversationId, state.history)
                        }
                        val encodedHistory = encodeCheckpoint(state.history)
                        dao.insertContextCheckpoints(listOf(ConversationContextCheckpointEntity(
                            conversationId = conversationId,
                            historyJson = encodedHistory,
                            cloudUsageJson = CloudUsageReceiptCodec.encode(
                                conversationId, state.providerId, state.modelId, encodedHistory,
                                state.livePromptTokens.takeUnless { state.livePromptIsProjected },
                                state.cloudHistoryTokens, state.cloudRequestOverheadTokens,
                                state.contextHasStarted, state.contextAwaitingReceipt, state.cloudRouteSignature,
                                state.cloudReceiptRequestId,
                            ),
                        )))
                    }
                    selected?.let { dao.insertState(ConversationStateEntity(selectedConversationId = it)) }
                    dao.replaceFolders(
                        folders.mapIndexed { index, folder ->
                            ConversationFolderEntity(
                                id = folder.id,
                                name = folder.name,
                                sortIndex = folder.sortIndex.takeIf { it > 0 } ?: index,
                                createdAt = now,
                            )
                        },
                    )
                }
            }
        }
    }

    fun searchStoredConversation(
        context: Context, id: String, title: String, updatedAt: Long, query: String,
        unnamedTitle: String, roles: io.github.mangi.eta.ui.model.MessageSearchRoleLabels,
    ): List<io.github.mangi.eta.ui.model.MessageSearchHit> = runBlocking(Dispatchers.IO) {
        if (query.isBlank()) return@runBlocking emptyList()
        val database = EtaDatabase.get(context.applicationContext)
        database.withTransaction {
        val dao = database.conversationDao()
        buildList {
            var offset = 0
            while (true) {
                val page = dao.searchablePage(id, MESSAGE_LOAD_PAGE_SIZE, offset)
                val state = AgentChatHomeUiState(messages = page.mapNotNull { it.asMessageEntity().toMessageOrNull() },
                    input = "", isStreaming = false, thinkingEnabled = false)
                addAll(io.github.mangi.eta.ui.model.searchConversationMessages(
                    mapOf(id to state), mapOf(id to title), mapOf(id to updatedAt), query, unnamedTitle, roles))
                if (page.size < MESSAGE_LOAD_PAGE_SIZE) break
                offset += page.size
            }
        }
        }
    }

    fun unloadedPreview(state: AgentChatHomeUiState): AgentChatHomeUiState {
        val preview = when (val last = state.messages.lastOrNull()) {
            is UserMessageUi -> last.copy(content = last.content.take(2048), images = emptyList(),
                imageSources = emptyList(), imageIsVideo = emptyList(), imageDurationsMs = emptyList())
            is AgentMessageUi -> last.copy(content = last.content.take(2048))
            is ThinkingMessageUi -> last.copy(content = "")
            is ToolActivityMessageUi -> last.copy(command = null, resultSummary = null, argumentsSummary = "")
            is SystemNoticeMessageUi -> last.copy(detail = null)
            else -> null
        }
        return state.copy(messages = listOfNotNull(preview), history = emptyList(), conversationContentLoaded = false,
            childContexts = emptyList(), childContextRunId = "", selectedContextTaskId = null)
    }


    private fun conversationHistoryFile(context: Context, id: String): File {
        val safe = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        return File(File(context.filesDir, "conversation-history"), "$safe.json")
    }

    /** Room 列仍受游标窗口限制。模型下一次要发的历史写在文件里，避免重新打开后又被截短。 */
    private fun writeConversationHistory(
        context: Context,
        id: String,
        history: List<AgentModelClient.ConversationMessage>,
    ) {
        if (id.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) return
        val file = conversationHistoryFile(context, id)
        file.parentFile?.mkdirs()
        val encoded = AgentConversationCodec.encodeTranscriptForTransfer(history)
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun readConversationHistory(
        context: Context,
        id: String,
    ): List<AgentModelClient.ConversationMessage>? {
        val file = conversationHistoryFile(context, id)
        if (!file.isFile) return null
        val decoded = AgentConversationCodec.decodeTranscript(file.readText(Charsets.UTF_8))
        return decoded.takeIf { it.isNotEmpty() }
    }

    /**
     * 只有"受保护回合本身超过容量上限"才允许放弃保护重编：那时保留保护只会让整轮写不进去。
     * OOM、序列化故障等其它异常必须上抛——过去一律 catch 会把它们也当成容量问题，
     * 于是清掉全部 turnId 再编一次，保护静默失效、前缀消息被悄悄丢掉。
     */
    private fun encodeCheckpoint(history: List<AgentModelClient.ConversationMessage>): String =
        try {
            AgentConversationCodec.encodeConversationCheckpoint(history)
        } catch (tooLarge: ConversationCheckpointTooLargeException) {
            AndroidAgentLogger.warn(
                "Conversation checkpoint exceeded its cap with ${history.size} messages; " +
                    "retrying without turn protection"
            )
            // Do not retry OOM by allocating another full list: only the capacity case lands here.
            AgentConversationCodec.encodeConversationCheckpoint(history.map { it.copy(turnId = "") })
        }

    suspend fun questionConversationIds(context: Context): List<String> =
        EtaDatabase.get(context.applicationContext).conversationDao().questionConversationIds()

    fun loadConversation(context: Context, id: String): AgentChatHomeUiState? = runBlocking(Dispatchers.IO) {
        val database = EtaDatabase.get(context.applicationContext)
        database.withTransaction {
            val dao = database.conversationDao()
            dao.conversationMetadata(id)?.let { loadConversationState(context, dao, it, true) }
        }
    }

    private suspend fun loadConversationState(
        context: Context, dao: ConversationDao, conversation: ConversationMetadata, withContent: Boolean,
    ): AgentChatHomeUiState {
        val (fallbackProviderId, fallbackModelId) = defaultSelection()
        val checkpoint = if (withContent) dao.contextCheckpoint(conversation.id) else null
        val persistedHistory = if (!withContent) emptyList() else {
            readConversationHistory(context, conversation.id)
                ?: AgentConversationCodec.decodeTranscript(checkpoint?.historyJson)
        }
        val legacyHistory = mutableListOf<AgentModelClient.ConversationMessage>()
        val storedRows = buildList {
            if (!withContent) {
                dao.conversationPreview(conversation.id)?.asMessageEntity()?.let(::add)
            } else {
                var offset = 0
                while (true) {
                    val page = dao.messagesPage(conversation.id, MESSAGE_LOAD_PAGE_SIZE, offset)
                    // Keep rows briefly so a one-time identity repair can update their primary keys.
                    addAll(page)
                    if (persistedHistory.isEmpty()) legacyHistory.addAll(page.toLegacyHistory())
                    if (page.size < MESSAGE_LOAD_PAGE_SIZE) break
                    offset += page.size
                }
            }
        }
        val sourceHistory = persistedHistory.ifEmpty { legacyHistory }
        val history = AgentTurnIdentity.migrate(sourceHistory)
        val rawMessages = storedRows.mapNotNull { it.toMessageOrNull() }
        val identityMigration = if (withContent) {
            migrateStableMessageIdentities(rawMessages, history)
        } else {
            StableIdentityMigration(rawMessages, emptyList())
        }
        // Both full-load entry points hold a Room transaction. Validate every target
        // against the whole table before the first UPDATE, then publish the UI IDs only
        // after the entire batch succeeds. A conflicting conversation remains readable.
        val identityMessages = if (withContent) {
            ConversationMessageIdMigration.apply(
                original = rawMessages,
                migrated = identityMigration.messages,
                storedRowIds = storedRows.mapTo(mutableSetOf()) { it.id },
                renames = identityMigration.renames,
                targetExists = { dao.messageIdExists(it) },
                rename = { oldId, newId -> dao.renameMessageId(conversation.id, oldId, newId) },
            )
        } else rawMessages
        if (identityMigration.renames.isNotEmpty() && identityMessages === rawMessages) {
            // Do not log message IDs, conversation IDs, or contents.
            AndroidAgentLogger.warn("Message identity migration skipped: occupied target or invalid batch; original messages retained")
        }
        if (withContent && history.isNotEmpty() && history != sourceHistory) {
            writeConversationHistory(context, conversation.id, history)
        }
        val messages = attachUserImageSources(
            messages = identityMessages,
            history = history,
        )
        // Invalid receipts must not resurrect bills from a different history/model.
        val receipt = checkpoint?.takeIf { persistedHistory.isNotEmpty() }?.let {
            CloudUsageReceiptCodec.decodeReceipt(it.cloudUsageJson, conversation.id,
                conversation.providerId, conversation.modelId, it.historyJson)
        }
        val contextDisplay = checkpoint?.let {
            CloudUsageReceiptCodec.decodeDisplayState(it.cloudUsageJson, conversation.id, it.historyJson)
        }
        return AgentChatHomeUiState(
            contextHasStarted = contextDisplay?.hasStarted ?: (history.isNotEmpty() || messages.isNotEmpty()),
            // Legacy checkpoints without state metadata are conservative, even if markers aren't loaded.
            contextAwaitingReceipt = contextDisplay?.awaitingReceipt ?: (receipt == null && history.isNotEmpty()),
            cloudRouteSignature = receipt?.routeSignature,
            conversationContentLoaded = withContent,
            messages = messages,
            isWaitingForAnswer = AgentQuestionProjection.hasWaiting(messages),
            history = history,
            appliedRuntimeRunIds = conversation.appliedRuntimeRunIdsJson.toStringList(),
            input = "",
            isStreaming = false,
            thinkingEnabled = conversation.reasoningEffortValue.enablesReasoning,
            reasoningEffort = conversation.reasoningEffortValue,
            providerId = if (conversation.providerId.isBlank() && conversation.modelId.isBlank()) fallbackProviderId else conversation.providerId,
            modelId = if (conversation.providerId.isBlank() && conversation.modelId.isBlank()) fallbackModelId else conversation.modelId,
            assistantId = conversation.assistantId,
            livePromptTokens = receipt?.inputTokens,
            contextBudgetReceiptTokens = receipt?.takeIf {
                io.github.mangi.eta.ui.model.RequestOverheadCalibration.hasUsableBaseline(
                    it.historyTokens, it.overheadTokens)
            }?.inputTokens,
            cloudReceiptRequestId = receipt?.requestId,
            contextReceiptEvidence = receipt?.let { actual -> actual.requestId?.let { requestId ->
                io.github.mangi.eta.ui.model.ContextReceiptEvidence(requestId, actual.inputTokens,
                    actual.historyTokens, actual.overheadTokens)
            } },
            cloudHistoryTokens = receipt?.historyTokens,
            cloudRequestOverheadTokens = receipt?.overheadTokens,
        )
    }

    private data class StableIdentityMigration(
        val messages: List<AgentChatMessageUi>,
        val renames: List<Pair<String, String>>,
    )

    /**
     * Repair the old split identity scheme only when the visible user sequence and the
     * persisted history sequence prove the same turns. Repeated or incomplete payloads
     * stay untouched and continue through the reducer's fail-closed compatibility path.
     */
    private fun migrateStableMessageIdentities(
        messages: List<AgentChatMessageUi>,
        history: List<AgentModelClient.ConversationMessage>,
    ): StableIdentityMigration {
        val uiUsers = messages.filterIsInstance<UserMessageUi>()
        val ordinaryUiUsers = uiUsers.filterNot { it.isSteerSupplement() }
        val ordinaryHistory = history.withIndex().filter { (_, message) ->
            message.role.equals("user", ignoreCase = true) &&
                !AgentContextCompactor.isCompressionSummary(message) &&
                !AgentContextCompactor.isSteeringUserMessage(message)
        }
        if (ordinaryUiUsers.size != ordinaryHistory.size) {
            return StableIdentityMigration(messages, emptyList())
        }
        val uiTexts = ordinaryUiUsers.map { it.content.trim() }
        val historyTexts = ordinaryHistory.map { (_, message) ->
            AgentConversationCodec.userVisibleText(message).trim()
        }
        // Repeated visible text is not enough evidence to identify the corresponding turn.
        if (uiTexts.distinct().size != uiTexts.size ||
            historyTexts.distinct().size != historyTexts.size ||
            uiTexts != historyTexts) {
            return StableIdentityMigration(messages, emptyList())
        }
        val turnIds = ordinaryHistory.map { it.value.turnId }
        if (turnIds.any(String::isBlank) || turnIds.distinct().size != turnIds.size) {
            return StableIdentityMigration(messages, emptyList())
        }

        val updated = messages.toMutableList()
        val renames = mutableListOf<Pair<String, String>>()
        val stableByUiIndex = mutableMapOf<Int, String>()
        var ordinaryIndex = 0
        messages.forEachIndexed { index, message ->
            val user = message as? UserMessageUi ?: return@forEachIndexed
            if (!user.isSteerSupplement()) {
                val turnId = turnIds[ordinaryIndex++]
                stableByUiIndex[index] = turnId
                val newId = "user-$turnId"
                if (user.id != newId) {
                    updated[index] = user.copy(id = newId)
                    renames += user.id to newId
                }
            }
        }

        var currentTurnId: String? = null
        messages.forEachIndexed { index, message ->
            val user = message as? UserMessageUi ?: return@forEachIndexed
            stableByUiIndex[index]?.let { currentTurnId = it }
            if (!user.isSteerSupplement()) return@forEachIndexed
            val owner = currentTurnId ?: return@forEachIndexed
            val suffix = user.id.substringAfter("-supplement-", "message-$index")
            val newId = "user-$owner-supplement-$suffix"
            if (user.id != newId) {
                updated[index] = user.copy(id = newId)
                renames += user.id to newId
            }
        }
        val targets = renames.map { it.second }
        val sourceIds = messages.map { it.id }.toSet()
        if (targets.size != targets.distinct().size ||
            renames.any { (oldId, newId) -> newId in sourceIds && newId != oldId }) {
            return StableIdentityMigration(messages, emptyList())
        }
        return StableIdentityMigration(updated, renames)
    }

    private val localConversationId = Regex("conv-[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    /** Historical eager-create rows were written with both an empty Room checkpoint and a
     * local transcript. Empty imports or incomplete records alone are not enough evidence. */
    private suspend fun legacyEmptyPlaceholderIds(
        context: Context,
        dao: ConversationDao,
        conversations: List<ConversationMetadata>,
    ): Set<String> {
        val candidateIds = dao.legacyEmptyConversationCandidates().toHashSet()
        if (candidateIds.isEmpty()) return emptySet()
        val drafts = ConversationDrafts.preferences(context)
        val hasArchiveDirectory = File(context.filesDir, "context-history").exists()
        return buildSet {
            for (row in conversations) {
                val id = row.id
                if (id !in candidateIds || !localConversationId.matches(id)) continue
                if (ConversationDrafts.hasStoredDraft(drafts, id)) continue
                if (hasArchiveDirectory && AgentCompactionArchive(context.filesDir, id).hasLocalArchive()) continue
                val local = conversationHistoryFile(context, id)
                val hasEmptyLocalTranscript = runCatching { local.isFile && local.length() == 2L && local.readText() == "[]" }
                    .getOrDefault(false)
                if (!hasEmptyLocalTranscript) continue
                val expected = CloudUsageReceiptCodec.encode(id, row.providerId, row.modelId, "[]", null)
                if (dao.contextCheckpoint(id)?.cloudUsageJson == expected) add(id)
            }
        }
    }

    private suspend fun loadSnapshot(
        context: Context,
        selectedOnly: Boolean,
        initialSelection: InitialSelection,
    ): Snapshot {
        val database = EtaDatabase.get(context)
        val dao = database.conversationDao()
        // 项目只读加载，不进全量替换；归属指向已删除项目的会话按未归属处理。
        // 走 DAO 而非 ProjectRepository.list，保持在 load() 的事务线程内。
        val projects = database.projectDao().projects().map { it.toDomain() }
        val validProjectIds = projects.mapTo(mutableSetOf()) { it.id }
        val conversations = dao.conversations()
        if (conversations.isEmpty()) {
            return Snapshot(
                selectedConversationId = null,
                conversationsById = emptyMap(),
                titles = emptyMap(),
                updatedAt = emptyMap(),
                createdAt = emptyMap(),
                folders = dao.folders().toUiFolders(),
                projects = projects,
            )
        }

        val states = linkedMapOf<String, AgentChatHomeUiState>()
        val titles = mutableMapOf<String, String>()
        val updatedAt = mutableMapOf<String, Long>()
        val createdAt = mutableMapOf<String, Long>()

        val legacyEmptyIds = legacyEmptyPlaceholderIds(context, dao, conversations)
        fun validId(id: String?): String? =
            id?.takeIf { candidate ->
                candidate !in legacyEmptyIds && conversations.any { it.id == candidate }
            }
        val selected = when (initialSelection) {
            InitialSelection.Blank -> null
            is InitialSelection.Specific -> validId(initialSelection.conversationId)
            InitialSelection.Persisted -> {
                val persisted = dao.state()
                when {
                    // 无选区行 = 退出前主动新建的空白对话（save 已清空），保持空白。
                    persisted == null -> null
                    else -> validId(persisted.selectedConversationId)
                        ?: conversations.firstOrNull { it.id !in legacyEmptyIds }?.id
                }
            }
        }
        conversations.forEach { conversation ->
            states[conversation.id] = loadConversationState(context, dao, conversation, !selectedOnly || conversation.id == selected)
            titles[conversation.id] = conversation.title
            updatedAt[conversation.id] = conversation.updatedAt
            createdAt[conversation.id] = conversation.createdAt
        }

        return Snapshot(
            selectedConversationId = selected,
            conversationsById = states,
            titles = titles,
            updatedAt = updatedAt,
            createdAt = createdAt,
            folderIds = conversations
                .mapNotNull { conversation ->
                    conversation.folderId.takeIf { it.isNotBlank() }?.let { conversation.id to it }
                }
                .toMap(),
            pinnedIds = conversations.filter { it.isPinned }.map { it.id }.toSet(),
            completionMarkerIds = conversations.filter { it.hasCompletionMarker }.map { it.id }.toSet(),
            folders = dao.folders().toUiFolders(),
            projectIds = conversations
                .mapNotNull { conversation ->
                    conversation.projectId?.takeIf { it in validProjectIds }
                        ?.let { conversation.id to it }
                }
                .toMap(),
            projects = projects,
            legacyEmptyPlaceholderIds = legacyEmptyIds,
        )
    }


    private fun List<ConversationFolderEntity>.toUiFolders(): List<ConversationFolderUi> =
        map { folder ->
            ConversationFolderUi(
                id = folder.id,
                name = folder.name,
                sortIndex = folder.sortIndex,
            )
        }

    private val ConversationMetadata.reasoningEffortValue: ReasoningEffort
        get() = ReasoningEffort.fromWireValue(reasoningEffort) ?: ReasoningEffort.DEFAULT

    private suspend fun defaultSelection(): Pair<String, String> {
        val settings = runCatching { SettingsDataStore.settings() }.getOrNull()
        return settings?.selectedProviderId.orEmpty() to settings?.selectedModelId.orEmpty()
    }

    private fun AgentChatMessageUi.toEntityOrNull(
        conversationId: String,
        sortIndex: Int,
    ): ConversationMessageEntity? =
        when (this) {
            is UserMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_USER,
                content = content,
                imagesJson = encodeUserMessageImages(images, imageSources, imageIsVideo, imageDurationsMs),
                isEdited = isEdited,
            )

            is AgentMessageUi -> {
                if (content.isBlank() && isStreaming) {
                    null
                } else {
                    ConversationMessageEntity(
                        id = id,
                        conversationId = conversationId,
                        sortIndex = sortIndex,
                        type = TYPE_ASSISTANT,
                        content = content,
                        renderMarkdown = renderMarkdown,
                        contextTokens = usage?.contextTokens,
                        inputTokens = usage?.inputTokens,
                        outputTokens = usage?.outputTokens,
                        reasoningTokens = usage?.reasoningTokens,
                        cachedTokens = usage?.cachedTokens,
                        generatedAtMillis = generatedAtMillis,
                        // 只存展示用耗时；token 已进上面的列，不重复。无耗时写空串。
                        usageTimingsJson = UsageTimingsJson.encode(usage).takeIf { it.isNotEmpty() },
                    )
                }
            }

            is SystemNoticeMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_SYSTEM_NOTICE,
                content = code.wireValue,
                // 重试计数复用空闲的 argumentsSummary 列持久化，无需数据库迁移。
                argumentsSummary = if (code == SystemNoticeCode.ModelRetry) {
                    encodeRetryPayload(retryInfo)
                } else {
                    null
                },
                resultSummary = detail,
                renderMarkdown = false,
            )

            is ErrorReconnectMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_ERROR_RECONNECT,
                content = AgentErrorReconnectCodec.encode(this),
                renderMarkdown = false,
            )

            is ThinkingMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_THINKING,
                content = content,
                elapsedSeconds = elapsedSeconds,
            )

            is AgentQuestionMessageUi -> ConversationMessageEntity(
                id = id, conversationId = conversationId, sortIndex = sortIndex,
                type = AgentQuestionPersistence.TYPE, content = AgentQuestionPersistence.encode(this), renderMarkdown = false,
            )

            is ToolActivityMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_TOOL,
                content = command.orEmpty(),
                toolName = toolName,
                toolStatus = status.name,
                argumentsSummary = argumentsSummary,
                resultSummary = resultSummary,
                imageCount = imageCount,
            )

            is ToolSummaryMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_TOOL_SUMMARY,
                content = "",
                toolsJson = tools.toJsonArrayString(),
            )

            is ContextCompactedMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_CONTEXT_COMPACTED,
                content = summary,
                elapsedSeconds = compactedCount,
                argumentsSummary = compressorLabel,
                contextTokens = baselineTokens.takeIf { it > 0 },
                inputTokens = preservedUsage.inputTokens.toTokenColumn().takeIf { it > 0 },
                outputTokens = preservedUsage.outputTokens.toTokenColumn(),
                cachedTokens = preservedUsage.cachedTokens.toTokenColumn().takeIf { it > 0 },
                imageCount = resumeRound.coerceAtLeast(0),
            )

            else -> null
        }

    private fun ConversationMessageEntity.toMessageOrNull(): AgentChatMessageUi? =
        when (type) {
            TYPE_USER -> {
                val decoded = decodeUserMessageImages(imagesJson)
                UserMessageUi(
                    id = id,
                    content = content,
                    images = decoded.previews,
                    isEdited = isEdited,
                    imageSources = decoded.sources,
                    imageIsVideo = decoded.videoFlags,
                    imageDurationsMs = decoded.durationsMs,
                )
            }

            TYPE_ASSISTANT -> AgentMessageUi(
                id = id,
                content = content,
                isStreaming = false,
                renderMarkdown = renderMarkdown ?: true,
                generatedAtMillis = generatedAtMillis,
                // 耗时列可能为空（迁移前的旧消息）或损坏：读回 null，胶囊自然不画。
                usage = TokenUsageUi(
                    contextTokens = contextTokens,
                    inputTokens = inputTokens,
                    outputTokens = outputTokens,
                    reasoningTokens = reasoningTokens,
                    cachedTokens = cachedTokens,
                ).withTimingsFrom(UsageTimingsJson.decode(usageTimingsJson)).takeUnless { it.isEmpty },
            )

            TYPE_SYSTEM_NOTICE -> SystemNoticeCode.fromWireValue(content)?.let { code ->
                if (code == SystemNoticeCode.RuntimeFailed) ErrorReconnectMessageUi(
                    id = id,
                    runId = "",
                    reconnectId = "legacy:$id",
                    round = 0,
                    status = ErrorReconnectStatus.Failed,
                    reasonDetail = resultSummary.orEmpty(),
                    isReconnect = false,
                ) else SystemNoticeMessageUi(
                    id = id,
                    code = code,
                    detail = resultSummary,
                    retryInfo = if (code == SystemNoticeCode.ModelRetry) {
                        decodeRetryPayload(argumentsSummary)
                    } else {
                        null
                    },
                )
            }

            TYPE_ERROR_RECONNECT -> AgentErrorReconnectCodec.decode(id, content)

            TYPE_THINKING -> ThinkingMessageUi(
                id = id,
                content = content,
                isStreaming = false,
                elapsedSeconds = elapsedSeconds,
                collapsed = true,
            )

            AgentQuestionPersistence.TYPE -> AgentQuestionPersistence.decode(id, conversationId, content)

            TYPE_TOOL -> ToolActivityMessageUi(
                id = id,
                toolName = toolName.orEmpty(),
                status = toolStatus.orEmpty().toToolStatus(),
                argumentsSummary = argumentsSummary.orEmpty(),
                command = content.takeIf(String::isNotBlank),
                resultSummary = resultSummary,
                imageCount = imageCount,
            )

            TYPE_TOOL_SUMMARY -> ToolSummaryMessageUi(
                id = id,
                tools = toolsJson.toStringList(),
            )

            TYPE_CONTEXT_COMPACTED -> {
                val legacyResumeRound = outputTokens == null
                ContextCompactedMessageUi(
                    id = id,
                    compactedCount = elapsedSeconds ?: 0,
                    summary = content,
                    compressorLabel = argumentsSummary.orEmpty(),
                    baselineTokens = contextTokens ?: 0,
                    resumeRound = if (legacyResumeRound) inputTokens ?: 0 else imageCount,
                    preservedUsage = if (legacyResumeRound) {
                        ConversationTokenUsageUi()
                    } else {
                        ConversationTokenUsageUi(
                            inputTokens = (inputTokens ?: 0).toLong(),
                            outputTokens = (outputTokens ?: 0).toLong(),
                            cachedTokens = (cachedTokens ?: 0).toLong(),
                        )
                    },
                )
            }

            else -> null
        }

    private fun encodeRetryPayload(info: ModelRetryInfoUi?): String? {
        info ?: return null
        if (info.attempt <= 0 && info.maxAttempts <= 0) return null
        return JSONObject().apply {
            put("schema", MODEL_RETRY_PAYLOAD_SCHEMA_V1)
            put("attempt", info.attempt)
            put("max_attempts", info.maxAttempts)
            put("delay_ms", info.delayMs)
            if (info.reasonCode.isNotBlank()) put("reason_code", info.reasonCode)
            put("recovered", info.recovered)
        }.toString()
    }

    private fun decodeRetryPayload(raw: String?): ModelRetryInfoUi? {
        val text = raw?.trim().orEmpty()
        if (!text.startsWith("{") || !text.contains("\"$MODEL_RETRY_PAYLOAD_SCHEMA_V1\"")) return null
        val parsed = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (parsed.optString("schema") != MODEL_RETRY_PAYLOAD_SCHEMA_V1) return null
        val attempt = parsed.optInt("attempt", 0).takeIf { it > 0 } ?: return null
        return ModelRetryInfoUi(
            attempt = attempt,
            maxAttempts = parsed.optInt("max_attempts", 0).coerceAtLeast(0),
            delayMs = parsed.optInt("delay_ms", 0).coerceAtLeast(0),
            reasonCode = parsed.optString("reason_code").orEmpty(),
            recovered = parsed.optBoolean("recovered", false),
        )
    }

    private fun String.toToolStatus(): ToolActivityStatusUi =
        runCatching { ToolActivityStatusUi.valueOf(this) }.getOrNull()
            ?.let { status ->
                if (status == ToolActivityStatusUi.Running) ToolActivityStatusUi.Unknown else status
            }
            ?: ToolActivityStatusUi.Unknown

    private fun List<String>.toJsonArrayString(): String =
        JSONArray().also { array ->
            forEach { array.put(it) }
        }.toString()

    private fun String.toStringList(): List<String> =
        runCatching {
            val array = JSONArray(this)
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())

    private fun List<ConversationMessageEntity>.toLegacyHistory(): List<AgentModelClient.ConversationMessage> =
        mapNotNull { message ->
            when (message.type) {
                TYPE_USER -> AgentModelClient.ConversationMessage(
                    role = "user",
                    content = message.content,
                )
                TYPE_ASSISTANT -> message.content
                    .takeIf { it.isNotBlank() }
                    ?.let { content ->
                        AgentModelClient.ConversationMessage(
                            role = "assistant",
                            content = content,
                        )
                    }
                else -> null
            }
        }


    private fun Long.toTokenColumn(): Int =
        coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    private const val MODEL_RETRY_PAYLOAD_SCHEMA_V1 = "eta_model_retry_v1"
    private const val TYPE_USER = "user"
    private const val TYPE_ASSISTANT = "assistant"
    private const val TYPE_SYSTEM_NOTICE = "system_notice"
    private const val TYPE_ERROR_RECONNECT = "error_reconnect"
    private const val TYPE_THINKING = "thinking"
    private const val TYPE_TOOL = "tool"
    private const val TYPE_TOOL_SUMMARY = "tool_summary"
    private const val TYPE_CONTEXT_COMPACTED = "context_compacted"
    private const val MESSAGE_LOAD_PAGE_SIZE = 128
    private const val LEGACY_UNNAMED_TITLE = "新对话"
}
