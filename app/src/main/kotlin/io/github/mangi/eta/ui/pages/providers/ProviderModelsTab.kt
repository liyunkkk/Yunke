@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.mangi.eta.ui.pages.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.provider.GeminiModelCapabilities
import io.github.mangi.eta.data.provider.OfficialModelCatalog
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.VisionChatModels
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.provider.ReasoningCapabilityResolver
import io.github.mangi.eta.agent.model.CustomBodyFilter
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.agent.model.oauth.GoogleAntigravityOAuth
import io.github.mangi.eta.agent.model.oauth.OpenAiCodexOAuth
import io.github.mangi.eta.data.repository.RemoteModelFetcher
import io.github.mangi.eta.data.model.SpeechSynthesisModels
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.haptics.TouchHaptics
import io.github.mangi.eta.ui.components.PreferenceIcon
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import io.github.mangi.eta.ui.components.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import io.github.mangi.eta.ui.components.Checkbox
import io.github.mangi.eta.ui.components.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.IconButton
import io.github.mangi.eta.ui.components.InputField
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import io.github.mangi.eta.ui.components.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.TextButton
import io.github.mangi.eta.ui.components.TextField
import io.github.mangi.eta.ui.components.ArrowPreference
import io.github.mangi.eta.ui.components.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import io.github.mangi.eta.ui.components.AdaptiveConfirmDialog
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.coui.CouiNoticeDialog
import io.github.mangi.eta.ui.components.coui.CouiConfirmDialog
import io.github.mangi.eta.ui.components.coui.EtaMaterialCheckbox

private val modelSearchSeparators = Regex("""[^\p{L}\p{N}]+""")
private val allReasoningEffortTiers = listOf(
    ReasoningEffort.MINIMAL,
    ReasoningEffort.LOW,
    ReasoningEffort.MEDIUM,
    ReasoningEffort.HIGH,
    ReasoningEffort.XHIGH,
    ReasoningEffort.MAX,
)

private val modelDialogBodyMaxHeight = 520.dp
private val modelDialogChromeHeight = 112.dp

private fun Modifier.modelDialogScrollableBody(): Modifier = layout { measurable, constraints ->
    // 从弹窗实际约束中为标题、间距和操作栏让出空间，避免横屏时底部按钮被内容挤出边界。
    val fallbackMaxHeight = modelDialogBodyMaxHeight.roundToPx()
    val reservedHeight = modelDialogChromeHeight.roundToPx()
    val maxHeight = if (constraints.hasBoundedHeight) {
        (constraints.maxHeight - reservedHeight)
            .coerceAtLeast(1)
            .coerceAtMost(fallbackMaxHeight)
    } else {
        fallbackMaxHeight
    }
    val placeable = measurable.measure(
        constraints.copy(
            minHeight = constraints.minHeight.coerceAtMost(maxHeight),
            maxHeight = maxHeight,
        ),
    )
    layout(placeable.width, placeable.height) {
        placeable.place(0, 0)
    }
}

internal fun contextWindowInputError(
    value: String,
    errorMessage: String = "Context window must be a positive integer",
): String? {
    val normalized = value.trim()
    if (normalized.isEmpty()) return null
    return if (normalized.toIntOrNull()?.let { it > 0 } == true) {
        null
    } else {
        errorMessage
    }
}

internal fun filterProviderModels(models: List<Model>, query: String): List<Model> {
    val queryTokens = query.lowercase().split(modelSearchSeparators).filter(String::isNotBlank)
    return models
        .sortedBy { it.sortOrder }
        .filter { model ->
            if (queryTokens.isEmpty()) {
                true
            } else {
                val searchableFields = listOf(model.displayName, model.modelId).map { field ->
                    field.lowercase().filter(Char::isLetterOrDigit)
                }
                queryTokens.all { token ->
                    searchableFields.any { field -> field.containsCharactersInOrder(token) }
                }
            }
        }
}

private fun String.containsCharactersInOrder(query: String): Boolean {
    var queryIndex = 0
    for (character in this) {
        if (character == query[queryIndex]) {
            queryIndex++
            if (queryIndex == query.length) return true
        }
    }
    return false
}

