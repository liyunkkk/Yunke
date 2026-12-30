package io.github.mangi.eta.ui.screens.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.Project
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 项目内新建空白对话时的极简欢迎态：替代通用推荐卡片，反馈当前项目与可选工作目录。
 * 上游的 AGENTS.md 指南探测依赖 agent 层 ProjectInstructionLoader，不在 UI 契约内，未移植。
 */
@Composable
internal fun ProjectEmptyChatState(
    project: Project,
    onEditProject: () -> Unit,
    onOpenWorkspaceFiles: () -> Unit,
    onOpenTerminal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val chipBg = if (isDark) colors.surfaceContainerHigh.copy(alpha = 0.65f) else colors.surfaceContainer
    val workingDirLabel = project.displayWorkingDirLabel()

    Box(
        modifier = modifier.padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .squircleSurface(color = chipBg, cornerRadius = 15.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onEditProject),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = colors.primary,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = project.name,
                style = MiuixTheme.textStyles.title3.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )

            if (workingDirLabel != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = workingDirLabel,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                    ),
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProjectEmptyActionChip(
                        icon = Icons.Rounded.Folder,
                        label = stringResource(R.string.project_hub_open_files),
                        background = chipBg,
                        onClick = onOpenWorkspaceFiles,
                    )
                    ProjectEmptyActionChip(
                        icon = Icons.Rounded.Terminal,
                        label = stringResource(R.string.project_hub_open_terminal),
                        background = chipBg,
                        onClick = onOpenTerminal,
                    )
                }
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.project_empty_topic_hint),
                    style = MiuixTheme.textStyles.body2.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                    color = colors.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ProjectEmptyActionChip(
    icon: ImageVector,
    label: String,
    background: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .squircleSurface(color = background, cornerRadius = 16.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}
