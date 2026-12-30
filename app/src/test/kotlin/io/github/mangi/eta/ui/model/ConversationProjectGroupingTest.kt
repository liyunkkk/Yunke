package io.github.mangi.eta.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Folder 与 Project 共存的纯逻辑：项目分区取全量、历史区剔除项目对话、搜索扁平化。 */
class ConversationProjectGroupingTest {
    private val projects = listOf(
        ProjectSummaryUi(id = "p1", name = "Alpha", conversationCount = 2),
        ProjectSummaryUi(id = "p2", name = "Beta", conversationCount = 0),
    )
    private val all = listOf(
        summary("a", projectId = "p1", projectName = "Alpha"),
        summary("b"),
        summary("c", projectId = "p1", projectName = "Alpha", folderId = "work"),
        summary("d", folderId = "work"),
        summary("e", projectId = "deleted", projectName = "Ghost"),
    )

    private fun summary(
        id: String,
        projectId: String? = null,
        projectName: String? = null,
        folderId: String? = null,
    ) = ConversationSummaryUi(
        id = id,
        title = "title-$id",
        preview = "preview-$id",
        timeLabel = "",
        mode = ConversationModeUi.Chat,
        folderId = folderId,
        projectId = projectId,
        projectName = projectName,
    )

    private fun pane(
        conversations: List<ConversationSummaryUi>,
        query: String = "",
        selectedFolderId: String? = null,
    ) = ConversationPaneUiState(
        conversations = conversations,
        selectedConversationId = null,
        searchQuery = query,
        selectedFolderId = selectedFolderId,
        historyConversations = all,
        projects = projects,
    )

    @Test fun projectGroupsComeFromFullHistoryInProjectOrderIncludingEmpty() {
        // folder 过滤只剩 work 文件夹时，项目分区仍从全量取（含不在该文件夹的 a）。
        val groups = pane(all.filterForFolder("work"), selectedFolderId = "work")
            .projectConversationGroups()
        assertEquals(listOf("p1", "p2"), groups.map { it.first.id })
        assertEquals(listOf("a", "c"), groups[0].second.map { it.id })
        assertTrue(groups[1].second.isEmpty())
    }

    @Test fun historyOnlyExcludesProjectChatsWithinFolderFilter() {
        val noFolder = pane(all.filterForFolder(null)).historyOnlyConversations()
        // a 归项目被剔除；e 归属已删除项目，兜底留在历史区。
        assertEquals(listOf("b", "e"), noFolder.map { it.id })

        val workFolder = pane(all.filterForFolder("work"), selectedFolderId = "work")
            .historyOnlyConversations()
        assertEquals(listOf("d"), workFolder.map { it.id })
    }

    @Test fun searchFlattensProjectChatsAndMatchesProjectName() {
        // 选中 work 文件夹时，项目名搜索仍能命中文件夹外的项目对话 a，结果带项目名。
        val results = pane(all.filterForFolder("work"), query = "alpha", selectedFolderId = "work")
            .searchResults()
        assertEquals(listOf("c", "a"), results.map { it.id })
        assertEquals(listOf("Alpha", "Alpha"), results.map { it.projectName })
    }

    @Test fun searchStillDoesNotEscapeFolderForNonProjectChats() {
        val results = pane(all.filterForFolder("work"), query = "title-b", selectedFolderId = "work")
            .searchResults()
        assertTrue(results.isEmpty())
    }

    @Test fun emptyQueryKeepsFolderVisibleSemantics() {
        val folderVisible = all.filterForFolder(null)
        assertEquals(folderVisible, pane(folderVisible).searchResults())
    }
}
