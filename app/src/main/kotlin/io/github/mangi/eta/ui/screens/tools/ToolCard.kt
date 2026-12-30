package io.github.mangi.eta.ui.screens.tools

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.RootRequirement
import io.github.mangi.eta.ui.components.ItemDescriptionDialog
import io.github.mangi.eta.ui.components.iconForTool
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.ToolItemUi
import io.github.mangi.eta.ui.model.actualToolName
import io.github.mangi.eta.ui.model.toolCardAction
import io.github.mangi.eta.ui.model.toolCardRequirement
import io.github.mangi.eta.ui.components.Switch
import io.github.mangi.eta.ui.components.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.switch.CouiSwitchDefaults
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.components.coui.CouiIcon

@Composable
internal fun ToolCard(
    tool: ToolItemUi,
    rootGranted: Boolean,
    capabilities: AgentToolCapabilities,
    onAction: (AgentToolsAction) -> Unit,
    enabled: Boolean = true,
    saving: Boolean = false,
    onToggle: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showDescription by remember(tool.id) { mutableStateOf(false) }
    val description = if (!rootGranted && tool.id == "terminal") {
        stringResource(R.string.capability_terminal_ordinary_summary)
    } else {
        tool.summary
    }
    val requirementText = toolRequirementText(tool.id, rootGranted, capabilities)
    val action = toolCardAction(tool.id, capabilities)
    val actionText = when (action) {
        AgentToolsAction.OpenImageGenSettings -> stringResource(R.string.image_gen_configure_action)
        AgentToolsAction.OpenBrowser -> stringResource(R.string.action_open_browser)
        AgentToolsAction.OpenPermissions -> stringResource(R.string.tools_manage_permissions)
        AgentToolsAction.OpenEnhancements -> stringResource(R.string.tools_view_enhancements)
        else -> stringResource(R.string.ui_view_description)
    }
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        CouiToolCard(
            tool = tool,
            description = description,
            requirementText = requirementText,
            action = action,
            actionText = actionText,
            enabled = enabled,
            saving = saving,
            onToggle = onToggle,
            onAction = onAction,
            onShowDescription = { showDescription = true },
            modifier = modifier,
        )
    } else {
        Card(
            modifier = modifier.heightIn(min = 136.dp),
            insideMargin = PaddingValues(16.dp),
            colors = CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainer,
                contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
            ),
            pressFeedbackType = PressFeedbackType.Sink,
            showIndication = true,
            onClick = {
                if (action != null) onAction(action) else showDescription = true
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = iconForTool(tool.id),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Spacer(modifier = Modifier.weight(1f))
                Switch(checked = enabled, enabled = !saving, onCheckedChange = onToggle)
                if (action != null) {
                    IconButton(onClick = { showDescription = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = stringResource(R.string.ui_description_named, tool.title),
                            modifier = Modifier.size(18.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = tool.title,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            requirementText?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = actionText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (action != null) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurfaceVariantActions,
                    modifier = Modifier.weight(1f),
                )
                if (action != null) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    ItemDescriptionDialog(
        show = showDescription,
        title = tool.title,
        description = listOfNotNull(description, requirementText).joinToString("\n\n"),
        onDismiss = { showDescription = false },
    )
}

@Composable
private fun toolRequirementText(id: String, rootGranted: Boolean, capabilities: AgentToolCapabilities): String? {
    val requirement = toolCardRequirement(id)
    val toolName = actualToolName(id)
    val unavailableCode = capabilities.unavailableCode(toolName)
    if (toolName == "app_functions") {
        return when (unavailableCode) {
            "DEVICE_UNSUPPORTED" -> stringResource(R.string.capability_android16_required)
            "ROOT_REQUIRED" -> stringResource(R.string.capability_root_or_assistant_required)
            "NO_APP_FUNCTION_PROVIDERS" -> stringResource(R.string.capability_no_app_function_providers)
            else -> null
        }
    }
    return when {
        !rootGranted && requirement.rootRequirement == RootRequirement.REQUIRED -> stringResource(R.string.capability_root_required)
        !capabilities.accessibilityAvailable && requirement.accessibility -> stringResource(R.string.capability_accessibility_required)
        unavailableCode == "NOTIFICATION_ACCESS_REQUIRED" -> stringResource(R.string.capability_notification_access_required)
        unavailableCode == "APP_USAGE_ACCESS_REQUIRED" -> stringResource(R.string.capability_usage_access_required)
        unavailableCode == "LOCATION_PERMISSION_REQUIRED" -> stringResource(R.string.capability_location_access_required)
        requirement.colorOs -> stringResource(R.string.capability_coloros_required)
        !rootGranted && requirement.rootRequirement == RootRequirement.PARTIAL -> stringResource(R.string.capability_root_partial)
        else -> null
    }
}

@Composable
private fun CouiToolCard(
    tool: ToolItemUi,
    description: String,
    requirementText: String?,
    action: AgentToolsAction?,
    actionText: String,
    enabled: Boolean,
    saving: Boolean,
    onToggle: (Boolean) -> Unit,
    onAction: (AgentToolsAction) -> Unit,
    onShowDescription: () -> Unit,
    modifier: Modifier,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    // 保留 Yunke 的网格卡片布局，只把外观换成 COUI：卡片底色、文字层级、开关和强调色。
    Column(
        modifier = modifier
            .heightIn(min = 136.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .clickable(role = Role.Button) {
                if (action != null) onAction(action) else onShowDescription()
            }
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CouiIcon(
                imageVector = iconForTool(tool.id),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (enabled) colors.accent else colors.summary.copy(alpha = 0.65f),
            )
            Spacer(modifier = Modifier.weight(1f))
            CouiSwitch(
                checked = enabled,
                onCheckedChange = onToggle,
                dark = dark,
                colors = CouiSwitchDefaults.colors(colors.accent, dark),
                enabled = !saving,
            )
            if (action != null) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onShowDescription() },
                    contentAlignment = Alignment.Center,
                ) {
                    CouiIcon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.ui_description_named, tool.title),
                        modifier = Modifier.size(16.dp),
                        tint = colors.summary.copy(alpha = 0.6f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        CouiText(
            text = tool.title,
            kind = CouiTextKind.ItemTitle,
            color = colors.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        CouiText(
            text = description,
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        requirementText?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.title.copy(alpha = 0.06f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                CouiText(
                    text = it,
                    kind = CouiTextKind.GroupFooter,
                    color = colors.summary,
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f, fill = false).height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CouiText(
                text = actionText,
                kind = CouiTextKind.GroupFooter,
                color = if (action != null) colors.accent else colors.summary,
                modifier = Modifier.weight(1f),
            )
            if (action != null) {
                CouiIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.accent,
                )
            }
        }
    }
}
