package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.skill.SkillIndexEntry
import io.github.mangi.eta.ui.model.SkillSlashMention
import io.github.mangi.eta.ui.model.SlashCommandCandidate
import io.github.mangi.eta.ui.model.SlashCommandId
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 统一斜杠面板：内置命令在前、技能补全在后，共用同一查询与模糊排序。
 * 内置命令为本地动作；技能仍插入 /skill:<id> 文本标记。
 */
@Composable
internal fun SlashMentionPanel(
    skills: List<SkillIndexEntry>,
    query: String?,
    selectedIds: Set<String>,
    commands: List<SlashCommandCandidate> = emptyList(),
    onSelect: (SkillIndexEntry) -> Unit,
    onCommand: (SlashCommandId) -> Unit = {},
) {
    if (query == null) return
    val candidates = SkillSlashMention.candidates(skills, query, selectedIds)
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        if (commands.isEmpty() && candidates.isEmpty()) {
            Text(
                text = stringResource(R.string.slash_panel_no_match),
                modifier = Modifier.padding(12.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                items(commands, key = { "command:${it.spec.id}" }) { candidate ->
                    val spec = candidate.spec
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .alpha(if (candidate.enabled) 1f else 0.45f)
                            .clickable(enabled = candidate.enabled) { onCommand(spec.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "/${spec.name} · ${commandTitle(spec.id)}",
                            style = MiuixTheme.textStyles.body1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = commandSubtitle(candidate),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                items(candidates, key = { "skill:${it.id}" }) { skill ->
                    Column(
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(skill) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = skill.name.ifBlank { skill.id },
                            style = MiuixTheme.textStyles.body1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "/skill:${skill.id} · " +
                                skill.description.ifBlank { stringResource(R.string.slash_skill_no_description) },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun commandTitle(id: SlashCommandId): String = stringResource(
    when (id) {
        SlashCommandId.STOP -> R.string.slash_command_stop
        SlashCommandId.COMPACT -> R.string.action_compress_conversation
        SlashCommandId.TERMINAL -> R.string.action_open_terminal
        SlashCommandId.BROWSER -> R.string.action_open_browser
        SlashCommandId.EXPORT -> R.string.conversation_export_markdown_title
    },
)

@Composable
private fun commandSubtitle(candidate: SlashCommandCandidate): String {
    if (!candidate.enabled) {
        return stringResource(
            when (candidate.spec.id) {
                SlashCommandId.COMPACT -> R.string.compress_conversation_nothing_to_compress
                SlashCommandId.EXPORT -> R.string.slash_command_export_unavailable
                else -> R.string.slash_panel_no_match
            },
        )
    }
    val description = stringResource(
        when (candidate.spec.id) {
            SlashCommandId.STOP -> R.string.slash_command_stop_description
            SlashCommandId.COMPACT -> R.string.slash_command_compact_description
            SlashCommandId.TERMINAL -> R.string.slash_command_terminal_description
            SlashCommandId.BROWSER -> R.string.slash_command_browser_description
            SlashCommandId.EXPORT -> R.string.slash_command_export_description
        },
    )
    val alias = candidate.spec.aliases.firstOrNull()
    return if (alias == null) description else "/$alias · $description"
}
