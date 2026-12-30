package io.github.mangi.eta.ui.screens.projects

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.terminal.SharedFolderMount
import io.github.mangi.eta.agent.terminal.SharedFolderMounts
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.repository.ProjectRepository
import io.github.mangi.eta.ui.components.TextField
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class ProjectEditorDraft(
    val name: String,
    val workingDirKind: ProjectWorkingDirKind,
    val workingDirPath: String?,
    val createWorkspaceDirIfMissing: Boolean,
)

/** 工作目录四选一：不指定 / 新建工作区目录 / 已有工作区目录 / Android 本地路径。 */
private enum class WorkingDirChoice {
    None,
    NewWorkspace,
    ExistingWorkspace,
    AndroidLocal,
}

// Linux 工作区挂载点（与终端 /workspace 约定一致；本地无 TerminalRuntime 常量可引用）。
private const val LINUX_WORKSPACE_PATH = "/workspace"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProjectEditorSheet(
    show: Boolean,
    editingProject: Project?,
    onDismiss: () -> Unit,
    onSave: (ProjectEditorDraft) -> Unit,
) {
    val context = LocalContext.current
    ProjectDualSkinSheet(
        show = show,
        title = stringResource(
            if (editingProject == null) R.string.project_create else R.string.project_edit,
        ),
        onDismiss = onDismiss,
    ) {
        var name by remember(editingProject?.id) { mutableStateOf(editingProject?.name.orEmpty()) }
        val initialChoice = remember(editingProject?.id) {
            when (editingProject?.workingDirKind) {
                ProjectWorkingDirKind.WORKSPACE -> WorkingDirChoice.ExistingWorkspace
                ProjectWorkingDirKind.ANDROID -> WorkingDirChoice.AndroidLocal
                else -> WorkingDirChoice.None
            }
        }
        var workingDirExpanded by remember(editingProject?.id) {
            mutableStateOf(initialChoice != WorkingDirChoice.None)
        }
        var workingDirChoice by remember(editingProject?.id) { mutableStateOf(initialChoice) }
        var workspacePath by remember(editingProject?.id) {
            mutableStateOf(
                if (editingProject?.workingDirKind == ProjectWorkingDirKind.WORKSPACE) {
                    editingProject.workingDirPath.orEmpty()
                } else {
                    ""
                },
            )
        }
        var androidPath by remember(editingProject?.id) {
            mutableStateOf(
                if (editingProject?.workingDirKind == ProjectWorkingDirKind.ANDROID) {
                    editingProject.workingDirPath.orEmpty()
                } else {
                    ""
                },
            )
        }
        var workspaceSubdirs by remember { mutableStateOf<List<String>>(emptyList()) }
        val sharedMounts = remember(show) { SharedFolderMounts.current() }
        var validationError by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(show) {
            if (show) workspaceSubdirs = ProjectRepository.listWorkspaceSubdirectories(context)
        }

        val folderPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
            val resolved = uri?.let(::resolveTreeUriToLocalPath)
            if (resolved != null) {
                androidPath = resolved
                workingDirChoice = WorkingDirChoice.AndroidLocal
                workingDirExpanded = true
                validationError = null
            }
        }

        val colors = MiuixTheme.colorScheme
        val isDark = colors.surface.luminance() < 0.5f
        val subtleBg = if (isDark) colors.surfaceContainerHigh.copy(alpha = 0.7f) else colors.surfaceContainer
        val nameText = name.trim()
        val canSave = nameText.isNotEmpty()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. 项目名称
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldSectionLabel(text = stringResource(R.string.project_name_label))
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.project_name_placeholder),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 2. 工作目录（可选，纯主题项目零干扰）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldSectionLabel(text = stringResource(R.string.project_working_dir_label))
                if (!workingDirExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleSurface(color = subtleBg, cornerRadius = 14.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) {
                                workingDirExpanded = true
                                if (workingDirChoice == WorkingDirChoice.None) {
                                    workingDirChoice = WorkingDirChoice.NewWorkspace
                                    if (workspacePath.isBlank()) {
                                        workspacePath =
                                            ProjectRepository.suggestWorkspaceSlug(nameText)
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = colors.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.project_working_dir_add),
                            style = MiuixTheme.textStyles.body1.copy(fontSize = 15.sp),
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.onSurfaceVariantSummary.copy(alpha = 0.6f),
                        )
                    }
                    Text(
                        text = stringResource(R.string.project_working_dir_hint),
                        style = MiuixTheme.textStyles.footnote1.copy(
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        ),
                        color = colors.onSurfaceVariantSummary.copy(alpha = 0.82f),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleSurface(color = subtleBg, cornerRadius = 16.dp)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val segmentTrackBg = if (isDark) {
                            colors.surface.copy(alpha = 0.55f)
                        } else {
                            Color.Black.copy(alpha = 0.045f)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(segmentTrackBg)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            DirectoryModeSegment(
                                label = stringResource(R.string.project_working_dir_new_workspace),
                                selected = workingDirChoice == WorkingDirChoice.NewWorkspace,
                                onClick = {
                                    workingDirChoice = WorkingDirChoice.NewWorkspace
                                    if (workspacePath.isBlank()) {
                                        workspacePath =
                                            ProjectRepository.suggestWorkspaceSlug(nameText)
                                    }
                                    validationError = null
                                },
                                modifier = Modifier.weight(1f),
                            )
                            DirectoryModeSegment(
                                label = stringResource(
                                    R.string.project_working_dir_existing_workspace,
                                ),
                                selected = workingDirChoice == WorkingDirChoice.ExistingWorkspace,
                                onClick = {
                                    workingDirChoice = WorkingDirChoice.ExistingWorkspace
                                    validationError = null
                                },
                                modifier = Modifier.weight(1f),
                            )
                            DirectoryModeSegment(
                                label = stringResource(R.string.project_working_dir_android),
                                selected = workingDirChoice == WorkingDirChoice.AndroidLocal,
                                onClick = {
                                    workingDirChoice = WorkingDirChoice.AndroidLocal
                                    validationError = null
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        when (workingDirChoice) {
                            WorkingDirChoice.None -> Unit

                            WorkingDirChoice.NewWorkspace,
                            WorkingDirChoice.ExistingWorkspace,
                            -> {
                                TextField(
                                    value = workspacePath,
                                    onValueChange = { workspacePath = it },
                                    label = stringResource(
                                        R.string.project_working_dir_workspace_name_placeholder,
                                    ),
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val previewRelative =
                                    ProjectRepository.normalizeWorkspaceRelativePath(workspacePath)
                                val previewLinux = when (previewRelative) {
                                    null, "." -> LINUX_WORKSPACE_PATH
                                    else -> "$LINUX_WORKSPACE_PATH/$previewRelative"
                                }
                                Text(
                                    text = stringResource(
                                        R.string.project_working_dir_linux_preview,
                                        previewLinux,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                    ),
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (workingDirChoice == WorkingDirChoice.ExistingWorkspace &&
                                    workspaceSubdirs.isNotEmpty()
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.project_working_dir_existing_list,
                                        ),
                                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        workspaceSubdirs.take(12).forEach { dir ->
                                            QuickPathChip(
                                                label = dir,
                                                selected = workspacePath.trim() == dir,
                                                onClick = {
                                                    workspacePath = dir
                                                    validationError = null
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            WorkingDirChoice.AndroidLocal -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TextField(
                                        value = androidPath,
                                        onValueChange = { androidPath = it },
                                        label = stringResource(
                                            R.string.project_working_dir_android_placeholder,
                                        ),
                                        useLabelAsPlaceholder = true,
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(colors.primary.copy(alpha = 0.12f))
                                            .clickable(role = Role.Button) {
                                                folderPickerLauncher.launch(null)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = stringResource(
                                                R.string.project_working_dir_android,
                                            ),
                                            modifier = Modifier.size(20.dp),
                                            tint = colors.primary,
                                        )
                                    }
                                }
                                val androidRaw = androidPath.trim()
                                Text(
                                    text = if (androidRaw.isEmpty()) {
                                        stringResource(R.string.project_working_dir_android_example)
                                    } else {
                                        androidRaw
                                    },
                                    style = MiuixTheme.textStyles.footnote1.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                    ),
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (sharedMounts.isNotEmpty()) {
                                    Text(
                                        text = stringResource(
                                            R.string.project_working_dir_shared_mounts,
                                        ),
                                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        sharedMounts.forEach { mount: SharedFolderMount ->
                                            QuickPathChip(
                                                label = mount.name,
                                                selected = androidPath.trim() == mount.sourcePath,
                                                onClick = {
                                                    androidPath = mount.sourcePath
                                                    validationError = null
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) {
                                    workingDirChoice = WorkingDirChoice.None
                                    workingDirExpanded = false
                                    validationError = null
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = colors.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.project_working_dir_clear),
                                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 13.sp),
                                color = colors.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.error,
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(
                        if (editingProject == null) {
                            R.string.project_create_confirm
                        } else {
                            R.string.action_save
                        },
                    ),
                    onClick = {
                        val draft = buildValidatedDraft(
                            name = nameText,
                            expanded = workingDirExpanded,
                            choice = workingDirChoice,
                            workspacePath = workspacePath,
                            androidPath = androidPath,
                        )
                        if (draft == null) {
                            validationError = context.getString(R.string.project_save_failed)
                            return@TextButton
                        }
                        onSave(draft)
                    },
                    enabled = canSave,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun buildValidatedDraft(
    name: String,
    expanded: Boolean,
    choice: WorkingDirChoice,
    workspacePath: String,
    androidPath: String,
): ProjectEditorDraft? {
    if (name.isBlank()) return null
    if (!expanded || choice == WorkingDirChoice.None) {
        return ProjectEditorDraft(name, ProjectWorkingDirKind.NONE, null, false)
    }
    return when (choice) {
        WorkingDirChoice.None ->
            ProjectEditorDraft(name, ProjectWorkingDirKind.NONE, null, false)
        WorkingDirChoice.NewWorkspace, WorkingDirChoice.ExistingWorkspace -> {
            val trimmed = workspacePath.trim()
            if (trimmed.isEmpty()) {
                ProjectEditorDraft(name, ProjectWorkingDirKind.NONE, null, false)
            } else {
                val normalized =
                    ProjectRepository.normalizeWorkspaceRelativePath(trimmed) ?: return null
                ProjectEditorDraft(
                    name = name,
                    workingDirKind = ProjectWorkingDirKind.WORKSPACE,
                    workingDirPath = normalized,
                    createWorkspaceDirIfMissing = choice == WorkingDirChoice.NewWorkspace,
                )
            }
        }
        WorkingDirChoice.AndroidLocal -> {
            val trimmed = androidPath.trim()
            if (trimmed.isEmpty()) {
                ProjectEditorDraft(name, ProjectWorkingDirKind.NONE, null, false)
            } else {
                val normalized = SharedFolderMounts.normalizeSourcePath(trimmed) ?: return null
                ProjectEditorDraft(
                    name = name,
                    workingDirKind = ProjectWorkingDirKind.ANDROID,
                    workingDirPath = normalized,
                    createWorkspaceDirIfMissing = false,
                )
            }
        }
    }
}

@Composable
private fun FieldSectionLabel(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun DirectoryModeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val bg = if (selected) colors.surface else Color.Transparent
    val fg = if (selected) colors.primary else colors.onSurfaceVariantSummary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun QuickPathChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val bg = if (selected) colors.primary.copy(alpha = 0.14f) else colors.surface.copy(alpha = 0.85f)
    val fg = if (selected) colors.primary else colors.onSurfaceVariantSummary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = fg,
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 将 SAF OpenDocumentTree 返回的主外部存储 URI 映射为真实本地路径。 */
private fun resolveTreeUriToLocalPath(uri: Uri): String? {
    if (uri.authority != "com.android.externalstorage.documents") return null
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val parts = docId.split(':', limit = 2)
    if (parts.size != 2) return null
    val volume = parts[0]
    val relative = parts[1].trimStart('/')
    val base = if (volume.equals("primary", ignoreCase = true)) {
        "/storage/emulated/0"
    } else {
        "/storage/$volume"
    }
    return if (relative.isEmpty()) base else "$base/$relative"
}
