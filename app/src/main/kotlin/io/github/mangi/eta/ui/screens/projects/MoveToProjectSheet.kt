package io.github.mangi.eta.ui.screens.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiModalSheet
import io.github.mangi.eta.ui.model.ProjectSummaryUi
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 项目 Sheet 双皮肤外壳（照 FileActivityCard 先例）：
 * COUI 用 CouiModalSheet 毛玻璃，Miuix 用 Material3 ModalBottomSheet。
 * 不引入上游 GlassBottomSheet / Symbol 图标（Miuix beta03 无此 API）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectDualSkinSheet(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!show) return
    val sheetBody: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
            )
            content()
        }
    }
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        CouiModalSheet(
            onDismiss = onDismiss,
            scrollableContent = false,
            content = { sheetBody() },
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MiuixTheme.colorScheme.surface,
            contentColor = MiuixTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            content = { sheetBody() },
        )
    }
}

@Composable
internal fun MoveToProjectSheet(
    show: Boolean,
    projects: List<ProjectSummaryUi>,
    currentProjectId: String?,
    canRemoveFromProject: Boolean,
    onDismiss: () -> Unit,
    onSelectProject: (String) -> Unit,
    onRemoveFromProject: () -> Unit,
    onCreateProjectAndMove: () -> Unit,
) {
    ProjectDualSkinSheet(
        show = show,
        title = stringResource(R.string.project_move_sheet_title),
        onDismiss = onDismiss,
    ) {
        val colors = MiuixTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MoveSheetActionRow(
                icon = Icons.Rounded.CreateNewFolder,
                title = stringResource(R.string.project_move_sheet_create_new),
                titleColor = colors.primary,
                iconTint = colors.primary,
                onClick = onCreateProjectAndMove,
            )
            if (canRemoveFromProject) {
                MoveSheetActionRow(
                    icon = Icons.Rounded.Close,
                    title = stringResource(R.string.project_move_sheet_remove),
                    titleColor = colors.onSurface,
                    iconTint = colors.onSurfaceVariantSummary,
                    onClick = onRemoveFromProject,
                )
            }
            if (projects.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    thickness = 0.5.dp,
                )
                projects.forEach { project ->
                    val isCurrent = project.id == currentProjectId
                    MoveSheetActionRow(
                        icon = Icons.Rounded.Folder,
                        title = project.name,
                        subtitle = project.workingDirLabel
                            ?: if (project.conversationCount > 0) {
                                pluralStringResource(
                                    R.plurals.project_conversation_count,
                                    project.conversationCount,
                                    project.conversationCount,
                                )
                            } else {
                                null
                            },
                        titleColor = if (isCurrent) colors.primary else colors.onSurface,
                        iconTint = if (isCurrent) {
                            colors.primary
                        } else {
                            colors.onSurface.copy(alpha = 0.82f)
                        },
                        trailing = if (isCurrent) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.primary,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = { onSelectProject(project.id) },
                    )
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.project_move_sheet_empty),
                    style = MiuixTheme.textStyles.body2.copy(fontSize = 13.5.sp),
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun MoveSheetActionRow(
    icon: ImageVector,
    title: String,
    titleColor: Color,
    iconTint: Color,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = iconTint,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1.copy(
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}
