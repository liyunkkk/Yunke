package io.github.mangi.eta.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class ConversationPaneUiState(
    val conversations: List<ConversationSummaryUi>,
    val selectedConversationId: String?,
    val searchQuery: String,
    val folders: List<ConversationFolderUi> = emptyList(),
    val selectedFolderId: String? = null,
    val historyConversations: List<ConversationSummaryUi> = emptyList(),
    // 项目与文件夹共存：projects 是侧栏可折叠树分区的数据源，
    // conversations 维持 folderVisible 语义，historyConversations 为全量。
    val projects: List<ProjectSummaryUi> = emptyList(),
    val activeProjectId: String? = null,
)

@Immutable
data class ProjectSummaryUi(
    val id: String,
    val name: String,
    val workingDirLabel: String? = null,
    val hasInstructions: Boolean = false,
    val conversationCount: Int = 0,
)

@Immutable
data class ConversationFolderUi(
    val id: String,
    val name: String,
    val sortIndex: Int = 0,
)

@Immutable
data class ConversationSummaryUi(
    val id: String,
    val title: String,
    val preview: String,
    val timeLabel: String,
    val updatedAtMillis: Long = 0L,
    val createdAtMillis: Long = 0L,
    val mode: ConversationModeUi,
    val isPinned: Boolean = false,
    val isActiveRun: Boolean = false,
    val hasCompletionMarker: Boolean = false,
    val folderId: String? = null,
    val projectId: String? = null,
    val projectName: String? = null,
    // Captured with timeLabel; consumers must not classify it using a live clock.
    val isToday: Boolean = false,
)

@Immutable
enum class ConversationModeUi {
    Chat,
    PhoneAgent,
    Terminal,
    Automation,
}

fun List<ConversationSummaryUi>.filterForFolder(selectedFolderId: String?): List<ConversationSummaryUi> =
    if (selectedFolderId == null) {
        filter { it.folderId.isNullOrBlank() }
    } else {
        filter { it.folderId == selectedFolderId }
    }

/**
 * 项目分区：按 projects 顺序分组（空项目也保留），对话从全量 historyConversations 取，
 * 不受文件夹 chip 过滤影响。归属已删除项目的对话不进任何分区（由历史区兜底展示）。
 */
internal fun ConversationPaneUiState.projectConversationGroups():
    List<Pair<ProjectSummaryUi, List<ConversationSummaryUi>>> {
    if (projects.isEmpty()) return emptyList()
    val byProject = historyConversations.groupBy { it.projectId }
    return projects.map { project -> project to byProject[project.id].orEmpty() }
}

/**
 * 历史区：在 folder 过滤结果（conversations）内只放未归属项目的对话；
 * 归属已删除项目的对话视为未归属，避免从侧栏消失。
 */
internal fun ConversationPaneUiState.historyOnlyConversations(): List<ConversationSummaryUi> {
    if (projects.isEmpty()) return conversations
    val knownProjectIds = projects.mapTo(mutableSetOf()) { it.id }
    return conversations.filter { it.projectId == null || it.projectId !in knownProjectIds }
}

/**
 * Always derive from the complete folder list, never from the previous search results.
 * 搜索扁平化：folder 过滤内的对话 + 全部项目对话（项目树不参与），可按项目名命中，
 * 结果自带 projectName 供徽标展示。
 */
internal fun ConversationPaneUiState.searchResults(): List<ConversationSummaryUi> {
    val query = searchQuery.trim()
    if (query.isEmpty()) return conversations
    val folderVisibleIds = conversations.mapTo(mutableSetOf()) { it.id }
    val source = conversations + historyConversations.filter {
        it.projectId != null && it.id !in folderVisibleIds
    }
    return source.filter {
        it.title.contains(query, ignoreCase = true) ||
            it.preview.contains(query, ignoreCase = true) ||
            it.projectName?.contains(query, ignoreCase = true) == true
    }
}