@Composable
internal fun ProviderModelsTab(
    provider: ProviderSetting,
    scope: CoroutineScope,
    scrollBehavior: ScrollBehavior,
    contentSidePadding: Dp,
    currentModelId: String? = null,
    onSelectCurrent: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val isVertex = provider is GeminiProviderSetting && provider.isVertexAi
    val storedModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsState(initial = null)
    val selectedTranslationProviderId by RuntimeConfigRepository
        .selectedTranslationProviderIdFlow().collectAsState(initial = null)
    val selectedTranslationModelId by RuntimeConfigRepository
        .selectedTranslationModelIdFlow().collectAsState(initial = null)
    val selectedModelId = currentModelId?.takeIf { it.isNotBlank() } ?: storedModelId
    var isFetching by remember { mutableStateOf(false) }
    var isMutatingModel by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var editingModel by remember { mutableStateOf<Model?>(null) }
    var isCreatingModel by remember { mutableStateOf(false) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var modelPendingDelete by remember { mutableStateOf<Model?>(null) }
    var selectionMode by remember(provider.id) { mutableStateOf(false) }
    var selectedModelIds by remember(provider.id) { mutableStateOf(setOf<String>()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var modelSearchQuery by remember(provider.id) { mutableStateOf("") }
    var remoteCandidates by remember(provider.id) { mutableStateOf<List<Model>?>(null) }
    val normalizedModelSearchQuery = modelSearchQuery.trim()
    val filteredModels = remember(provider.models, modelSearchQuery) {
        filterProviderModels(provider.models, modelSearchQuery)
    }

    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = selectionMode,
        onBackCompleted = {
            selectionMode = false
            selectedModelIds = emptySet()
        },
    )

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = contentSidePadding,
                end = contentSidePadding,
            ),
            overscrollEffect = null,
        ) {
            item(key = "actions", contentType = "section") {
                ProviderSection(title = stringResource(R.string.ui_model_management_183414)) {
                    if (provider is GeminiProviderSetting) {
                        ArrowPreference(
                            title = "补入 Gemini 内置预设",
                            summary = if (isVertex) "仅列出当前地域支持的 Gemini 4 模型；保留已有同 ID 配置" else "使用内置 Gemini 模型目录",
                            enabled = !isFetching && !isMutatingModel,
                            onClick = {
                                scope.launch {
                                    isMutatingModel = true
                                    try {
                                        val models = OfficialModelCatalog.modelsForProvider(provider)
                                        val existing = provider.models.map { it.modelId.trim().lowercase() }.toSet()
                                        val additions = models.filter { it.modelId.trim().lowercase() !in existing }
                                        ModelRepository.addSelectedRemoteModels(provider.id, additions)
                                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                                        message = "已补入 ${additions.size} 个内置模型"
                                    } catch (cancelled: CancellationException) { throw cancelled }
                                    catch (failure: Exception) { message = failure.message ?: "补入模型失败" }
                                    finally { isMutatingModel = false }
                                }
                            },
                        )
                    }
                    ArrowPreference(
                        title = if (isFetching) context.getString(R.string.page_retrieving_a880c9) else context.getString(R.string.page_automatically_pull_from_remote_f883d0),
                        summary = if (isVertex) "Vertex AI API Key 使用内置预设或手动添加模型" else stringResource(R.string.provider_models_endpoint_summary, provider.baseUrl),
                        enabled = !isVertex && !isFetching && !isMutatingModel && !SpeechSynthesisModels.isSpeechOnlyProvider(provider),
                        startAction = {
                            PreferenceIcon(
                                icon = Icons.Rounded.CloudDownload,
                                enabled = !isFetching && !isMutatingModel,
                            )
                        },
                        onClick = {
                            scope.launch {
                                isFetching = true
                                message = null
                                try {
                                    val requestProvider = if (GoogleAntigravityOAuth.usesBackend(provider)) {
                                        GoogleAntigravityOAuth.withResolvedAuth(context, provider)
                                    } else {
                                        OpenAiCodexOAuth.withResolvedAuth(context, provider)
                                    }
                                    val models = RemoteModelFetcher.fetch(requestProvider).getOrElse { throwable ->
                                        message = context.getString(
                                            R.string.provider_error,
                                            throwable.message ?: throwable.javaClass.simpleName,
                                        )
                                        return@launch
                                    }
                                    val chatModels = models.filter(RemoteModelFetcher::isCatalogModel)
                                    val syncResult = ModelRepository.syncRemoteModels(
                                        provider.id,
                                        chatModels,
                                        includeNewModels = false,
                                    )
                                    if (syncResult.applied) {
                                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                                    }
                                    val syncMessage = if (syncResult.applied) {
                                        context.getString(
                                            R.string.provider_models_sync_summary,
                                            syncResult.fetchedCount,
                                            syncResult.removedCount,
                                        )
                                    } else null
                                    val existingKeys = ModelRepository.modelsByProvider(provider.id)
                                        .map { it.modelId.trim().lowercase() }.toSet()
                                    val fresh = chatModels
                                        .distinctBy { it.modelId.trim().lowercase() }
                                        .filter { it.modelId.trim().lowercase() !in existingKeys }
                                    val filteredCount = models.size - chatModels.size
                                    if (fresh.isEmpty()) {
                                        message = if (chatModels.isEmpty()) {
                                            context.getString(R.string.page_the_remote_end_did_not_return_a_usable_conversation__781487)
                                        } else {
                                            syncMessage ?: context.getString(R.string.provider_remote_none_new)
                                        }
                                    } else {
                                        remoteCandidates = fresh
                                        message = if (filteredCount > 0) {
                                            listOfNotNull(
                                                syncMessage,
                                                context.getString(
                                                    R.string.provider_models_fetched_filtered,
                                                    chatModels.size,
                                                    filteredCount,
                                                ),
                                            ).joinToString("\n")
                                        } else syncMessage
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (throwable: Throwable) {
                                    message = context.getString(
                                        R.string.provider_error,
                                        throwable.message ?: context.getString(R.string.provider_sync_failed),
                                    )
                                } finally {
                                    isFetching = false
                                }
                            }
                        },
                    )

                    ArrowPreference(
                        title = stringResource(R.string.ui_add_custom_model_a5ddc0),
                        summary = stringResource(R.string.ui_manually_fill_in_the_display_name_and_model_id_077a7b),
                        enabled = !isFetching && !isMutatingModel,
                        startAction = {
                            PreferenceIcon(
                                icon = Icons.Rounded.Add,
                                enabled = !isFetching && !isMutatingModel,
                            )
                        },
                        onClick = {
                            editorError = null
                            isCreatingModel = true
                            editingModel = Model(
                                id = "",
                                modelId = "",
                                displayName = context.getString(R.string.page_custom_model_25be0f),
                            )
                        },
                    )
                    message?.let {
                        HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                        Text(
                            text = it,
                            style = MiuixTheme.textStyles.footnote2,
                            color = if (it.startsWith(context.getString(R.string.page_fail_3e3c80))) StatusError else StatusSuccess,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            item(key = "model_search", contentType = "search") {
                InputField(
                    query = modelSearchQuery,
                    onQueryChange = { modelSearchQuery = it },
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(R.string.ui_search_model_df5586),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(top = 12.dp, bottom = 8.dp),
                )
            }

            val modelListTitle = if (normalizedModelSearchQuery.isBlank()) {
                context.getString(R.string.provider_model_list_count, provider.models.size)
            } else {
                context.getString(
                    R.string.provider_model_list_matches,
                    filteredModels.size,
                    provider.models.size,
                )
            }
            if (provider.models.isEmpty() || filteredModels.isEmpty()) {
                item(key = "models_empty", contentType = "empty") {
                    ProviderSection(
                        title = modelListTitle,
                        modifier = Modifier.padding(bottom = 24.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (provider.models.isEmpty()) {
                                    context.getString(R.string.page_there_is_no_model_yet_please_pull_it_from_the_remote_ced865)
                                } else {
                                    context.getString(R.string.page_no_matching_model_found_ae7e96)
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                item(key = "models_title", contentType = "section_title") {
                    val view = LocalView.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SmallTitle(modelListTitle)
                        }
                        if (selectionMode) {
                            Text(
                                text = stringResource(R.string.page_select_all_3e44b2),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable(
                                        enabled = !isFetching && !isMutatingModel,
                                        onClick = {
                                            TouchHaptics.click(view)
                                            selectedModelIds = if (
                                                filteredModels.isNotEmpty() &&
                                                selectedModelIds.containsAll(filteredModels.map { it.id })
                                            ) {
                                                emptySet()
                                            } else {
                                                filteredModels.mapTo(mutableSetOf()) { it.id }
                                            }
                                        },
                                    )
                                    .padding(end = 16.dp),
                            )
                        }
                    }
                }
                itemsIndexed(
                    items = filteredModels,
                    key = { _, model -> "model:${model.id}" },
                    contentType = { _, _ -> "model" },
                ) { index, model ->
                    ModelListGroupItem(
                        isFirst = index == 0,
                        isLast = index == filteredModels.lastIndex,
                    ) {
                        val isTranslation =
                            provider.id == selectedTranslationProviderId &&
                                model.id == selectedTranslationModelId
                        ModelListItem(
                            model = model,
                            enabled = !isFetching && !isMutatingModel,
                            isSelected = model.id == selectedModelId,
                            isTranslationSelected = isTranslation,
                            selectionMode = selectionMode,
                            checked = model.id in selectedModelIds,
                            onToggleChecked = {
                                selectedModelIds = if (model.id in selectedModelIds) {
                                    selectedModelIds - model.id
                                } else {
                                    selectedModelIds + model.id
                                }
                            },
                            onEnterSelection = {
                                selectionMode = true
                                selectedModelIds = setOf(model.id)
                            },
                            onEdit = {
                                editorError = null
                                isCreatingModel = false
                                editingModel = model
                            },
                            onSetCurrent = {
                                onSelectCurrent?.invoke(model.id)
                                scope.launch {
                                    RuntimeConfigRepository.setSelectedModelId(model.id)
                                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                                }
                            },
                            onSetTranslation = {
                                scope.launch {
                                    if (isTranslation) {
                                        RuntimeConfigRepository.setSelectedTranslationModelId(null)
                                        RuntimeConfigRepository.setSelectedTranslationProviderId(null)
                                    } else {
                                        RuntimeConfigRepository.setSelectedTranslationModelId(model.id)
                                    }
                                }
                            },
                        )
                    }
                }
                item(key = "models_section_gap", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
                // 多选操作栏悬浮在底部时，预留高度避免遮挡最后一个列表项；其余情况与大圆角屏幕下沿保持间距
                Spacer(
                    modifier = Modifier
                        .height(if (selectionMode) 88.dp else 24.dp)
                        .navigationBarsPadding(),
                )
            }
        }

        AnimatedVisibility(
            visible = selectionMode,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            ModelSelectionBar(
                selectedCount = selectedModelIds.size,
                enabled = !isFetching && !isMutatingModel,
                onDelete = { showBatchDeleteDialog = true },
                onExit = {
                    selectionMode = false
                    selectedModelIds = emptySet()
                },
            )
        }
    }

    editingModel?.let { model ->
        ModelEditDialog(
            provider = provider,
            model = model,
            isNew = isCreatingModel,
            isSaving = isMutatingModel,
            error = editorError,
            onDismiss = {
                if (!isMutatingModel) editingModel = null
            },
            onSubmit = { updated ->
                if (isMutatingModel) return@ModelEditDialog
                scope.launch {
                    isMutatingModel = true
                    editorError = null
                    try {
                        val saved = ModelRepository.saveModel(provider.id, updated)
                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                        editingModel = null
                        message = context.getString(R.string.provider_model_saved, saved.displayName)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (throwable: Throwable) {
                        editorError = throwable.message ?: context.getString(R.string.page_save_failed_40525a)
                    } finally {
                        isMutatingModel = false
                    }
                }
            },
            onDelete = if (isCreatingModel) null else {
                {
                    modelPendingDelete = model
                    editingModel = null
                }
            },
        )
    }

    modelPendingDelete?.let { model ->
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.ui_delete_model_cf24da),
            summary = stringResource(R.string.provider_model_delete_summary, model.displayName),
            onDismissRequest = { if (!isMutatingModel) modelPendingDelete = null },
            confirmText = if (isMutatingModel) context.getString(R.string.page_deleting_6f941d) else context.getString(R.string.page_delete_3755f5),
            cancelEnabled = !isMutatingModel,
            confirmEnabled = !isMutatingModel,
            destructive = true,
            onCancel = { modelPendingDelete = null },
            onConfirm = {
                    scope.launch {
                        isMutatingModel = true
                        try {
                            ModelRepository.deleteModel(provider.id, model.id)
                            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                            message = context.getString(R.string.provider_model_deleted, model.displayName)
                            modelPendingDelete = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (throwable: Throwable) {
                            message = context.getString(
                                R.string.provider_error,
                                throwable.message ?: context.getString(R.string.provider_delete_failed),
                            )
                            modelPendingDelete = null
                        } finally {
                            isMutatingModel = false
                        }
                    }
                },
        )
    }

    remoteCandidates?.let { candidates ->
        RemoteModelPickDialog(
            models = candidates,
            onDismiss = { remoteCandidates = null },
            onConfirm = { selected ->
                remoteCandidates = null
                scope.launch {
                    isMutatingModel = true
                    try {
                        val added = ModelRepository.addSelectedRemoteModels(provider.id, selected)
                        if (added > 0) {
                            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                        }
                        message = context.resources.getQuantityString(
                            R.plurals.provider_models_added,
                            added,
                            added,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (throwable: Throwable) {
                        message = context.getString(
                            R.string.provider_error,
                            throwable.message ?: context.getString(R.string.provider_sync_failed),
                        )
                    } finally {
                        isMutatingModel = false
                    }
                }
            },
        )
    }

    if (showBatchDeleteDialog) {
        AdaptiveConfirmDialog(
            show = true,
            title = stringResource(R.string.ui_delete_model_cf24da),
            summary = pluralStringResource(
                R.plurals.provider_selected_delete_summary,
                selectedModelIds.size,
                selectedModelIds.size,
            ),
            onDismissRequest = { if (!isMutatingModel) showBatchDeleteDialog = false },
            confirmText = if (isMutatingModel) context.getString(R.string.page_deleting_6f941d) else context.getString(R.string.page_delete_3755f5),
            cancelEnabled = !isMutatingModel,
            confirmEnabled = !isMutatingModel,
            destructive = true,
            onCancel = { showBatchDeleteDialog = false },
            onConfirm = {
                    scope.launch {
                        val deletedCount = selectedModelIds.size
                        isMutatingModel = true
                        try {
                            ModelRepository.deleteModels(provider.id, selectedModelIds)
                            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                            message = context.resources.getQuantityString(
                                R.plurals.provider_models_deleted,
                                deletedCount,
                                deletedCount,
                            )
                            showBatchDeleteDialog = false
                            selectionMode = false
                            selectedModelIds = emptySet()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (throwable: Throwable) {
                            message = context.getString(
                                R.string.provider_error,
                                throwable.message ?: context.getString(R.string.provider_delete_failed),
                            )
                            showBatchDeleteDialog = false
                        } finally {
                            isMutatingModel = false
                        }
                    }
                },
        )
    }
}

@Composable
private fun ModelListGroupItem(
    isFirst: Boolean,
    isLast: Boolean,
    content: @Composable () -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surfaceContainer
    val contentColor = MiuixTheme.colorScheme.onSurfaceContainer
    val cornerRadius = CardDefaults.CornerRadius
    val surfaceModifier = if (isFirst || isLast) {
        Modifier.squircleSurface(
            color = surfaceColor,
            topStart = if (isFirst) cornerRadius else 0.dp,
            topEnd = if (isFirst) cornerRadius else 0.dp,
            bottomEnd = if (isLast) cornerRadius else 0.dp,
            bottomStart = if (isLast) cornerRadius else 0.dp,
        )
    } else {
        Modifier.background(surfaceColor)
    }

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .then(surfaceModifier),
        ) {
            content()
        }
    }
}

/** 多选模式底部悬浮操作栏：退出在左，已选数量其次，全选与删除在右；删除沿用统一破坏性配色。 */
@Composable
private fun ModelSelectionBar(
    selectedCount: Int,
    enabled: Boolean,
    onDelete: () -> Unit,
    onExit: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                text = stringResource(R.string.ui_delete_3755f5),
                enabled = selectedCount > 0 && enabled,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(
                    color = MiuixTheme.colorScheme.error,
                    textColor = MiuixTheme.colorScheme.onError,
                ),
                onClick = onDelete,
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onExit,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ModelListItem(
    model: Model,
    enabled: Boolean,
    isSelected: Boolean,
    isTranslationSelected: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    onToggleChecked: () -> Unit,
    onEnterSelection: () -> Unit,
    onEdit: () -> Unit,
    onSetCurrent: () -> Unit,
    onSetTranslation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = enabled,
                onClick = {
                    TouchHaptics.click(view)
                    if (selectionMode) onToggleChecked() else onSetCurrent()
                },
                onLongClick = {
                    TouchHaptics.longPress(view)
                    if (selectionMode) onToggleChecked() else onEnterSelection()
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.displayName,
                style = MiuixTheme.textStyles.headline1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = model.modelId,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            ) {
                capabilityTags(model).forEach { tag ->
                    TagChip(text = tag)
                }
                if (isSelected) {
                    TagChip(text = stringResource(R.string.ui_current_25e74d), tone = TagChipTone.Emphasized)
                }
                if (isTranslationSelected) {
                    TagChip(
                        text = stringResource(R.string.functional_model_translation),
                        tone = TagChipTone.Emphasized,
                    )
                }
            }
        }
        if (selectionMode) {
            Checkbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = {
                    TouchHaptics.click(view)
                    onToggleChecked()
                },
                enabled = enabled,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.wrapContentWidth(),
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = context.getString(R.string.page_current_model_a0af8f),
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .size(20.dp),
                    )
                }
                OverlayIconDropdownMenu(
                    entry = DropdownEntry(
                        items = listOf(
                            DropdownItem(
                                text = if (isTranslationSelected) {
                                    stringResource(R.string.screen_translation_cleared_translation_api)
                                } else {
                                    stringResource(R.string.functional_model_set_as_translation)
                                },
                                enabled = enabled,
                                onClick = onSetTranslation,
                            ),
                        ),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                }
                IconButton(
                    onClick = {
                        TouchHaptics.click(view)
                        onEdit()
                    },
                    enabled = enabled,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.ui_edit_model_parameters_ba4864),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelEditDialog(
    provider: ProviderSetting,
    model: Model,
    isNew: Boolean,
    isSaving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (Model) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var displayName by remember(model.id, isNew) { mutableStateOf(model.displayName) }
    var modelId by remember(model.id, isNew) { mutableStateOf(model.modelId) }
    var contextWindowOverrideText by remember(model.id, isNew) {
        mutableStateOf(model.contextWindowOverride?.toString().orEmpty())
    }
    var maxOutputTokensText by remember(model.id, isNew) {
        mutableStateOf(model.effectiveMaxOutputTokens?.toString().orEmpty())
    }
    var customBodyJson by remember(model.id, isNew) {
        mutableStateOf(CustomBodyFilter.formatJsonObject(model.customBody))
    }
    var customBodyExpanded by remember(model.id, isNew) { mutableStateOf(false) }
    val automaticReasoning = remember(model.id, model.modelId, model.reasoning, model.reasoningCapabilities) {
        if (provider is GeminiProviderSetting) GeminiModelCapabilities.reasoningCapabilities(model.modelId)
        else ReasoningCapabilityResolver.automaticCapabilities(model)
    }
    val suggestedReasoning = remember(model.id, model.modelId, model.reasoning, model.reasoningCapabilities) {
        if (provider is GeminiProviderSetting) GeminiModelCapabilities.requestReasoningCapabilities(model.modelId)
        else ReasoningCapabilityResolver.suggestedCapabilities(model)
    }
    var reasoningOverrideActive by remember(model.id, isNew) {
        mutableStateOf(
            model.reasoningOverride != null || model.reasoningCapabilitiesOverride != null
        )
    }
    var reasoningEnabled by remember(model.id, isNew) {
        mutableStateOf(
            when {
                model.reasoningOverride == false -> false
                model.supportsReasoning -> true
                else -> automaticReasoning != null
            }
        )
    }
    val automaticVision = remember(model.id, modelId, model.attachment, model.inputModalities) {
        modelId.trim() == model.modelId && VisionChatModels.matches(model)
    }
    var visionOverrideActive by remember(model.id, isNew) {
        mutableStateOf(model.visionOverride != null)
    }
    var visionEnabled by remember(model.id, isNew) {
        mutableStateOf(model.supportsVision)
    }
    LaunchedEffect(automaticVision, visionOverrideActive) {
        if (!visionOverrideActive) visionEnabled = automaticVision
    }
    val vertexModelError = if (provider is GeminiProviderSetting && provider.isVertexAi &&
        modelId.isNotBlank() && !GeminiModelCapabilities.isGemini4(modelId)) "Vertex AI 对话仅支持 Gemini 4 系列模型" else null
    val contextError = contextWindowInputError(
        contextWindowOverrideText,
        context.getString(R.string.page_the_context_length_must_be_a_positive_integer_06ca7a),
    )
    val maxOutputValue = maxOutputTokensText.trim().takeIf(String::isNotEmpty)?.toIntOrNull()
    val maxOutputError = if (
        maxOutputTokensText.isNotBlank() && (maxOutputValue == null || maxOutputValue <= 0)
    ) {
        context.getString(R.string.provider_i18n_max_output_tokens_invalid)
    } else {
        null
    }
    val customBodyParsed = remember(customBodyJson) { CustomBodyFilter.parseJsonObject(customBodyJson) }
    val customBodyError = (customBodyParsed as? CustomBodyFilter.ParseResult.Invalid)
        ?.let { customBodyErrorMessage(context, it.error) }

    fun resetAutomaticReasoning() {
        reasoningOverrideActive = false
        reasoningEnabled = automaticReasoning != null
    }

    fun updated(): Model = model.copy(
        displayName = displayName.trim(),
        modelId = modelId.trim(),
        contextWindowOverride = contextWindowOverrideText.trim()
            .takeIf(String::isNotEmpty)
            ?.toInt(),
        maxOutputTokensOverride = maxOutputValue?.takeUnless { it == model.maxOutputTokens },
        customBody = (customBodyParsed as CustomBodyFilter.ParseResult.Valid).entries,
        visionOverride = if (visionOverrideActive) visionEnabled else null,
        attachment = model.attachment.takeIf { modelId.trim() == model.modelId },
        inputModalities = if (modelId.trim() == model.modelId) model.inputModalities else listOf(Model.TEXT_MODALITY),
        reasoningOverride = reasoningEnabled.takeIf { reasoningOverrideActive },
        reasoningCapabilitiesOverride = if (reasoningOverrideActive && reasoningEnabled) {
            (model.effectiveReasoningCapabilities ?: suggestedReasoning).copy(
                supportedEfforts = if (provider is GeminiProviderSetting) {
                    if (provider.isVertexAi) GeminiModelCapabilities.requestReasoningCapabilities(modelId).supportedEfforts
                    else GeminiModelCapabilities.configurableEfforts
                } else allReasoningEffortTiers,
                defaultEffort = model.effectiveReasoningCapabilities
                    ?.defaultEffort
                    ?.takeIf { it != ReasoningEffort.OFF }
                    ?: suggestedReasoning.defaultEffort
                    ?: ReasoningEffort.MEDIUM,
                defaultEnabled = true,
                mandatory = provider is GeminiProviderSetting,
                canDisable = provider !is GeminiProviderSetting,
            )
        } else {
            null
        },
    )

    AdaptiveConfirmDialog(
        show = true,
        title = if (isNew) context.getString(R.string.page_add_model_532a64) else context.getString(R.string.page_edit_model_29e31e),
        onDismissRequest = { if (!isSaving) onDismiss() },
        confirmText = if (isSaving) context.getString(R.string.page_saving_d70d42) else context.getString(R.string.page_save_fadf24),
        confirmEnabled = !isSaving &&
                displayName.isNotBlank() &&
                modelId.isNotBlank() &&
                contextError == null && maxOutputError == null &&
                customBodyError == null && vertexModelError == null,
        cancelEnabled = !isSaving,
        onCancel = onDismiss,
        onConfirm = { onSubmit(updated()) },
    ) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .modelDialogScrollableBody()
                    .scrollEndHaptic()
                    .verticalScroll(rememberScrollState()),
            ) {
                TextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = stringResource(R.string.ui_display_name_ed16be),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = "Model ID",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextField(
                    value = contextWindowOverrideText,
                    onValueChange = { contextWindowOverrideText = it },
                    label = stringResource(R.string.ui_context_length_tokens_227860),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                (vertexModelError ?: contextError)?.let { validationError ->
                    Text(
                        text = validationError,
                        style = MiuixTheme.textStyles.footnote2,
                        color = StatusError,
                    )
                }
                Text(
                    text = stringResource(R.string.ui_this_value_is_used_for_session_clipping_and_context__c3f9e7),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                TextField(
                    value = maxOutputTokensText,
                    onValueChange = { maxOutputTokensText = it },
                    label = stringResource(R.string.provider_i18n_max_output_tokens_label),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                val maxOutputHint = maxOutputError ?: model.maxOutputTokens
                    ?.takeIf { maxOutputTokensText.isBlank() }
                    ?.let { catalog ->
                        context.getString(
                            R.string.provider_i18n_max_output_tokens_fallback,
                            formatCompactTokenCount(catalog),
                        )
                    }
                maxOutputHint?.let { hint ->
                    Text(
                        text = hint,
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (maxOutputError != null) {
                            StatusError
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                ProviderCustomBodySection(
                    customBodyJson = customBodyJson,
                    onCustomBodyJsonChange = { customBodyJson = it },
                    expanded = customBodyExpanded,
                    onExpandedChange = { customBodyExpanded = it },
                    summary = stringResource(R.string.provider_i18n_custom_body_model_summary),
                    thinkingEnabled = reasoningEnabled,
                    enabled = !isSaving,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        checked = reasoningEnabled,
                        onCheckedChange = { enabled ->
                            reasoningOverrideActive = true
                            reasoningEnabled = enabled
                        },
                        title = stringResource(R.string.ui_support_thinking_5b9e4c),
                        summary = if (reasoningOverrideActive) {
                            context.getString(R.string.page_covered_model_automatic_capabilities_3fa7d4)
                        } else {
                            stringResource(
                                if (automaticReasoning != null) {
                                    R.string.provider_auto_reasoning_supported
                                } else {
                                    R.string.provider_auto_reasoning_unknown
                                },
                            )
                        },
                        enabled = !isSaving,
                    )
                    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    SwitchPreference(
                        checked = visionEnabled,
                        onCheckedChange = { enabled ->
                            visionOverrideActive = true
                            visionEnabled = enabled
                        },
                        title = stringResource(R.string.ui_support_vision),
                        summary = if (visionOverrideActive) {
                            context.getString(R.string.page_covered_model_automatic_capabilities_3fa7d4)
                        } else {
                            stringResource(
                                if (automaticVision) {
                                    R.string.provider_auto_vision_supported
                                } else {
                                    R.string.provider_auto_vision_unknown
                                },
                            )
                        },
                        enabled = !isSaving,
                    )
                }
                error?.let { message ->
                    Text(
                        text = message,
                        style = MiuixTheme.textStyles.footnote2,
                        color = StatusError,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (reasoningOverrideActive) {
                    TextButton(
                        text = stringResource(R.string.ui_restore_automatic_8d4e1e),
                        onClick = {
                            TouchHaptics.click(view)
                            resetAutomaticReasoning()
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                onDelete?.let { delete ->
                    TextButton(
                        text = stringResource(R.string.ui_delete_model_cf24da),
                        onClick = {
                            TouchHaptics.click(view)
                            delete()
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        colors = ButtonDefaults.textButtonColorsPrimary(
                            color = MiuixTheme.colorScheme.error,
                            textColor = MiuixTheme.colorScheme.onError,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun showsReasoningTag(model: Model): Boolean {
    if (model.reasoningOverride == false) return false
    if (model.supportsReasoning) return true
    return ReasoningCapabilityResolver.resolve(
        sourceType = ProviderSourceTypes.CUSTOM,
        model = model,
    ) != null
}

@Composable
private fun capabilityTags(model: Model): List<String> {
    val context = LocalContext.current
    return buildList {
    add(
        model.effectiveContextWindow?.let { contextWindow ->
            stringResource(
                R.string.provider_context_tag,
                formatCompactTokenCount(contextWindow),
            )
        } ?: context.getString(R.string.page_context_unknown_b6ae7b)
    )
    if (showsReasoningTag(model)) add(context.getString(R.string.page_support_thinking_5b9e4c))
    }
}

@Composable
private fun RemoteModelPickDialog(
    models: List<Model>,
    onDismiss: () -> Unit,
    onConfirm: (List<Model>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedKeys by remember(models) { mutableStateOf(emptySet<String>()) }
    val visible = remember(models, query) {
        val needle = query.trim()
        if (needle.isEmpty()) models
        else models.filter { model ->
            model.displayName.contains(needle, ignoreCase = true) ||
                model.modelId.contains(needle, ignoreCase = true)
        }
    }
    fun keyOf(model: Model) = model.modelId.trim().lowercase()
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) CouiConfirmDialog(
        visible = true,
        message = null,
        title = stringResource(R.string.provider_remote_pick_title),
        confirmText = stringResource(R.string.provider_remote_add),
        cancelText = stringResource(R.string.action_cancel),
        onConfirm = { onConfirm(models.filter { keyOf(it) in selectedKeys }) },
        onDismissRequest = { onDismiss() },
    ) {
        Column(Modifier.fillMaxWidth().height(420.dp)) {
                io.github.mangi.eta.ui.components.coui.CouiTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = stringResource(R.string.ui_search_model_df5586),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        selectedKeys = selectedKeys + visible.map(::keyOf)
                    }) { MaterialText(stringResource(R.string.provider_remote_select_all)) }
                    TextButton(onClick = {
                        val visibleKeys = visible.map(::keyOf).toSet()
                        val kept = selectedKeys - visibleKeys
                        val flipped = visibleKeys - selectedKeys
                        selectedKeys = kept + flipped
                    }) { MaterialText(stringResource(R.string.provider_remote_invert)) }
                    Spacer(Modifier.weight(1f))
                    MaterialText(
                        "${selectedKeys.size}/${models.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(visible, key = { keyOf(it) }) { model ->
                        val key = keyOf(model)
                        val checked = key in selectedKeys
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selectedKeys = if (checked) selectedKeys - key else selectedKeys + key
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EtaMaterialCheckbox(checked = checked, onCheckedChange = { on ->
                                selectedKeys = if (on) selectedKeys + key else selectedKeys - key
                            })
                            Column(Modifier.weight(1f)) {
                                MaterialText(model.displayName.ifBlank { model.modelId }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (model.displayName.isNotBlank() && model.displayName != model.modelId) {
                                    MaterialText(
                                        model.modelId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
    } else AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { MaterialText(stringResource(R.string.provider_remote_pick_title)) },
        text = {
            Column(Modifier.fillMaxWidth().height(420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { MaterialText(stringResource(R.string.ui_search_model_df5586)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        selectedKeys = selectedKeys + visible.map(::keyOf)
                    }) { MaterialText(stringResource(R.string.provider_remote_select_all)) }
                    TextButton(onClick = {
                        val visibleKeys = visible.map(::keyOf).toSet()
                        val kept = selectedKeys - visibleKeys
                        val flipped = visibleKeys - selectedKeys
                        selectedKeys = kept + flipped
                    }) { MaterialText(stringResource(R.string.provider_remote_invert)) }
                    Spacer(Modifier.weight(1f))
                    MaterialText(
                        "${selectedKeys.size}/${models.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(visible, key = { keyOf(it) }) { model ->
                        val key = keyOf(model)
                        val checked = key in selectedKeys
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selectedKeys = if (checked) selectedKeys - key else selectedKeys + key
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EtaMaterialCheckbox(checked = checked, onCheckedChange = { on ->
                                selectedKeys = if (on) selectedKeys + key else selectedKeys - key
                            })
                            Column(Modifier.weight(1f)) {
                                MaterialText(model.displayName.ifBlank { model.modelId }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (model.displayName.isNotBlank() && model.displayName != model.modelId) {
                                    MaterialText(
                                        model.modelId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(models.filter { keyOf(it) in selectedKeys }) },
                enabled = selectedKeys.isNotEmpty(),
            ) { MaterialText(stringResource(R.string.provider_remote_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { MaterialText(stringResource(R.string.action_cancel)) }
        },
    )
}
