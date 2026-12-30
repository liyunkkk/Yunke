package io.github.mangi.eta.ui.screens.workbench

import androidx.compose.runtime.Immutable
import io.github.mangi.eta.agent.deliverable.PresentFilesActivityPayload
import io.github.mangi.eta.agent.deliverable.PresentFilesToolCatalog
import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.terminal.FileActivityPayload
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.isResumeAfterCompress
import io.github.mangi.eta.ui.model.isSteerSupplement
import java.io.File
import java.util.Locale

internal enum class WorkbenchTab(val label: String) {
    TRACE("轨迹"),
    FILES("文件"),
    PROGRESS("进度"),
    SUBAGENTS("子代理"),
}

internal enum class WorkbenchStepKind(
    val badge: String,
    val label: String,
) {
    THINKING("思", "思考"),
    READ("读", "读取"),
    WRITE("写", "编辑"),
    TERMINAL("终", "终端"),
    DELIVER("交", "交付"),
    BROWSER("网", "网页"),
    SUBAGENT("代", "代理"),
    DEVICE("控", "操控"),
    OTHER("工", "工具"),
}

internal enum class WorkbenchFileSource(val tag: String) {
    DELIVERABLE("交付"),
    GENERATED_IMAGE("预览"),
    EDITED("修改"),
    ATTACHMENT("附件"),
    REFERENCED("引用"),
}

@Immutable
internal data class WorkbenchStepUi(
    val id: String,
    val kind: WorkbenchStepKind,
    val summary: String,
    val detail: String?,
    val status: ToolActivityStatusUi,
    val durationMs: Long?,
    val durationLabel: String,
    val barFraction: Float,
)

@Immutable
internal data class WorkbenchRoundUi(
    val roundNumber: Int,
    val userMessageId: String,
    val promptTitle: String,
    val durationMs: Long,
    val stepCount: Int,
    val toolCallCount: Int,
    val deliveredFileCount: Int,
    val isStreaming: Boolean,
    val steps: List<WorkbenchStepUi>,
)

@Immutable
internal data class WorkbenchSessionFileUi(
    val path: String,
    val displayPath: String,
    val fileName: String,
    val extension: String,
    val sizeBytes: Long,
    val description: String,
    val source: WorkbenchFileSource,
    val isImage: Boolean,
)

@Immutable
internal data class SessionWorkbenchSnapshot(
    val title: String,
    val roundCount: Int,
    val totalDurationMs: Long,
    val totalStepCount: Int,
    val sessionFiles: List<WorkbenchSessionFileUi>,
    val deliverableFiles: List<WorkbenchSessionFileUi>,
    val rounds: List<WorkbenchRoundUi>,
) {
    val changedFileCount: Int get() = sessionFiles.size
}

