package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.ui.app.WorkspaceFileStore
import io.github.mangi.eta.ui.model.AtFileCandidate
import io.github.mangi.eta.ui.model.AtMention
import io.github.mangi.eta.ui.model.ConversationMention
import io.github.mangi.eta.ui.model.ConversationMentionInputUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一 @ 面板：会话（快照引用）、工作区文件（现有附件引用）、
 * 远程 MCP 服务器/工具（@mcp: 文本标记）三区并列，共用同一查询。
 * onSelectFile/onSelectMcp 为空时不展示对应分区（悬浮窗等降级场景）。
 */
@Composable
internal fun ConversationMentionPanel(
    state: ConversationMentionInputUi,
    query: String?,
    onSelect: (String) -> Unit,
    onSelectFile: ((String) -> Unit)? = null,
    onSelectMcp: ((String) -> Unit)? = null,
) {
    if (state.pending.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.pending.forEach { mention ->
                Row(
                    modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(14.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("@${mention.title}", modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MiuixTheme.colorScheme.primary, style = MiuixTheme.textStyles.body2)
                    IconButton(onClick = { state.onRemove(mention.id) }, minWidth = 40.dp, minHeight = 48.dp) {
                        Icon(Icons.Rounded.Close, contentDescription = "移除会话引用 ${mention.title}", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    if (query == null) return

    val context = LocalContext.current
    var workspaceFiles by remember { mutableStateOf<List<AtFileCandidate>?>(null) }
    var mcpServers by remember { mutableStateOf<List<McpServerSetting>?>(null) }
    LaunchedEffect(onSelectFile != null, onSelectMcp != null) {
        if (onSelectFile != null && workspaceFiles == null) {
            workspaceFiles = runCatching {
                WorkspaceFileStore(context).mentionCandidates()
            }.getOrDefault(emptyList())
        }
        if (onSelectMcp != null && mcpServers == null) {
            McpServerRepository.init(context)
            mcpServers = runCatching { McpServerRepository.servers() }.getOrDefault(emptyList())
        }
    }

    val conversations = ConversationMention.candidates(state.conversations, query, state.currentConversationId,
        state.pending.map { it.conversationId }.toSet())
    val files = if (onSelectFile == null) emptyList()
        else AtMention.fileCandidates(workspaceFiles.orEmpty(), query)
    val mcp = if (onSelectMcp == null) emptyList()
        else AtMention.mcpCandidates(mcpServers.orEmpty(), query)
    val conversationLimitReached = state.pending.size >= ConversationMention.MAX_ATTACHED

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        .clip(RoundedCornerShape(14.dp)).background(MiuixTheme.colorScheme.surfaceContainerHigh)) {
        if (!conversationLimitReached && conversations.isEmpty() && files.isEmpty() && mcp.isEmpty()) {
            Text(stringResource(R.string.at_panel_no_match), modifier = Modifier.padding(12.dp))
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                if (conversationLimitReached || conversations.isNotEmpty()) {
                    item(key = "header-conversations") {
                        AtSectionHeader(stringResource(R.string.at_panel_section_conversations))
                    }
                }
                if (conversationLimitReached) {
                    item(key = "conversation-limit") {
                        Text("最多引用 3 个会话，请先移除一个。",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                } else {
                    items(conversations.size, key = { "conversation-${conversations[it].id}" }) { index ->
                        val candidate = conversations[index]
                        Column(modifier = Modifier.fillMaxWidth().clickable { onSelect(candidate.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text("@${candidate.title}", style = MiuixTheme.textStyles.body1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(candidate.preview, candidate.timeLabel, if (candidate.isActiveRun) "运行中" else "")
                                .filter { it.isNotBlank() }.joinToString(" · "),
                                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (files.isNotEmpty() && onSelectFile != null) {
                    item(key = "header-files") {
                        AtSectionHeader(stringResource(R.string.at_panel_section_files))
                    }
                    items(files.size, key = { "file-${files[it].relativePath}" }) { index ->
                        val candidate = files[index]
                        Column(modifier = Modifier.fillMaxWidth()
                            .clickable { onSelectFile(candidate.absolutePath) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                if (candidate.directory) "@${candidate.name}/" else "@${candidate.name}",
                                style = MiuixTheme.textStyles.body1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(candidate.relativePath,
                                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (mcp.isNotEmpty() && onSelectMcp != null) {
                    item(key = "header-mcp") {
                        AtSectionHeader(stringResource(R.string.at_panel_section_mcp))
                    }
                    items(mcp.size, key = { "mcp-${mcp[it].serverName}-${mcp[it].toolName.orEmpty()}" }) { index ->
                        val candidate = mcp[index]
                        Column(modifier = Modifier.fillMaxWidth()
                            .clickable { onSelectMcp(candidate.token) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                if (candidate.toolName == null) "@mcp:${candidate.serverName}"
                                else "@mcp:${candidate.serverName}/${candidate.toolName}",
                                style = MiuixTheme.textStyles.body1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                candidate.toolTitle.ifBlank {
                                    stringResource(R.string.at_panel_mcp_hint)
                                },
                                style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AtSectionHeader(title: String) {
    Text(
        title,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
