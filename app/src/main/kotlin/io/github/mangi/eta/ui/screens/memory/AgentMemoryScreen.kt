package io.github.mangi.eta.ui.screens.memory
import io.github.mangi.eta.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.mind.MindBriefSummary
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.mind.MindVolume
import io.github.mangi.eta.agent.mind.MindPulseCoordinator
import io.github.mangi.eta.data.mind.MindPulseBudget
import io.github.mangi.eta.data.mind.MindSourceCollector
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import io.github.mangi.eta.data.mind.MindWriteResult
import io.github.mangi.eta.ui.components.OverlayDropdownPreference
import io.github.mangi.eta.ui.SwitchPref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.MiuixScaffold
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.model.AgentMemoryAction
import io.github.mangi.eta.ui.model.AgentMemoryUiState
import io.github.mangi.eta.ui.components.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import io.github.mangi.eta.ui.components.Card
import io.github.mangi.eta.ui.components.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.TextButton
import io.github.mangi.eta.ui.components.TextField
import io.github.mangi.eta.ui.components.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import io.github.mangi.eta.ui.components.AdaptiveNoticeDialog
import java.text.NumberFormat
import io.github.mangi.eta.ui.components.AdaptiveConfirmDialog

@Composable
internal fun AgentMemoryScreen(
    state: AgentMemoryUiState,
    onAction: (AgentMemoryAction) -> Unit,
) {
    var showClearDialog by remember { mutableStateOf(false) }

    MiuixScaffold(
        title = stringResource(R.string.ui_memory_b55ff5),
        onBack = { onAction(AgentMemoryAction.NavigateBack) },
    ) { paddingValues, scrollBehavior, sidePadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            // 状态区与编辑器滚动分离。weight fill=false：内容少时只占自身高度，避免中部空档；
            // 空间不足（键盘弹出、横屏）时压缩为可滚动区域，编辑器保持完整可见
            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                ),
                overscrollEffect = null,
            ) {
                item(key = "status-title") { SmallTitle(stringResource(R.string.ui_memory_b55ff5)) }
                item(key = "status-card") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.ui_enable_memory_4b69b7),
                            summary = stringResource(R.string.ui_after_closing_no_memory_will_be_injected_and_the_mod_db3d23),
                            checked = state.enabled,
                            enabled = !state.isLoading,
                            onCheckedChange = { onAction(AgentMemoryAction.ToggleEnabled(it)) },
                        )
                        BasicComponent(
                            title = stringResource(R.string.ui_core_memory_injection_budget_48b5d5),
                            summary = stringResource(R.string.memory_budget_summary, formatNumber(state.coreBudgetChars)),
                        )
                    }
                }
                item(key = "mind-title") {
                    SmallTitle(stringResource(R.string.mind_settings_title))
                }
                item(key = "mind-section") {
                    MindVolumesSection(assistantId = state.assistantId)
                }
            }

            Column(
                modifier = Modifier
                    .padding(horizontal = sidePadding)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                SmallTitle("MEMORY.md")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        TextField(
                            value = state.draft,
                            onValueChange = { onAction(AgentMemoryAction.DraftChanged(it)) },
                            label = stringResource(R.string.ui_core_memory_user_name_long_term_preferences_aa6ff9),
                            useLabelAsPlaceholder = true,
                            enabled = !state.isLoading && !state.isSaving,
                            minLines = 6,
                            maxLines = 12,
                            textStyle = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val overLimit = state.draftBytes > state.maxBytes
                            Text(
                                text = when {
                                    overLimit -> stringResource(R.string.memory_over_limit)
                                    state.hasUnsavedChanges -> stringResource(R.string.memory_unsaved_changes)
                                    else -> ""
                                },
                                color = if (overLimit) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                style = MiuixTheme.textStyles.footnote1,
                            )
                            Text(
                                text = "${formatBytes(state.draftBytes)} / 1 MiB",
                                color = if (overLimit) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.ui_clear_84fcd7),
                                enabled = !state.isLoading && !state.isSaving && state.draft.isNotEmpty(),
                                onClick = { showClearDialog = true },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = if (state.isSaving) stringResource(R.string.memory_saving) else stringResource(R.string.memory_save),
                                enabled = state.canSave,
                                onClick = { onAction(AgentMemoryAction.Save) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.ui_clear_all_memory_a43bd3),
            summary = stringResource(R.string.ui_the_entire_contents_of_memory_md_will_be_deleted_and_83a8ac),
            onDismissRequest = { showClearDialog = false },
            confirmText = stringResource(R.string.memory_clear),
            destructive = true,
            confirmEnabled = !state.isSaving,
            onCancel = { showClearDialog = false },
            onConfirm = {
                showClearDialog = false
                onAction(AgentMemoryAction.Clear)
            },
        )
    }

    state.notice?.let { notice ->
        AdaptiveNoticeDialog(
            show = true,
            title = stringResource(R.string.ui_memory_b55ff5),
            summary = notice,
            buttonText = stringResource(R.string.ui_knew_cb63c6),
            onDismiss = { onAction(AgentMemoryAction.DismissNotice) },
            primary = false,
        )
    }
}