internal fun buildSessionWorkbenchSnapshot(
    title: String,
    messages: List<AgentChatMessageUi>,
): SessionWorkbenchSnapshot {
    val rounds = ArrayList<WorkbenchRoundUi>()
    val filesByPath = LinkedHashMap<String, WorkbenchSessionFileUi>()

    fun recordFile(candidate: WorkbenchSessionFileUi) {
        val key = candidate.path.trim()
        if (key.isEmpty()) return
        val existing = filesByPath[key]
        if (existing == null || fileSourcePriority(candidate.source) > fileSourcePriority(existing.source)) {
            filesByPath[key] = candidate
        }
    }

    var currentUserId = ""
    var currentPrompt = ""
    var currentSteps = ArrayList<WorkbenchStepUi>()
    var currentLlmToolMs = 0L
    var currentFallbackThinkingMs = 0L
    var currentReportedSteps = 0
    var currentToolCalls = 0
    var currentDeliveredFiles = 0
    var currentStreaming = false
    var inRound = false

    fun finalizeRound() {
        if (!inRound) return
        val resolvedDurationMs = if (currentLlmToolMs > 0L) currentLlmToolMs else currentFallbackThinkingMs
        val maxStepMs = currentSteps.mapNotNull { it.durationMs }.maxOrNull()?.coerceAtLeast(1L) ?: 0L
        val normalizedSteps = currentSteps.map { step ->
            val fraction = when {
                step.durationMs != null && maxStepMs > 0L ->
                    (step.durationMs.toFloat() / maxStepMs.toFloat()).coerceIn(0.10f, 1f)
                step.status == ToolActivityStatusUi.Running -> 0.55f
                step.kind == WorkbenchStepKind.TERMINAL -> 0.48f
                step.kind == WorkbenchStepKind.WRITE -> 0.34f
                step.kind == WorkbenchStepKind.DELIVER -> 0.28f
                else -> 0.22f
            }
            step.copy(barFraction = fraction)
        }
        val stepCount = maxOf(normalizedSteps.size, currentReportedSteps)
        rounds += WorkbenchRoundUi(
            roundNumber = rounds.size + 1,
            userMessageId = currentUserId,
            promptTitle = currentPrompt.ifBlank { "对话轮次 #${rounds.size + 1}" },
            durationMs = resolvedDurationMs,
            stepCount = stepCount,
            toolCallCount = currentToolCalls,
            deliveredFileCount = currentDeliveredFiles,
            isStreaming = currentStreaming,
            steps = normalizedSteps,
        )
        currentSteps = ArrayList()
        currentLlmToolMs = 0L
        currentFallbackThinkingMs = 0L
        currentReportedSteps = 0
        currentToolCalls = 0
        currentDeliveredFiles = 0
        currentStreaming = false
        inRound = false
    }

    messages.forEach { message ->
        when (message) {
            is UserMessageUi -> {
                if (message.isResumeAfterCompress()) return@forEach
                val parsed = AgentFileReferencePromptCodec.parse(message.content)
                parsed.references.forEach { ref ->
                    val name = ref.displayName.ifBlank { File(ref.absolutePath).name }
                    val ext = File(name).extension.lowercase(Locale.ROOT)
                    recordFile(
                        WorkbenchSessionFileUi(
                            path = ref.absolutePath,
                            displayPath = compactDisplayPath(ref.absolutePath),
                            fileName = name.ifBlank { ref.absolutePath },
                            extension = ext,
                            sizeBytes = 0L,
                            description = "会话附件",
                            source = WorkbenchFileSource.ATTACHMENT,
                            isImage = ext in IMAGE_EXTENSIONS,
                        ),
                    )
                }
                if (message.isSteerSupplement()) return@forEach
                finalizeRound()
                inRound = true
                currentUserId = message.id
                currentPrompt = AgentFileReferencePolicy.titleSource(parsed.request, parsed.references)
                    .ifBlank { message.content.trim() }
                    .collapseWorkbenchWhitespace(96)
                    .ifBlank {
                        if (message.images.isNotEmpty()) "图片消息 (${message.images.size})" else "新指令"
                    }
            }

            is ThinkingMessageUi -> {
                if (!inRound) return@forEach
                val elapsedMs = message.elapsedSeconds?.takeIf { it > 0 }?.times(1000L)
                if (elapsedMs != null) currentFallbackThinkingMs += elapsedMs
                if (message.isStreaming) currentStreaming = true
                val firstLine = message.content.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() }
                    ?.collapseWorkbenchWhitespace(52)
                    ?: if (message.isStreaming) "深度推理中…" else "已完成思考"
                currentSteps += WorkbenchStepUi(
                    id = message.id,
                    kind = WorkbenchStepKind.THINKING,
                    summary = firstLine,
                    detail = message.content.trim().takeIf { it.isNotEmpty() },
                    status = if (message.isStreaming) ToolActivityStatusUi.Running else ToolActivityStatusUi.Success,
                    durationMs = elapsedMs,
                    durationLabel = when {
                        elapsedMs != null -> formatStepSeconds(elapsedMs)
                        message.isStreaming -> "推理中"
                        else -> "完成"
                    },
                    barFraction = 0.25f,
                )
            }

            is ToolActivityMessageUi -> {
                if (!inRound) return@forEach
                currentToolCalls++
                if (message.status == ToolActivityStatusUi.Running) currentStreaming = true
                val kind = classifyToolStepKind(message.toolName)

                when (message.toolName) {
                    PresentFilesToolCatalog.TOOL_NAME -> {
                        val payload = PresentFilesActivityPayload.decode(message.command)
                        val files = payload?.files.orEmpty()
                        currentDeliveredFiles += files.size
                        files.forEach { item ->
                            recordFile(
                                WorkbenchSessionFileUi(
                                    path = item.resolvedPath,
                                    displayPath = compactDisplayPath(item.requestedPath.ifBlank { item.resolvedPath }),
                                    fileName = item.fileName,
                                    extension = item.extension.lowercase(Locale.ROOT),
                                    sizeBytes = item.sizeBytes,
                                    description = item.description.ifBlank { "会话交付文件" },
                                    source = WorkbenchFileSource.DELIVERABLE,
                                    isImage = item.isImage,
                                ),
                            )
                        }
                    }

                    ImageGenToolCatalog.TOOL_NAME -> {
                        val payload = GeneratedImageActivityPayload.decode(message.command)
                        val images = payload?.images.orEmpty()
                        currentDeliveredFiles += images.size
                        images.forEach { img ->
                            val name = File(img.filePath).name.ifBlank { "generated-${img.id}.png" }
                            val ext = File(name).extension.lowercase(Locale.ROOT).ifBlank { "png" }
                            recordFile(
                                WorkbenchSessionFileUi(
                                    path = img.filePath,
                                    displayPath = compactDisplayPath(img.filePath),
                                    fileName = name,
                                    extension = ext,
                                    sizeBytes = 0L,
                                    description = payload?.prompt?.take(48).orEmpty().ifBlank { "AI 生成图片" },
                                    source = WorkbenchFileSource.GENERATED_IMAGE,
                                    isImage = true,
                                ),
                            )
                        }
                    }

                    else -> {
                        extractToolTouchedPaths(message).forEach { touched ->
                            val name = File(touched).name
                            if (name.isBlank()) return@forEach
                            val ext = File(name).extension.lowercase(Locale.ROOT)
                            val source = if (kind == WorkbenchStepKind.WRITE) {
                                WorkbenchFileSource.EDITED
                            } else {
                                WorkbenchFileSource.REFERENCED
                            }
                            recordFile(
                                WorkbenchSessionFileUi(
                                    path = touched,
                                    displayPath = compactDisplayPath(touched),
                                    fileName = name,
                                    extension = ext,
                                    sizeBytes = 0L,
                                    description = message.argumentsSummary.ifBlank { kind.label },
                                    source = source,
                                    isImage = ext in IMAGE_EXTENSIONS,
                                ),
                            )
                        }
                    }
                }

                val summary = buildToolStepSummary(message)
                val detail = buildToolStepDetail(message)
                currentSteps += WorkbenchStepUi(
                    id = message.id,
                    kind = kind,
                    summary = summary,
                    detail = detail,
                    status = message.status,
                    durationMs = null,
                    durationLabel = when (message.status) {
                        ToolActivityStatusUi.Running -> "运行中"
                        ToolActivityStatusUi.Success -> "完成"
                        ToolActivityStatusUi.Failed -> "失败"
                        ToolActivityStatusUi.Unknown -> "已记录"
                    },
                    barFraction = 0.25f,
                )
            }

            is ToolSummaryMessageUi -> {
                if (!inRound) return@forEach
                currentToolCalls += message.tools.size.coerceAtLeast(1)
            }

            is AgentMessageUi -> {
                if (!inRound) return@forEach
                if (message.isStreaming) currentStreaming = true
                message.usage?.let { usage ->
                    val llm = usage.llmMs?.takeIf { it > 0L } ?: 0L
                    val tool = usage.toolMs?.takeIf { it > 0L } ?: 0L
                    currentLlmToolMs += (llm + tool)
                    val steps = usage.stepCount?.takeIf { it > 0 } ?: 0
                    currentReportedSteps += steps
                }
            }

            else -> Unit
        }
    }
    finalizeRound()

    val orderedFiles = filesByPath.values.sortedWith(
        compareByDescending<WorkbenchSessionFileUi> { fileSourcePriority(it.source) }
            .thenBy { it.fileName.lowercase(Locale.ROOT) },
    )
    val deliverables = orderedFiles.filter {
        it.source == WorkbenchFileSource.DELIVERABLE || it.source == WorkbenchFileSource.GENERATED_IMAGE
    }
    val totalDurationMs = rounds.sumOf { it.durationMs }
    val totalStepCount = rounds.sumOf { it.stepCount }

    return SessionWorkbenchSnapshot(
        title = title.ifBlank { "当前会话" },
        roundCount = rounds.size,
        totalDurationMs = totalDurationMs,
        totalStepCount = totalStepCount,
        sessionFiles = orderedFiles,
        deliverableFiles = deliverables,
        rounds = rounds.asReversed(),
    )
}

