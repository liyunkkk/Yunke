package io.github.mangi.eta.ui.screens.mcp

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import com.itos.coui.icons.CouiIcons
import io.github.mangi.eta.agent.mcp.McpServerManager
import io.github.mangi.eta.agent.mcp.server.EtaMcpServerHost
import io.github.mangi.eta.agent.mcp.validateMcpEndpoint
import io.github.mangi.eta.data.model.McpAuthorizationType
import io.github.mangi.eta.data.model.McpProtocolMode
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.McpToolDefinition
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.mangi.eta.ui.components.BasicComponent
import io.github.mangi.eta.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.IconButton
import io.github.mangi.eta.ui.components.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.TextButton
import io.github.mangi.eta.ui.components.TextField
import io.github.mangi.eta.ui.components.ArrowPreference
import io.github.mangi.eta.ui.components.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.components.AdaptiveConfirmDialog

@Composable
internal fun McpServersScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val servers by McpServerRepository.serversFlow().collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    MiuixScaffoldPage(
        title = stringResource(R.string.route_mcp_servers),
        onBack = onBack,
        actions = {
            val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
            IconButton(onClick = { showAdd = true }) {
                Icon(
                    imageVector = if (isCoui) CouiIcons.Outlined.Add else Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.mcp_add_server),
                )
            }
        },
    ) {
        item(key = "host") {
            val hostStatus by EtaMcpServerHost.status.collectAsStateWithLifecycle()
            SmallTitle(stringResource(R.string.mcp_group_local_service))
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.mcp_host_title),
                    summary = stringResource(R.string.mcp_host_entry_summary),
                    endActions = {
                        Text(
                            text = if (hostStatus.running) {
                                stringResource(R.string.mcp_host_status_running)
                            } else {
                                stringResource(R.string.status_disabled)
                            },
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (hostStatus.running) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantActions
                            },
                        )
                    },
                    onClick = { onNavigate(AppRoute.McpServerHost) },
                )
            }
        }
        item(key = "servers") {
            SmallTitle(
                if (servers.isEmpty()) {
                    stringResource(R.string.mcp_group_external_servers)
                } else {
                    stringResource(R.string.mcp_configured_servers, servers.size)
                },
            )
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                if (servers.isEmpty()) {
                    ListEmptyState(
                        title = stringResource(R.string.mcp_empty_title),
                        summary = stringResource(R.string.mcp_empty_summary),
                        action = {
                            TextButton(
                                text = stringResource(R.string.mcp_add_server),
                                onClick = { showAdd = true },
                            )
                        },
                    )
                } else {
                    servers.forEach { server ->
                        ArrowPreference(
                            title = server.name,
                            summary = stringResource(
                                R.string.mcp_server_row_summary,
                                server.activeTools.size,
                                server.tools.size,
                            ),
                            onClick = { onNavigate(AppRoute.McpServerDetail(server.id)) },
                        )
                    }
                }
            }
        }
    }

    AdaptiveConfirmDialog(
        show = showAdd,
        title = stringResource(R.string.mcp_add_server),
        onDismissRequest = { if (!working) showAdd = false },
        confirmText = if (working) {
                    stringResource(R.string.mcp_connecting)
                } else {
                    stringResource(R.string.mcp_add_server)
                },
        confirmEnabled = !working,
        onCancel = { showAdd = false },
        onConfirm = {
                    val normalizedName = name.trim()
                    val normalizedUrl = url.trim()
                    error = when {
                        normalizedName.isBlank() -> resources.getString(R.string.mcp_name_required)
                        else -> runCatching { validateMcpEndpoint(normalizedUrl) }
                            .exceptionOrNull()?.message
                    }
                    if (error == null) scope.launch {
                        working = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val draft = McpServerSetting(
                                    id = "",
                                    name = normalizedName,
                                    url = normalizedUrl,
                                    protocolMode = McpProtocolMode.AUTO,
                                    authorizationType = if (token.isBlank()) {
                                        McpAuthorizationType.NONE
                                    } else {
                                        McpAuthorizationType.BEARER
                                    },
                                )
                                val discovered = McpServerManager.discover(draft, token)
                                McpServerRepository.add(discovered, token)
                            }
                        }
                        working = false
                        result.onSuccess {
                            showAdd = false
                            name = ""
                            url = ""
                            token = ""
                            error = null
                            Toast.makeText(
                                context,
                                resources.getString(R.string.mcp_server_added, it.tools.size),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }.onFailure {
                            error = it.message ?: resources.getString(R.string.mcp_connection_failed)
                        }
                    }
                },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.mcp_server_name),
                singleLine = true,
                enabled = !working,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = url,
                onValueChange = { url = it },
                label = stringResource(R.string.mcp_server_url),
                singleLine = true,
                enabled = !working,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = token,
                onValueChange = { token = it },
                label = stringResource(R.string.mcp_bearer_optional),
                singleLine = true,
                enabled = !working,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun McpServerDetailScreen(
    serverId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val servers by McpServerRepository.serversFlow().collectAsState(initial = emptyList())
    val server = servers.firstOrNull { it.id == serverId }
    var working by remember { mutableStateOf(false) }
    var pendingRiskyTool by remember { mutableStateOf<McpToolDefinition?>(null) }
    var pendingBulkEnable by remember { mutableStateOf(false) }
    var pendingTools by remember(serverId) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var pendingServer by remember(serverId) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(server?.enabledToolNames, server?.enabled) {
        server?.let { current ->
            pendingTools = pendingTools.filter { (name, target) -> (name in current.enabledToolNames) != target }
            if (pendingServer == current.enabled) pendingServer = null
        }
    }
    fun changeTools(names: Collection<String>, enabled: Boolean) {
        if (working) return
        working = true
        pendingTools = pendingTools + names.associateWith { enabled }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { McpServerRepository.setToolsEnabled(serverId, names, enabled) }
            } catch (failure: Exception) {
                pendingTools = pendingTools - names.toSet()
                Toast.makeText(context, failure.message ?: "保存失败", Toast.LENGTH_SHORT).show()
            } finally { working = false }
        }
    }
    var showDelete by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }

    MiuixScaffoldPage(
        title = server?.name ?: stringResource(R.string.route_mcp_server_detail),
        onBack = onBack,
        actions = {
            IconButton(
                enabled = server != null && !working,
                onClick = {
                    scope.launch {
                        working = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching { McpServerManager.refresh(serverId) }
                        }
                        working = false
                        Toast.makeText(
                            context,
                            result.fold(
                                onSuccess = { resources.getString(R.string.mcp_refreshed, it.tools.size) },
                                onFailure = { it.message ?: resources.getString(R.string.mcp_refresh_failed) },
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.mcp_refresh_tools),
                )
            }
        },
    ) {
        if (server == null) {
            item(key = "missing") {
                BasicComponent(title = stringResource(R.string.mcp_server_missing))
            }
            return@MiuixScaffoldPage
        }
        item(key = "server") {
            SmallTitle(stringResource(R.string.mcp_server_settings))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.mcp_enable_server),
                    summary = server.url,
                    checked = pendingServer ?: server.enabled,
                    enabled = !working,
                    onCheckedChange = { enabled ->
                        working = true
                        pendingServer = enabled
                        scope.launch {
                            try { withContext(Dispatchers.IO) { McpServerRepository.setServerEnabled(serverId, enabled) } }
                            catch (failure: Exception) {
                                pendingServer = null
                                Toast.makeText(context, failure.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                            } finally { working = false }
                        }
                    },
                )

                ArrowPreference(
                    title = stringResource(R.string.mcp_update_token),
                    summary = stringResource(
                        if (server.authorizationType == McpAuthorizationType.BEARER) {
                            R.string.mcp_token_configured
                        } else {
                            R.string.mcp_no_authentication
                        }
                    ),
                    onClick = { showToken = true },
                )
            }
        }
        item(key = "tools") {
            SmallTitle(stringResource(R.string.mcp_tools_count, server.tools.size))
            Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                if (server.tools.isEmpty()) {
                    ListEmptyState(
                        title = stringResource(R.string.mcp_no_tools),
                        summary = stringResource(R.string.mcp_refresh_tools_hint),
                    )
                } else {
                    SwitchPreference(
                        title = "全部工具",
                        summary = "批量开启或关闭此服务器的工具",
                        checked = server.tools.all { pendingTools[it.name] ?: (it.name in server.enabledToolNames) },
                        enabled = !working,
                        onCheckedChange = { enabled ->
                            if (enabled && server.tools.any { it.readOnlyHint != true }) pendingBulkEnable = true
                            else changeTools(server.tools.map { it.name }, enabled)
                        },
                    )
                    server.tools.forEach { tool ->
                        var expanded by rememberSaveable(serverId, tool.name) { mutableStateOf(false) }
                        val checked = pendingTools[tool.name] ?: (tool.name in server.enabledToolNames)
                        SwitchPreference(
                            title = tool.title.ifBlank { tool.name },
                            summary = if (expanded) toolSummary(tool) else toolSummary(tool).lineSequence().first().take(120),
                            enabled = !working,
                            checked = checked,
                            onCheckedChange = { enabled ->
                                if (enabled && tool.readOnlyHint != true) {
                                    pendingRiskyTool = tool
                                } else {
                                    changeTools(listOf(tool.name), enabled)
                                }
                            },
                        )
                        TextButton(
                            text = if (expanded) "收起说明" else "展开说明",
                            onClick = { expanded = !expanded },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
        item(key = "delete") {
            Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                BasicComponent(
                    title = stringResource(R.string.mcp_delete_server),
                    summary = stringResource(R.string.mcp_delete_server_summary),
                    onClick = { showDelete = true },
                )
            }
        }
    }

    AdaptiveConfirmDialog(
        show = pendingBulkEnable,
        title = "开启全部 MCP 工具",
        summary = "此操作包含未标记为只读的工具。确认后将开启此服务器全部工具。",
        onDismissRequest = { pendingBulkEnable = false },
        confirmText = "全部开启",
        destructive = true,
        onCancel = { pendingBulkEnable = false },
        onConfirm = {
            pendingBulkEnable = false
            server?.let { changeTools(it.tools.map { tool -> tool.name }, true) }
        },
    )

    pendingRiskyTool?.let { tool ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.mcp_enable_risky_tool),
            summary = stringResource(R.string.mcp_enable_risky_tool_summary, tool.name, server?.name.orEmpty()),
            onDismissRequest = { pendingRiskyTool = null },
            confirmText = stringResource(R.string.mcp_enable_tool),
            destructive = true,
            onCancel = { pendingRiskyTool = null },
            onConfirm = {
                changeTools(listOf(tool.name), true)
                pendingRiskyTool = null
            },
        )
    }

    AdaptiveConfirmDialog(
        show = showToken,
        title = stringResource(R.string.mcp_update_token),
        summary = stringResource(R.string.mcp_update_token_summary),
        onDismissRequest = { showToken = false },
        confirmText = stringResource(R.string.action_save),
        onCancel = { showToken = false },
        onConfirm = {
                    server?.let { current ->
                        scope.launch(Dispatchers.IO) {
                            McpServerRepository.update(
                                current.copy(
                                    authorizationType = if (token.isBlank()) {
                                        McpAuthorizationType.NONE
                                    } else {
                                        McpAuthorizationType.BEARER
                                    },
                                ),
                                bearerToken = token,
                            )
                        }
                        token = ""
                        showToken = false
                    }
                },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = token,
                onValueChange = { token = it },
                label = stringResource(R.string.mcp_bearer_token),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    AdaptiveConfirmDialog(
        show = showDelete,
        title = stringResource(R.string.mcp_delete_server),
        summary = stringResource(R.string.mcp_delete_confirm, server?.name.orEmpty()),
        onDismissRequest = { showDelete = false },
        confirmText = stringResource(R.string.ui_delete_3755f5),
        destructive = true,
        onCancel = { showDelete = false },
        onConfirm = {
            scope.launch {
                withContext(Dispatchers.IO) { McpServerRepository.delete(serverId) }
                onBack()
            }
        },
    )
}

@Composable
private fun toolSummary(tool: McpToolDefinition): String = when {
    tool.readOnlyHint == true -> tool.description.ifBlank { stringResource(R.string.mcp_read_only_tool) }
    else -> tool.description.ifBlank { stringResource(R.string.mcp_may_modify_data) }
}