/**
 * Mind 最小入口：总开关（默认关）+ FOCUS/RAPPORT 卷编辑 + 简报列表/编辑。
 * 关闭时只显示开关与说明，卷文件保留不读；保存带 revision，冲突时重载最新内容。
 */
@Composable
private fun MindVolumesSection(assistantId: String) {
    val context = LocalContext.current
    val prefs = remember { Prefs.localAgentPreferences() }
    var mindEnabled by remember { mutableStateOf(Prefs.isMindEnabled()) }
    var pulseEnabled by remember { mutableStateOf(Prefs.isMindPulseEnabled()) }
    var pulseBudget by remember { mutableStateOf(Prefs.mindPulseDailyBudget()) }
    var pulseUsed by remember { mutableStateOf(MindPulseBudget.usedLast24h()) }
    var pulseRunning by remember { mutableStateOf(false) }
    var pulseNotice by remember { mutableStateOf<String?>(null) }
    DisposableEffect(prefs) {
        val target = prefs ?: return@DisposableEffect onDispose {}
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.Keys.AGENT_MIND_ENABLED) mindEnabled = Prefs.isMindEnabled()
            if (key == Prefs.Keys.AGENT_MIND_PULSE_ENABLED ||
                key == Prefs.Keys.AGENT_MIND_ENABLED
            ) {
                pulseEnabled = Prefs.isMindPulseEnabled()
                MindPulseCoordinator.syncSchedule(context)
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val scope = rememberCoroutineScope()
    var focusDraft by remember(assistantId) { mutableStateOf("") }
    var focusRevision by remember(assistantId) { mutableStateOf("") }
    var rapportDraft by remember(assistantId) { mutableStateOf("") }
    var rapportRevision by remember(assistantId) { mutableStateOf("") }
    var briefs by remember(assistantId) { mutableStateOf<List<MindBriefSummary>>(emptyList()) }
    var selectedBriefSlug by remember(assistantId) { mutableStateOf<String?>(null) }
    var briefDraft by remember(assistantId) { mutableStateOf("") }
    var briefRevision by remember(assistantId) { mutableStateOf<String?>(null) }
    var notice by remember(assistantId) { mutableStateOf<String?>(null) }
    var saving by remember(assistantId) { mutableStateOf(false) }
    val savedText = stringResource(R.string.mind_saved)
    val conflictText = stringResource(R.string.mind_conflict)

    suspend fun reload() {
        if (assistantId.isBlank()) return
        withContext(Dispatchers.IO) {
            val focus = MindVaultRepository.snapshot(assistantId, MindVolume.FOCUS)
            val rapport = MindVaultRepository.snapshot(assistantId, MindVolume.RAPPORT)
            val briefList = MindVaultRepository.listBriefs(assistantId)
            withContext(Dispatchers.Main) {
                focusDraft = focus.content
                focusRevision = focus.revision
                rapportDraft = rapport.content
                rapportRevision = rapport.revision
                briefs = briefList
            }
        }
    }

    LaunchedEffect(assistantId, mindEnabled) {
        if (mindEnabled) runCatching { reload() }
    }

    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Column {
            SwitchPref(
                context = context,
                prefs = prefs,
                title = stringResource(R.string.mind_settings_title),
                summary = stringResource(R.string.mind_settings_summary),
                key = Prefs.Keys.AGENT_MIND_ENABLED,
                icon = Icons.Rounded.Psychology,
            )
            if (!mindEnabled) {
                BasicComponent(summary = stringResource(R.string.mind_disabled_summary))
            } else {
                SwitchPref(
                    context = context,
                    prefs = prefs,
                    title = stringResource(R.string.mind_pulse_title),
                    summary = stringResource(R.string.mind_pulse_summary),
                    key = Prefs.Keys.AGENT_MIND_PULSE_ENABLED,
                    icon = Icons.Rounded.Psychology,
                )
                MindSourceSwitches(pulseEnabled = pulseEnabled)
                Column(modifier = Modifier.padding(16.dp)) {
                    val budgetTiers = listOf(10_000, 20_000, 40_000, 80_000, 120_000)
                    OverlayDropdownPreference(
                        items = budgetTiers.map { formatNumber(it) },
                        selectedIndex = budgetTiers.indexOf(pulseBudget)
                            .takeIf { it >= 0 } ?: budgetTiers.indexOf(40_000),
                        title = stringResource(R.string.mind_pulse_budget),
                        summary = stringResource(
                            R.string.mind_pulse_budget_summary,
                            formatNumber(pulseUsed),
                        ),
                        insideMargin = PaddingValues(0.dp),
                        enabled = pulseEnabled,
                        onSelectedIndexChange = { index ->
                            val value = budgetTiers[index]
                            val committed = prefs?.edit()
                                ?.putInt(Prefs.Keys.AGENT_MIND_PULSE_DAILY_BUDGET, value)
                                ?.commit() == true
                            if (committed) pulseBudget = value
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(
                            if (pulseRunning) R.string.mind_pulse_running
                            else R.string.mind_pulse_run_now
                        ),
                        enabled = !pulseRunning && assistantId.isNotBlank(),
                        onClick = {
                            pulseRunning = true
                            pulseNotice = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        MindPulseCoordinator.runPulse(context, manual = true)
                                    }
                                }
                                pulseRunning = false
                                pulseUsed = MindPulseBudget.usedLast24h()
                                pulseNotice = result.getOrNull()?.let { pulse ->
                                    when (pulse.skipReason) {
                                        null -> context.getString(
                                            R.string.mind_pulse_done,
                                            pulse.focusWritten,
                                            pulse.memoryWritten,
                                            pulse.signalMessages,
                                        )
                                        MindPulseCoordinator.SkipReason.NO_SIGNALS ->
                                            context.getString(R.string.mind_pulse_no_signals)
                                        MindPulseCoordinator.SkipReason.NO_MODEL ->
                                            context.getString(R.string.mind_pulse_no_model)
                                        MindPulseCoordinator.SkipReason.CONFLICT ->
                                            context.getString(R.string.mind_pulse_conflict)
                                        MindPulseCoordinator.SkipReason.BUDGET_EXHAUSTED ->
                                            context.getString(
                                                R.string.mind_pulse_budget_exhausted,
                                            )
                                        else -> context.getString(R.string.mind_pulse_failed)
                                    }
                                } ?: result.exceptionOrNull()?.message
                                runCatching { reload() }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                    pulseNotice?.let { text ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = text,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    MindVolumeEditor(
                        title = stringResource(R.string.mind_volume_focus),
                        draft = focusDraft,
                        saving = saving,
                        onDraftChange = { focusDraft = it },
                        onSave = {
                            saving = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        MindVaultRepository.replaceVolumeIfRevision(
                                            assistantId, MindVolume.FOCUS, focusDraft, focusRevision,
                                        )
                                    }
                                }
                                saving = false
                                when (val write = result.getOrNull()) {
                                    is MindWriteResult.Success -> {
                                        focusRevision = write.snapshot.revision
                                        notice = savedText
                                    }
                                    is MindWriteResult.Conflict -> {
                                        notice = conflictText
                                        runCatching { reload() }
                                    }
                                    null -> notice = result.exceptionOrNull()?.message
                                }
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    MindVolumeEditor(
                        title = stringResource(R.string.mind_volume_rapport),
                        draft = rapportDraft,
                        saving = saving,
                        onDraftChange = { rapportDraft = it },
                        onSave = {
                            saving = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        MindVaultRepository.replaceVolumeIfRevision(
                                            assistantId, MindVolume.RAPPORT, rapportDraft, rapportRevision,
                                        )
                                    }
                                }
                                saving = false
                                when (val write = result.getOrNull()) {
                                    is MindWriteResult.Success -> {
                                        rapportRevision = write.snapshot.revision
                                        notice = savedText
                                    }
                                    is MindWriteResult.Conflict -> {
                                        notice = conflictText
                                        runCatching { reload() }
                                    }
                                    null -> notice = result.exceptionOrNull()?.message
                                }
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.mind_briefs_title),
                        style = MiuixTheme.textStyles.body2,
                    )
                    if (briefs.isEmpty()) {
                        Text(
                            text = stringResource(R.string.mind_brief_empty),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                    briefs.forEach { brief ->
                        BasicComponent(
                            title = brief.title.ifBlank { brief.slug },
                            summary = brief.slug,
                            onClick = {
                                scope.launch {
                                    val doc = withContext(Dispatchers.IO) {
                                        MindVaultRepository.readBrief(assistantId, brief.slug)
                                    }
                                    if (doc != null) {
                                        selectedBriefSlug = doc.slug
                                        briefDraft = doc.content
                                        briefRevision = doc.revision
                                    }
                                }
                            },
                        )
                    }
                    if (selectedBriefSlug != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        MindVolumeEditor(
                            title = selectedBriefSlug.orEmpty(),
                            draft = briefDraft,
                            saving = saving,
                            onDraftChange = { briefDraft = it },
                            onSave = {
                                val slug = selectedBriefSlug ?: return@MindVolumeEditor
                                saving = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            MindVaultRepository.writeBrief(
                                                assistantId = assistantId,
                                                slug = slug,
                                                content = briefDraft,
                                                expectedRevision = briefRevision,
                                            )
                                        }
                                    }
                                    saving = false
                                    result.onSuccess { doc ->
                                        briefRevision = doc.revision
                                        notice = savedText
                                        runCatching { reload() }
                                    }.onFailure { failure ->
                                        notice = failure.message
                                    }
                                }
                            },
                        )
                    }
                    notice?.let { text ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = text,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 阶段 2b/3 源级开关：全部默认关；首次开启先弹中文明示，确认后才写入
 * 开关+确认标记；权限缺失时置灰说明，不主动索要权限。
 */
@Composable
private fun MindSourceSwitches(pulseEnabled: Boolean) {
    val context = LocalContext.current
    val prefs = remember { Prefs.localAgentPreferences() }
    var calendarOn by remember {
        mutableStateOf(Prefs.isEnabled(Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE))
    }
    var notificationOn by remember {
        mutableStateOf(Prefs.isEnabled(Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE))
    }
    var deepOn by remember {
        mutableStateOf(Prefs.isEnabled(Prefs.Keys.AGENT_MIND_DEEP_RESEARCH))
    }
    var proactiveOn by remember {
        mutableStateOf(Prefs.isEnabled(Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH))
    }
    var pendingConfirm by remember { mutableStateOf<String?>(null) }
    var excludedDraft by remember {
        mutableStateOf(
            MindSourceCollector.encodeExcludedPackages(
                Prefs.mindNotificationExcludedPackages(),
            ),
        )
    }
    val calendarGranted = remember {
        context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val notificationGranted = remember {
        AgentNotificationHistoryService.isEnabled(context)
    }

    fun setSource(switchKey: String, ackKey: String, value: Boolean) {
        prefs?.edit()?.putBoolean(switchKey, value)
            ?.apply { if (value) putBoolean(ackKey, true) }?.apply()
    }

    @Composable
    fun sourceSwitch(
        titleRes: Int,
        summaryRes: Int,
        confirmRes: Int,
        switchKey: String,
        ackKey: String,
        checked: Boolean,
        permissionGranted: Boolean,
        permissionMissingRes: Int,
        onChange: (Boolean) -> Unit,
    ) {
        SwitchPreference(
            title = stringResource(titleRes),
            summary = stringResource(
                if (permissionGranted) summaryRes else permissionMissingRes,
            ),
            checked = checked,
            enabled = pulseEnabled && permissionGranted,
            onCheckedChange = { value ->
                if (value && !Prefs.isEnabled(ackKey)) {
                    pendingConfirm = switchKey
                } else {
                    setSource(switchKey, ackKey, value)
                    onChange(value)
                }
            },
        )
        AdaptiveConfirmDialog(
            show = pendingConfirm == switchKey,
            title = stringResource(titleRes),
            summary = stringResource(confirmRes),
            confirmText = stringResource(R.string.mind_source_confirm_action),
            onCancel = { pendingConfirm = null },
            onDismissRequest = { pendingConfirm = null },
            onConfirm = {
                setSource(switchKey, ackKey, true)
                onChange(true)
                pendingConfirm = null
            },
        )
    }

    sourceSwitch(
        R.string.mind_calendar_source_title,
        R.string.mind_calendar_source_summary,
        R.string.mind_calendar_source_confirm,
        Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE,
        Prefs.Keys.AGENT_MIND_CALENDAR_SOURCE_ACK,
        calendarOn,
        calendarGranted,
        R.string.mind_calendar_permission_missing,
    ) { calendarOn = it }
    sourceSwitch(
        R.string.mind_notification_source_title,
        R.string.mind_notification_source_summary,
        R.string.mind_notification_source_confirm,
        Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE,
        Prefs.Keys.AGENT_MIND_NOTIFICATION_SOURCE_ACK,
        notificationOn,
        notificationGranted,
        R.string.mind_notification_permission_missing,
    ) { notificationOn = it }
    if (notificationOn) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            TextField(
                value = excludedDraft,
                onValueChange = { excludedDraft = it },
                label = stringResource(R.string.mind_notification_excluded_title),
                useLabelAsPlaceholder = true,
                minLines = 3,
                maxLines = 8,
                textStyle = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.mind_notification_excluded_save),
                onClick = {
                    prefs?.edit()?.putString(
                        Prefs.Keys.AGENT_MIND_NOTIFICATION_EXCLUDED,
                        MindSourceCollector.encodeExcludedPackages(
                            MindSourceCollector.parseExcludedPackages(excludedDraft),
                        ),
                    )?.apply()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
    sourceSwitch(
        R.string.mind_deep_research_title,
        R.string.mind_deep_research_summary,
        R.string.mind_deep_research_confirm,
        Prefs.Keys.AGENT_MIND_DEEP_RESEARCH,
        Prefs.Keys.AGENT_MIND_DEEP_RESEARCH_ACK,
        deepOn,
        permissionGranted = true,
        R.string.mind_deep_research_summary,
    ) { deepOn = it }
    sourceSwitch(
        R.string.mind_proactive_title,
        R.string.mind_proactive_summary,
        R.string.mind_proactive_confirm,
        Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH,
        Prefs.Keys.AGENT_MIND_PROACTIVE_PUSH_ACK,
        proactiveOn,
        permissionGranted = true,
        R.string.mind_proactive_summary,
    ) { proactiveOn = it }
}

@Composable
private fun MindVolumeEditor(
    title: String,
    draft: String,
    saving: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    Text(text = title, style = MiuixTheme.textStyles.body2)
    Spacer(modifier = Modifier.height(8.dp))
    TextField(
        value = draft,
        onValueChange = onDraftChange,
        label = title,
        useLabelAsPlaceholder = true,
        enabled = !saving,
        minLines = 4,
        maxLines = 10,
        textStyle = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(8.dp))
    TextButton(
        text = stringResource(R.string.mind_save),
        enabled = !saving,
        onClick = onSave,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColorsPrimary(),
    )
}

private fun formatBytes(bytes: Int): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_024 * 1_024 -> "%.1f KiB".format(bytes / 1_024.0)
    else -> "%.2f MiB".format(bytes / (1_024.0 * 1_024.0))
}

private fun formatNumber(value: Int): String = NumberFormat.getIntegerInstance().format(value)