internal fun classifyToolStepKind(toolName: String): WorkbenchStepKind {
    val name = toolName.lowercase(Locale.ROOT)
    return when {
        name == PresentFilesToolCatalog.TOOL_NAME || name == ImageGenToolCatalog.TOOL_NAME ->
            WorkbenchStepKind.DELIVER
        name == "terminal" || name == "run_command" || name.contains("shell") || name.contains("bash") ->
            WorkbenchStepKind.TERMINAL
        name.contains("write") || name.contains("edit") || name.contains("patch") || name.contains("delete") || name.contains("create") ->
            WorkbenchStepKind.WRITE
        name.contains("read") || name.contains("list") || name.contains("grep") || name.contains("glob") ||
            name.contains("search") || name.contains("observe") || name.contains("get_current") || name.contains("memory_get") ->
            WorkbenchStepKind.READ
        name.contains("browser") || name.contains("web") || name == "open_uri" ->
            WorkbenchStepKind.BROWSER
        name.contains("delegate") || name.contains("task") || name.contains("subagent") ->
            WorkbenchStepKind.SUBAGENT
        name.contains("tap") || name.contains("swipe") || name.contains("scroll") || name.contains("input") ||
            name.contains("launch") || name.contains("press_key") || name.contains("clipboard") ->
            WorkbenchStepKind.DEVICE
        else -> WorkbenchStepKind.OTHER
    }
}

internal fun formatWorkbenchTotalDuration(ms: Long): String {
    if (ms <= 0L) return "00:00:00"
    val totalSeconds = (ms / 1000L).coerceAtLeast(1L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

internal fun formatRoundDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val seconds = ms / 1000.0
    return when {
        seconds < 60.0 -> String.format(Locale.US, "%.1f 秒", seconds)
        seconds < 3600.0 -> {
            val m = (ms / 60_000L)
            val s = (ms % 60_000L) / 1000L
            "${m} 分 ${s} 秒"
        }
        else -> formatWorkbenchTotalDuration(ms)
    }
}

private fun formatStepSeconds(ms: Long): String {
    val sec = ms / 1000.0
    return if (sec < 0.1) "<0.1 秒" else String.format(Locale.US, "%.1f 秒", sec)
}

private fun buildToolStepSummary(message: ToolActivityMessageUi): String {
    if (message.toolName == PresentFilesToolCatalog.TOOL_NAME) {
        val names = PresentFilesActivityPayload.decode(message.command)
            ?.files
            ?.joinToString("、") { it.fileName }
            .orEmpty()
        if (names.isNotBlank()) return names.collapseWorkbenchWhitespace(56)
    }
    if (message.toolName == ImageGenToolCatalog.TOOL_NAME) {
        val payload = GeneratedImageActivityPayload.decode(message.command)
        val prompt = payload?.prompt?.takeIf { it.isNotBlank() }
        if (prompt != null) return prompt.collapseWorkbenchWhitespace(56)
    }
    FileActivityPayload.decode(message.command)?.oneLineSummary()
        ?.takeIf { it.isNotBlank() }?.let { return it.collapseWorkbenchWhitespace(56) }
    val rawCommand = message.command?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("{") }
    if (rawCommand != null) return rawCommand.collapseWorkbenchWhitespace(56)
    return message.argumentsSummary.ifBlank { message.toolName }.collapseWorkbenchWhitespace(56)
}

private fun buildToolStepDetail(message: ToolActivityMessageUi): String? {
    if (message.toolName == PresentFilesToolCatalog.TOOL_NAME || message.toolName == ImageGenToolCatalog.TOOL_NAME) {
        return message.resultSummary?.trim()?.takeIf { it.isNotEmpty() }
    }
    val parts = buildList {
        message.command?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val readable = FileActivityPayload.decode(raw)?.toMarkdownBlock() ?: raw
            add("命令：$readable")
        }
        message.resultSummary?.trim()?.takeIf { it.isNotEmpty() }?.let { add("结果：$it") }
    }
    return parts.joinToString("\n").takeIf { it.isNotBlank() }
}

private fun extractToolTouchedPaths(message: ToolActivityMessageUi): List<String> {
    val kind = classifyToolStepKind(message.toolName)
    if (kind != WorkbenchStepKind.WRITE && kind != WorkbenchStepKind.READ) return emptyList()
    val candidates = buildList {
        message.argumentsSummary.let { addAll(FILE_PATH_REGEX.findAll(it).map { m -> m.value }) }
        message.resultSummary?.let { addAll(FILE_PATH_REGEX.findAll(it).map { m -> m.value }) }
    }
    return candidates
        .map { it.trim().trimEnd('.', ',', ';', ':', ')', ']', '"', '\'') }
        .filter { it.length >= 4 && !it.endsWith("/") && '.' in File(it).name }
        .distinct()
}

private fun compactDisplayPath(path: String): String {
    val cleaned = path.trim()
        .removePrefix("/storage/emulated/0/")
        .removePrefix("/sdcard/")
        .removePrefix("/workspace/")
    return if (cleaned.length > 42) "…/" + cleaned.takeLast(38) else cleaned
}

private fun fileSourcePriority(source: WorkbenchFileSource): Int = when (source) {
    WorkbenchFileSource.DELIVERABLE -> 5
    WorkbenchFileSource.GENERATED_IMAGE -> 4
    WorkbenchFileSource.EDITED -> 3
    WorkbenchFileSource.ATTACHMENT -> 2
    WorkbenchFileSource.REFERENCED -> 1
}

private fun String.collapseWorkbenchWhitespace(maxChars: Int): String =
    lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .let { if (it.length > maxChars) it.take(maxChars) + "…" else it }

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

private val FILE_PATH_REGEX = Regex(
    """(?:/workspace|/sdcard|/storage/emulated/0)/[^\s"'<>|]+""",
)
